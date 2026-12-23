package com.alpinecam.data.sslk

import androidx.room.withTransaction
import com.alpinecam.data.RacerRepository
import com.alpinecam.data.SessionRepository
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.domain.LocalSslkRacer
import com.alpinecam.domain.LocalSslkSession
import com.alpinecam.domain.SessionStatus
import com.alpinecam.domain.SslkAction
import com.alpinecam.domain.SslkPublish
import com.alpinecam.domain.SslkSession
import com.alpinecam.domain.SslkSessions
import com.alpinecam.domain.SslkSync
import com.alpinecam.domain.ClipStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class RiderSyncResult(val created: Int, val updated: Int, val archived: Int)

data class SessionSyncResult(val created: Int, val updated: Int, val removed: Int)

data class SslkSyncResult(val riders: RiderSyncResult, val sessions: SessionSyncResult)

data class PublishResult(
    val created: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    /** Klipp på SSLK-åkare som saknar YouTube-länk och därför inte publicerades. */
    val missingYoutube: Int = 0,
    val errors: List<String> = emptyList(),
)

class SslkRepository(
    private val db: AlpineCamDatabase,
    private val store: SslkStore,
    private val sessions: SessionRepository,
) {
    private val racerDao = db.racerDao()
    private val sessionDao = db.sessionDao()
    private val clipDao = db.clipDao()

    val account = store.account

    private val syncMutex = Mutex()

    @Volatile
    private var lastAutoSync = 0L

    /** Loggar in (SP-01) och hämtar åkare och kommande pass direkt (SP-02, SP-09). */
    suspend fun login(baseUrl: String, username: String, password: String): SslkSyncResult {
        val url = normalizeUrl(baseUrl)
        val login = SslkClient(url).login(username.trim().lowercase(), password)
        store.saveLogin(url, login.username, login.token)
        return sync()
    }

    fun logout() = store.clearToken()

    /** Hämtar åkarna och sedan de kommande passen, så att passens deltagare finns när de behövs. */
    suspend fun sync(): SslkSyncResult = syncMutex.withLock { SslkSyncResult(syncRiders(), syncSessions()) }

    /** Synkar när appen visas, högst en gång per kvart. Utan nät eller inloggning händer inget. */
    suspend fun autoSync(now: Long = System.currentTimeMillis()) {
        if (!account.value.loggedIn || now - lastAutoSync in 0 until AUTO_SYNC_INTERVAL_MS) return
        lastAutoSync = now
        try {
            sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastAutoSync = 0
        }
    }

    /** Hämtar åkarna i tränarens grupper och uppdaterar den lokala kopian (SP-02, SP-03). */
    private suspend fun syncRiders(): RiderSyncResult {
        val remote = authed { it.riders() }
        val result = db.withTransaction {
            val groups = racerDao.getGroups().toMutableList()
            val memberships = racerDao.getMemberships().groupBy({ it.racerId }, { it.groupId })
            val groupNames = groups.associate { it.id to it.name }
            val local = racerDao.getSslkRacers()
            val localBySslk = local.associateBy { it.sslkId!! }
            val plan = SslkSync.plan(
                local = local.map { r ->
                    LocalSslkRacer(
                        localId = r.id,
                        sslkId = r.sslkId!!,
                        firstName = r.firstName,
                        lastName = r.lastName,
                        group = memberships[r.id].orEmpty().singleOrNull()?.let { groupNames[it] },
                        archived = r.archived,
                    )
                },
                remote = remote,
            )

            suspend fun groupId(name: String): Long {
                groups.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.id }
                val color = RacerRepository.GROUP_COLORS[groups.size % RacerRepository.GROUP_COLORS.size]
                val g = GroupEntity(name = name, club = CLUB, color = color)
                val id = racerDao.insertGroup(g)
                groups += g.copy(id = id)
                return id
            }

            for (r in plan.create) {
                val (first, last) = SslkSync.splitName(r.name)
                val id = racerDao.insert(RacerEntity(firstName = first, lastName = last, club = CLUB, sslkId = r.id))
                if (r.group.isNotBlank()) racerDao.setGroups(id, setOf(groupId(r.group)))
            }
            for ((localId, r) in plan.update) {
                val racer = localBySslk[r.id] ?: continue
                val (first, last) = SslkSync.splitName(r.name)
                racerDao.update(racer.copy(firstName = first, lastName = last, archived = false))
                racerDao.setGroups(localId, if (r.group.isBlank()) emptySet() else setOf(groupId(r.group)))
            }
            for (localId in plan.archive) {
                racerDao.get(localId)?.let { racerDao.update(it.copy(archived = true)) }
            }
            RiderSyncResult(plan.create.size, plan.update.size, plan.archive.size)
        }
        store.setLastRiderSync()
        return result
    }

    /**
     * Hämtar kommande publicerade pass för tränarens grupper (SP-09). Ett hämtat pass följer ändringar i
     * SSLK Pass tills det används (SP-10); pass som ställts in eller aldrig användes tas bort (SP-11).
     */
    private suspend fun syncSessions(): SessionSyncResult {
        val (me, all) = authed { client ->
            // /api/sessions är öppet och svarar även utan giltig inloggning, så den kontrolleras för sig.
            val me = client.me() ?: throw SslkException(401, "Inloggningen har gått ut")
            me to client.sessions()
        }
        val groups = if (me.role == "admin" && me.groups.isEmpty()) null else me.groups.toSet()
        val upcoming = SslkSessions.upcoming(all, groups, LocalDate.now())
        return db.withTransaction {
            val dismissed = store.dismissedSessions
            val linked = sessionDao.getSslkLinked()
            val local = linked.map { s ->
                LocalSslkSession(
                    localId = s.id,
                    sslkId = s.sslkSessionId!!,
                    imported = s.sslkImported,
                    untouched = s.status == SessionStatus.PLANNED && clipDao.countForSession(s.id) == 0,
                    date = s.date,
                    start = s.startTime.orEmpty(),
                    location = s.location,
                    title = s.sslkSessionTitle.orEmpty(),
                )
            }
            val plan = SslkSessions.plan(local, upcoming, dismissed)
            plan.remove.forEach { sessionDao.delete(it) }

            val linkedById = linked.associateBy { it.id }
            for ((localId, r) in plan.update) {
                val s = linkedById[localId] ?: continue
                sessionDao.update(
                    s.copy(date = r.date, startTime = r.start, location = r.place, sslkSessionTitle = SslkSessions.title(r))
                )
            }
            for (r in plan.create) {
                sessionDao.insert(
                    SessionEntity(
                        date = r.date,
                        startTime = r.start,
                        location = r.place,
                        discipline = SslkSessions.disciplineOf(r.title),
                        sslkSessionId = r.id,
                        sslkSessionTitle = SslkSessions.title(r),
                        sslkImported = true,
                    )
                )
            }

            // Deltagarna är de aktiva åkarna i passets grupper, även när grupperna ändras efter hämtningen.
            val remoteById = upcoming.associateBy { it.id }
            val groupIds = racerDao.getGroups().groupBy({ it.name.lowercase() }, { it.id })
            val activeIds = racerDao.getActive().map { it.id }.toSet()
            val members = racerDao.getMemberships().filter { it.racerId in activeIds }.groupBy({ it.groupId }, { it.racerId })
            for (s in sessionDao.getSslkLinked()) {
                if (!s.sslkImported || s.participantsEdited || s.status != SessionStatus.PLANNED) continue
                val r = remoteById[s.sslkSessionId] ?: continue
                val wanted = r.groups.flatMap { groupIds[it.lowercase()].orEmpty() }.flatMap { members[it].orEmpty() }.toSet()
                if (wanted != sessions.participantIds(s.id).toSet()) sessions.setParticipants(s.id, wanted)
            }

            store.dismissedSessions = dismissed intersect all.map { it.id }.toSet()
            SessionSyncResult(plan.create.size, plan.update.size, plan.remove.size)
        }
    }

    /** Körs när tränaren raderar ett pass, så att ett hämtat pass inte kommer tillbaka vid nästa synk. */
    suspend fun dismissSession(sessionId: Long) {
        val s = sessionDao.get(sessionId) ?: return
        if (s.sslkImported && s.sslkSessionId != null) store.dismissedSessions += s.sslkSessionId
    }

    /** SSLK-pass att koppla till ett pass med datumet [date] (SP-04). */
    suspend fun sessionCandidates(date: LocalDate): List<SslkSession> =
        SslkSync.candidates(authed { it.sessions() }, date)

    suspend fun linkSession(sessionId: Long, sslk: SslkSession?) = db.withTransaction {
        val session = sessionDao.get(sessionId) ?: return@withTransaction
        if (session.sslkSessionId == sslk?.id) return@withTransaction
        // Passet är nu tränarens eget och ändras inte längre av synken.
        sessionDao.update(
            session.copy(
                sslkSessionId = sslk?.id,
                sslkSessionTitle = sslk?.let { titleOf(it) },
                sslkImported = false,
                startTime = null,
            )
        )
        // En oanvänd hämtad kopia av samma SSLK-pass behövs inte längre.
        for (copy in sessionDao.getSslkLinked()) {
            if (sslk != null && copy.id != sessionId && copy.sslkSessionId == sslk.id && copy.sslkImported &&
                copy.status == SessionStatus.PLANNED && clipDao.countForSession(copy.id) == 0
            ) {
                sessionDao.delete(copy.id)
            }
        }
        // Redan publicerade filmer ska flyttas till det nya passet.
        for (clip in clipDao.getForSession(sessionId)) {
            if (clip.sslkVideoId != null) clipDao.update(clip.copy(sslkNeedsUpdate = true))
        }
    }

    /**
     * Publicerar passets klipp i SSLK Pass (SP-05–SP-08): nya filmer skapas, ändrade uppdateras och
     * filmer vars klipp inte längre hör till en SSLK-åkare tas bort. Fel på ett klipp stoppar inte de andra,
     * men en utgången inloggning stoppar allt.
     */
    suspend fun publishSession(sessionId: Long): PublishResult {
        val session = sessionDao.get(sessionId) ?: return PublishResult()
        val client = store.client() ?: throw SslkException(401, "Inte inloggad i SSLK Pass")
        val racers = racerDao.getAll().associateBy { it.id }
        var result = PublishResult()
        for (clip in clipDao.getForSession(sessionId)) {
            if (clip.status == ClipStatus.RECORDING) continue
            val racer = clip.racerId?.let { racers[it] }
            val sslkId = racer?.sslkId
            val action = SslkPublish.action(clip.youtubeId, sslkId, clip.sslkVideoId, clip.sslkNeedsUpdate)
            if (action == SslkAction.NONE && clip.sslkVideoId == null && sslkId != null && clip.youtubeId == null) {
                result = result.copy(missingYoutube = result.missingYoutube + 1)
            }
            if (action == SslkAction.NONE) continue
            try {
                when (action) {
                    SslkAction.CREATE, SslkAction.UPDATE -> {
                        val request = SslkVideoRequest(
                            youtubeId = clip.youtubeId!!,
                            date = session.date,
                            title = SslkSync.videoTitle(racer!!.firstName, racer.lastName, session.discipline, session.date, clip.runNumber),
                            sessionId = session.sslkSessionId,
                            riderIds = listOf(sslkId!!),
                        )
                        if (action == SslkAction.CREATE) {
                            val id = client.createVideo(request)
                            clipDao.update(clip.copy(sslkVideoId = id, sslkNeedsUpdate = false))
                            result = result.copy(created = result.created + 1)
                        } else {
                            try {
                                client.updateVideo(clip.sslkVideoId!!, request)
                                clipDao.update(clip.copy(sslkNeedsUpdate = false))
                            } catch (e: SslkException) {
                                if (e.status != 404) throw e
                                // Filmen har tagits bort i SSLK Pass: skapa den igen.
                                val id = client.createVideo(request)
                                clipDao.update(clip.copy(sslkVideoId = id, sslkNeedsUpdate = false))
                            }
                            result = result.copy(updated = result.updated + 1)
                        }
                    }
                    SslkAction.DELETE -> {
                        client.deleteVideo(clip.sslkVideoId!!)
                        clipDao.update(clip.copy(sslkVideoId = null, sslkNeedsUpdate = false))
                        result = result.copy(deleted = result.deleted + 1)
                    }
                    SslkAction.NONE -> Unit
                }
            } catch (e: SslkException) {
                if (e.unauthorized) {
                    store.clearToken()
                    throw e
                }
                val who = racer?.let { "${it.firstName} ${it.lastName}".trim() } ?: "?"
                result = result.copy(errors = result.errors + "$who: ${e.message}")
            }
        }
        return result
    }

    /** Sparar en YouTube-länk på ett klipp. En publicerad film uppdateras vid nästa publicering. */
    suspend fun setYoutubeId(clipId: Long, youtubeId: String?) {
        val clip = clipDao.get(clipId) ?: return
        if (clip.youtubeId == youtubeId) return
        clipDao.update(clip.copy(youtubeId = youtubeId, sslkNeedsUpdate = clip.sslkVideoId != null))
    }

    /** Kör ett anrop med inloggningen. En utgången inloggning (401) loggar ut. */
    private suspend fun <T> authed(block: suspend (SslkClient) -> T): T {
        val client = store.client() ?: throw SslkException(401, "Inte inloggad i SSLK Pass")
        try {
            return block(client)
        } catch (e: SslkException) {
            if (e.unauthorized) store.clearToken()
            throw e
        }
    }

    companion object {
        const val CLUB = "SSLK"
        private const val AUTO_SYNC_INTERVAL_MS = 15 * 60_000L

        fun titleOf(s: SslkSession): String =
            listOf(s.date.toString(), s.start, s.title.ifBlank { s.place }, s.groups.joinToString(", "))
                .filter { it.isNotBlank() }
                .joinToString(" · ")

        fun normalizeUrl(input: String): String {
            val s = input.trim().trimEnd('/')
            return when {
                s.isEmpty() -> SslkClient.DEFAULT_URL
                s.startsWith("https://") || s.startsWith("http://") -> s
                else -> "https://$s"
            }
        }
    }
}

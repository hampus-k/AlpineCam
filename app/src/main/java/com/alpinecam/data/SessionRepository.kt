package com.alpinecam.data

import android.net.Uri
import androidx.room.withTransaction
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.ParticipantEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.domain.SessionStatus
import java.time.LocalDate

class SessionRepository(
    private val db: AlpineCamDatabase,
    private val storage: MediaStorage,
    private val analysisImages: AnalysisImages,
) {
    private val dao = db.sessionDao()
    private val racerDao = db.racerDao()
    private val clipDao = db.clipDao()
    private val analysisDao = db.analysisDao()

    val sessions = dao.observeWithCounts()

    fun observe(id: Long) = dao.observe(id)
    fun observeParticipants(sessionId: Long) = dao.observeParticipants(sessionId)

    suspend fun get(id: Long) = dao.get(id)
    suspend fun participantIds(sessionId: Long) = dao.getParticipants(sessionId).map { it.racerId }

    /**
     * Sparar ett pass och dess deltagare. Deltagare som redan finns behåller sin plats i
     * startordningen; nya läggs sist, i bokstavsordning på efternamn.
     */
    suspend fun save(session: SessionEntity, racerIds: Set<Long>): Long = db.withTransaction {
        // Synken mot SSLK Pass kan ha tagit bort passet medan det redigerades; då skapas det igen.
        val isNew = session.id == 0L || dao.get(session.id) == null
        val id = if (isNew) dao.insert(session) else session.id.also { dao.update(session) }
        setParticipants(id, racerIds)
        id
    }

    suspend fun setParticipants(sessionId: Long, racerIds: Set<Long>) {
        val current = dao.getParticipants(sessionId).map { it.racerId }.filter { it in racerIds }
        val racersById = racerDao.getAll().associateBy { it.id }
        val added = (racerIds - current.toSet())
            .mapNotNull { racersById[it] }
            .sortedWith(compareBy({ it.lastName.lowercase() }, { it.firstName.lowercase() }))
            .map { it.id }
        val ordered = current + added
        dao.replaceParticipants(
            sessionId,
            ordered.mapIndexed { index, racerId -> ParticipantEntity(sessionId, racerId, index) },
        )
    }

    /** Snabbstart: dagens datum, pågående, med alla aktiva åkare eller en grupps aktiva åkare. */
    suspend fun quickStart(racerIds: List<Long>): Long =
        save(SessionEntity(date = LocalDate.now(), status = SessionStatus.ONGOING), racerIds.toSet())

    suspend fun setStatus(sessionId: Long, status: SessionStatus) {
        val session = dao.get(sessionId) ?: return
        if (session.status != status) dao.update(session.copy(status = status))
    }

    /** Flyttar en deltagare ett steg upp (-1) eller ned (+1) i startordningen. */
    suspend fun moveParticipant(sessionId: Long, racerId: Long, delta: Int) = db.withTransaction {
        val list = dao.getParticipants(sessionId).map { it.racerId }.toMutableList()
        val from = list.indexOf(racerId)
        val to = from + delta
        if (from < 0 || to !in list.indices) return@withTransaction
        list.add(to, list.removeAt(from))
        dao.replaceParticipants(
            sessionId,
            list.mapIndexed { index, id -> ParticipantEntity(sessionId, id, index) },
        )
    }

    suspend fun clipCount(sessionId: Long) = clipDao.countForSession(sessionId)

    /** Tar bort passet och analyserna av dess klipp. Om [deleteFiles] raderas även klippens filer. */
    suspend fun delete(sessionId: Long, deleteFiles: Boolean) {
        if (deleteFiles) {
            clipDao.getForSession(sessionId).forEach { clip ->
                clip.uri?.let { storage.delete(Uri.parse(it)) }
            }
        }
        val images = analysisDao.getForSession(sessionId).flatMap { it.files }
        dao.delete(sessionId)
        analysisImages.delete(images)
    }
}

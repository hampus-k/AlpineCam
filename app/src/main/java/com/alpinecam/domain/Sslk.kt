package com.alpinecam.domain

import java.time.LocalDate

/** En åkare som SSLK Pass returnerar (`GET /api/riders`). Den hemliga länknyckeln sparas aldrig. */
data class SslkRider(val id: String, val name: String, val group: String)

/** Ett pass i SSLK Pass (`GET /api/sessions`). */
data class SslkSession(
    val id: String,
    val date: LocalDate,
    val start: String,
    val title: String,
    val place: String,
    val groups: List<String>,
    val published: Boolean,
)

/** En film i SSLK Pass (`GET /api/videos`). */
data class SslkVideo(val id: String, val youtubeId: String, val riderIds: List<String>)

/** Det appen vet om en lokal åkare som kommer från SSLK Pass. */
data class LocalSslkRacer(
    val localId: Long,
    val sslkId: String,
    val firstName: String,
    val lastName: String,
    val group: String?,
    val archived: Boolean,
)

/** Ändringar som behövs för att den lokala kopian ska stämma med SSLK Pass. */
data class SslkSyncPlan(
    val create: List<SslkRider>,
    /** Lokalt id → åkaren som den ska se ut enligt SSLK Pass. */
    val update: Map<Long, SslkRider>,
    /** Lokala id för åkare som tagits bort i SSLK Pass. De arkiveras så att gamla klipp behåller namnet. */
    val archive: List<Long>,
)

object SslkSync {
    /** SSLK Pass har ett namnfält. Sista ordet blir efternamn, resten förnamn. */
    fun splitName(name: String): Pair<String, String> {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when (parts.size) {
            0 -> "" to ""
            1 -> parts[0] to ""
            else -> parts.dropLast(1).joinToString(" ") to parts.last()
        }
    }

    fun plan(local: List<LocalSslkRacer>, remote: List<SslkRider>): SslkSyncPlan {
        val localById = local.associateBy { it.sslkId }
        val remoteIds = remote.map { it.id }.toSet()
        val create = mutableListOf<SslkRider>()
        val update = linkedMapOf<Long, SslkRider>()
        for (r in remote) {
            val l = localById[r.id]
            if (l == null) {
                create += r
                continue
            }
            val (first, last) = splitName(r.name)
            if (l.firstName != first || l.lastName != last || l.group != r.group || l.archived) {
                update[l.localId] = r
            }
        }
        val archive = local.filter { it.sslkId !in remoteIds && !it.archived }.map { it.localId }
        return SslkSyncPlan(create, update, archive)
    }

    /** SSLK-pass att välja bland för ett pass: samma dag först, annars de närmaste dagarna. */
    fun candidates(sessions: List<SslkSession>, date: LocalDate, days: Long = 3): List<SslkSession> =
        sessions
            .filter { !it.date.isBefore(date.minusDays(days)) && !it.date.isAfter(date.plusDays(days)) }
            .sortedWith(compareBy<SslkSession> { it.date != date }.thenBy { kotlin.math.abs(it.date.toEpochDay() - date.toEpochDay()) }.thenBy { it.start })

    /** Rubrik på filmen i SSLK Pass, t.ex. "Anna Svensson – SL 2026-12-18 – åk 3". Högst 100 tecken. */
    fun videoTitle(firstName: String, lastName: String, discipline: Discipline, date: LocalDate, runNumber: Int?): String {
        val name = "$firstName $lastName".trim()
        val disc = when (discipline) {
            Discipline.SL, Discipline.GS, Discipline.SG -> discipline.name + " "
            Discipline.FREE -> "Fri åkning "
            Discipline.OTHER -> ""
        }
        val parts = listOfNotNull(name.ifEmpty { null }, "$disc$date", runNumber?.let { "åk $it" })
        return parts.joinToString(" – ").take(100)
    }
}

/** Vad som ska hända med ett klipp när passet publiceras i SSLK Pass. */
enum class SslkAction { NONE, CREATE, UPDATE, DELETE }

object SslkPublish {
    /**
     * [racerSslkId] är SSLK-id för klippets åkare, eller null om åkaren är lokal eller okänd.
     * [videoId] är filmens id i SSLK Pass om klippet redan är publicerat.
     */
    fun action(youtubeId: String?, racerSslkId: String?, videoId: String?, needsUpdate: Boolean): SslkAction = when {
        videoId == null -> if (youtubeId != null && racerSslkId != null) SslkAction.CREATE else SslkAction.NONE
        youtubeId == null || racerSslkId == null -> SslkAction.DELETE
        needsUpdate -> SslkAction.UPDATE
        else -> SslkAction.NONE
    }

    /**
     * [wanted] är analysen som den ska se ut, eller null om klippet inte ska ha någon film i SSLK Pass.
     * [analysisId] är analysens id där och [sent] fingeravtrycket av det som skickades senast.
     */
    fun analysisAction(wanted: SslkAnalysis?, analysisId: String?, sent: String?): SslkAction = when {
        wanted == null -> if (analysisId == null) SslkAction.NONE else SslkAction.DELETE
        analysisId == null -> SslkAction.CREATE
        wanted.fingerprint != sent -> SslkAction.UPDATE
        else -> SslkAction.NONE
    }

    /**
     * Klippets film bland dem som finns i SSLK Pass. Har den tagits bort där och lagts tillbaka har den
     * ett nytt id, och hittas på YouTube-videon och åkaren. Null om filmen inte finns.
     */
    fun findVideo(videos: List<SslkVideo>, videoId: String, youtubeId: String, riderId: String): String? =
        (videos.firstOrNull { it.id == videoId } ?: videos.firstOrNull { it.youtubeId == youtubeId && riderId in it.riderIds })?.id
}

/** Det SSLK Pass ska veta om en analys. Ritningarna är inbrända i bilden [imageFile]. */
data class SslkAnalysis(
    /** Filmen analysen hör till. Null om den inte är publicerad än. */
    val videoId: String?,
    val riderId: String,
    val sessionId: String?,
    val date: LocalDate,
    val note: String,
    val imageFile: String?,
) {
    /** Sparas när analysen har skickats. Skiljer den sig sedan har något ändrats och analysen skickas igen. */
    val fingerprint: String get() = listOf(videoId, riderId, sessionId, date, imageFile, note).joinToString("\n") { "${it ?: ""}" }
}

object YouTubeLinks {
    private val ID = Regex("^[A-Za-z0-9_-]{11}$")

    /** Läser ut video-id ur en YouTube-länk eller ett id. Null om det inte går. */
    fun parseId(input: String): String? {
        val s = input.trim()
        if (ID.matches(s)) return s
        val m = Regex("^(?:https?://)?(?:www\\.|m\\.|music\\.)?(youtu\\.be|youtube\\.com|youtube-nocookie\\.com)(/[^?#]*)?(\\?[^#]*)?").find(s)
            ?: return null
        val host = m.groupValues[1]
        val path = m.groupValues[2]
        val query = m.groupValues[3].removePrefix("?")
        val candidate = when {
            host == "youtu.be" -> path.removePrefix("/").substringBefore('/')
            path == "/watch" -> query.split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
            else -> Regex("^/(?:shorts|embed|live|v)/([^/]+)").find(path)?.groupValues?.get(1)
        }
        return candidate?.takeIf { ID.matches(it) }
    }

    fun shareUrl(id: String) = "https://youtu.be/$id"
}

package com.alpinecam.domain

import java.time.LocalDate

/** Det appen vet om ett lokalt pass som är kopplat till ett SSLK-pass. */
data class LocalSslkSession(
    val localId: Long,
    val sslkId: String,
    /** Passet skapades av synken (och inte av tränaren i appen). */
    val imported: Boolean,
    /** Passet är planerat och har inga klipp. Först då får synken ändra eller ta bort det. */
    val untouched: Boolean,
    val date: LocalDate,
    val start: String,
    val location: String,
    val title: String,
)

/** Ändringar som behövs för att de kommande passen i appen ska stämma med SSLK Pass. */
data class SslkSessionPlan(
    val create: List<SslkSession>,
    /** Lokalt id → passet som det ska se ut enligt SSLK Pass. */
    val update: Map<Long, SslkSession>,
    /** Lokala id för hämtade pass som ställts in eller passerat utan att användas. */
    val remove: List<Long>,
)

/** Kommande pass från SSLK Pass (SP-09–SP-12). */
object SslkSessions {
    /**
     * Pass som ska finnas i appen: publicerade, från och med [today], för någon av tränarens [groups].
     * [groups] är null för en admin som har alla grupper.
     */
    fun upcoming(sessions: List<SslkSession>, groups: Set<String>?, today: LocalDate): List<SslkSession> =
        sessions
            .filter { it.published && !it.date.isBefore(today) }
            .filter { s -> groups == null || s.groups.any { it in groups } }
            .sortedWith(compareBy({ it.date }, { it.start }))

    /** [dismissed] är SSLK-id för pass som tränaren har raderat i appen. De hämtas inte igen. */
    fun plan(local: List<LocalSslkSession>, upcoming: List<SslkSession>, dismissed: Set<String>): SslkSessionPlan {
        val linkedIds = local.map { it.sslkId }.toSet()
        val remoteById = upcoming.associateBy { it.id }
        val update = linkedMapOf<Long, SslkSession>()
        val remove = mutableListOf<Long>()
        for (l in local) {
            if (!l.imported || !l.untouched) continue
            val r = remoteById[l.sslkId]
            when {
                r == null -> remove += l.localId
                l.date != r.date || l.start != r.start || l.location != r.place || l.title != title(r) -> update[l.localId] = r
            }
        }
        return SslkSessionPlan(
            create = upcoming.filter { it.id !in linkedIds && it.id !in dismissed },
            update = update,
            remove = remove,
        )
    }

    /** Rubrik utan datum och tid, som visas för sig, t.ex. "Slalomteknik · U12, U14". */
    fun title(s: SslkSession): String =
        listOf(s.title, s.groups.joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · ")

    /** SSLK Pass har ingen disciplin. Den gissas ur rubriken, annars Övrigt; tränaren kan ändra den. */
    fun disciplineOf(title: String): Discipline {
        val t = title.lowercase()
        fun word(vararg words: String) = words.any { Regex("(?<![\\p{L}\\p{N}])$it(?![\\p{L}\\p{N}])").containsMatchIn(t) }
        return when {
            "storslalom" in t || word("gs") -> Discipline.GS
            Regex("super[- ]?g(?!\\p{L})").containsMatchIn(t) || word("sg") -> Discipline.SG
            "slalom" in t || word("sl") -> Discipline.SL
            Regex("fri ?åkning").containsMatchIn(t) -> Discipline.FREE
            else -> Discipline.OTHER
        }
    }
}

/** Passlistan på startsidan, uppdelad efter datum. */
data class SessionSections<T>(val today: List<T>, val upcoming: List<T>, val past: List<T>)

object SessionList {
    /** Dagens och kommande pass i tidsordning, tidigare pass med det senaste först (som i [items]). */
    fun <T> split(items: List<T>, today: LocalDate, date: (T) -> LocalDate, start: (T) -> String?): SessionSections<T> {
        val byTime = compareBy<T>({ date(it) }, { start(it).orEmpty() })
        return SessionSections(
            today = items.filter { date(it) == today }.sortedWith(byTime),
            upcoming = items.filter { date(it).isAfter(today) }.sortedWith(byTime),
            past = items.filter { date(it).isBefore(today) },
        )
    }
}

package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SslkSessionsTest {
    private val today = LocalDate.parse("2026-12-23")

    private fun remote(
        id: String,
        date: String = "2026-12-27",
        start: String = "10:00",
        place: String = "Södra Berget",
        groups: List<String> = listOf("U14"),
        published: Boolean = true,
    ) = SslkSession(id, LocalDate.parse(date), start, "Teknik", place, groups, published)

    private fun local(id: Long, r: SslkSession, imported: Boolean = true, untouched: Boolean = true) =
        LocalSslkSession(id, r.id, imported, untouched, r.date, r.start, r.place, SslkSessions.title(r))

    @Test
    fun upcomingKeepsPublishedSessionsInMyGroupsFromToday() {
        val all = listOf(
            remote("later", "2027-01-10"),
            remote("today", "2026-12-23"),
            remote("yesterday", "2026-12-22"),
            remote("draft", published = false),
            remote("other", groups = listOf("U8")),
            remote("shared", groups = listOf("U8", "U14")),
        )
        assertEquals(listOf("today", "shared", "later"), SslkSessions.upcoming(all, setOf("U14"), today).map { it.id })
        assertEquals(listOf("today", "other", "shared", "later"), SslkSessions.upcoming(all, null, today).map { it.id })
        assertTrue(SslkSessions.upcoming(all, emptySet(), today).isEmpty())
    }

    @Test
    fun createsOnlyUnknownSessions() {
        val plan = SslkSessions.plan(
            local = listOf(local(1, remote("known")), local(2, remote("linked"), imported = false)),
            upcoming = listOf(remote("known"), remote("linked"), remote("dismissed"), remote("new")),
            dismissed = setOf("dismissed"),
        )
        assertEquals(listOf("new"), plan.create.map { it.id })
        assertTrue(plan.update.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun updatesAndRemovesOnlyUntouchedImportedSessions() {
        val moved = remote("moved", start = "12:00")
        val plan = SslkSessions.plan(
            local = listOf(
                local(1, remote("moved")),
                local(2, remote("moved"), untouched = false), // filmat: rörs inte
                local(3, remote("moved"), imported = false), // skapat i appen: rörs inte
                local(4, remote("cancelled")),
                local(5, remote("cancelled"), untouched = false),
                local(6, remote("cancelled"), imported = false),
            ),
            upcoming = listOf(moved),
            dismissed = emptySet(),
        )
        assertEquals(mapOf(1L to moved), plan.update)
        assertEquals(listOf(4L), plan.remove)
        assertTrue(plan.create.isEmpty())
    }

    @Test
    fun guessesDisciplineFromTitle() {
        mapOf(
            "Slalomteknik" to Discipline.SL,
            "SL-bana" to Discipline.SL,
            "Storslalom" to Discipline.GS,
            "Teknik GS" to Discipline.GS,
            "Super-G" to Discipline.SG,
            "Friåkning och lek" to Discipline.FREE,
            "Islossning" to Discipline.OTHER,
            "Super gruppträning" to Discipline.OTHER,
        ).forEach { (title, d) -> assertEquals(title, d, SslkSessions.disciplineOf(title)) }
    }

    @Test
    fun splitsSessionListByDay() {
        // I samma ordning som databasen: nyast först.
        val items = listOf("2027-01-10 09:00", "2026-12-27 17:00", "2026-12-27 10:00", "2026-12-23 ", "2026-12-22 ", "2026-12-01 ")
        val s = SessionList.split(items, today, { LocalDate.parse(it.take(10)) }, { it.drop(11).ifEmpty { null } })
        assertEquals(listOf("2026-12-23 "), s.today)
        assertEquals(listOf("2026-12-27 10:00", "2026-12-27 17:00", "2027-01-10 09:00"), s.upcoming)
        assertEquals(listOf("2026-12-22 ", "2026-12-01 "), s.past)
    }
}

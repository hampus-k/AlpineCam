package com.alpinecam.domain

import com.alpinecam.data.sslk.SslkClient
import com.alpinecam.data.sslk.SslkRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SslkTest {
    @Test
    fun replacesOldDefaultAddressButKeepsCustom() {
        val default = "https://sslk-pass-f2bqg0bkesftazdu.northeurope-01.azurewebsites.net"
        assertEquals(default, SslkClient.DEFAULT_URL)
        assertEquals(default, SslkRepository.normalizeUrl(""))
        assertEquals(default, SslkRepository.normalizeUrl("https://sslk-pass.azurewebsites.net"))
        assertEquals(default, SslkRepository.normalizeUrl(" sslk-pass.azurewebsites.net/ "))
        assertEquals(default, SslkRepository.normalizeUrl("$default/"))
        assertEquals("https://coachen.example.se", SslkRepository.normalizeUrl("coachen.example.se/"))
        assertEquals("http://192.168.1.10:8099", SslkRepository.normalizeUrl("http://192.168.1.10:8099"))
    }

    @Test
    fun splitsNameOnLastSpace() {
        assertEquals("Anna" to "Svensson", SslkSync.splitName("Anna Svensson"))
        assertEquals("Anna Lisa" to "Svensson", SslkSync.splitName("  Anna  Lisa Svensson "))
        assertEquals("Anna" to "", SslkSync.splitName("Anna"))
        assertEquals("" to "", SslkSync.splitName("  "))
    }

    private fun local(id: Long, sslk: String, first: String, last: String, group: String?, archived: Boolean = false) =
        LocalSslkRacer(id, sslk, first, last, group, archived)

    @Test
    fun plansCreateUpdateAndArchive() {
        val plan = SslkSync.plan(
            local = listOf(
                local(1, "a", "Anna", "Svensson", "U14"), // oförändrad
                local(2, "b", "Bo", "Ek", "U12"), // byter grupp
                local(3, "c", "Cia", "Berg", "U14"), // borttagen i SSLK Pass
                local(4, "d", "Dan", "Ås", "U16", archived = true), // tillbaka i SSLK Pass
                local(5, "e", "Eva", "Al", "U10", archived = true), // redan arkiverad
            ),
            remote = listOf(
                SslkRider("a", "Anna Svensson", "U14"),
                SslkRider("b", "Bo Ek", "U14"),
                SslkRider("d", "Dan Ås", "U16"),
                SslkRider("f", "Fia Lund", "U8"),
            ),
        )
        assertEquals(listOf(SslkRider("f", "Fia Lund", "U8")), plan.create)
        assertEquals(setOf(2L, 4L), plan.update.keys)
        assertEquals(listOf(3L), plan.archive)
    }

    private fun session(id: String, date: String, start: String = "10:00") =
        SslkSession(id, LocalDate.parse(date), start, "", "", listOf("U14"), true)

    @Test
    fun candidatesPreferSameDayThenNearest() {
        val list = SslkSync.candidates(
            listOf(
                session("far", "2026-12-01"),
                session("prev", "2026-12-19"),
                session("late", "2026-12-20", "17:00"),
                session("early", "2026-12-20", "09:00"),
                session("next2", "2026-12-22"),
            ),
            LocalDate.parse("2026-12-20"),
        )
        assertEquals(listOf("early", "late", "prev", "next2"), list.map { it.id })
    }

    @Test
    fun videoTitle() {
        val d = LocalDate.parse("2026-12-18")
        assertEquals("Anna Svensson – SL 2026-12-18 – åk 3", SslkSync.videoTitle("Anna", "Svensson", Discipline.SL, d, 3))
        assertEquals("Anna – Fri åkning 2026-12-18", SslkSync.videoTitle("Anna", "", Discipline.FREE, d, null))
        assertEquals("Bo Ek – 2026-12-18", SslkSync.videoTitle("Bo", "Ek", Discipline.OTHER, d, null))
        assertTrue(SslkSync.videoTitle("x".repeat(120), "y", Discipline.SL, d, 1).length <= 100)
    }

    @Test
    fun publishActions() {
        assertEquals(SslkAction.CREATE, SslkPublish.action("yt", "a", null, false))
        assertEquals(SslkAction.NONE, SslkPublish.action(null, "a", null, false))
        assertEquals(SslkAction.NONE, SslkPublish.action("yt", null, null, false))
        assertEquals(SslkAction.NONE, SslkPublish.action("yt", "a", "v", false))
        assertEquals(SslkAction.UPDATE, SslkPublish.action("yt", "a", "v", true))
        assertEquals(SslkAction.DELETE, SslkPublish.action("yt", null, "v", true))
        assertEquals(SslkAction.DELETE, SslkPublish.action(null, "a", "v", false))
    }

    @Test
    fun analysisActions() {
        val a = SslkAnalysis("v", "r", "s", LocalDate.parse("2026-12-23"), "Bra", "1.jpg")
        assertEquals(SslkAction.CREATE, SslkPublish.analysisAction(a, null, null))
        assertEquals(SslkAction.NONE, SslkPublish.analysisAction(a, "a", a.fingerprint))
        for (changed in listOf(a.copy(videoId = "v2"), a.copy(riderId = "r2"), a.copy(sessionId = null), a.copy(note = "Ny"), a.copy(imageFile = "2.jpg"))) {
            assertEquals(SslkAction.UPDATE, SslkPublish.analysisAction(changed, "a", a.fingerprint))
        }
        // Klippet har fått en lokal åkare eller tappat sin YouTube-länk.
        assertEquals(SslkAction.DELETE, SslkPublish.analysisAction(null, "a", a.fingerprint))
        assertEquals(SslkAction.NONE, SslkPublish.analysisAction(null, null, null))
    }

    @Test
    fun findsVideoAgain() {
        val videos = listOf(SslkVideo("1", "yt", listOf("a")), SslkVideo("2", "yt", listOf("b")))
        assertEquals("2", SslkPublish.findVideo(videos, "2", "yt", "a"))
        assertEquals("1", SslkPublish.findVideo(videos, "borttagen", "yt", "a"))
        assertEquals(null, SslkPublish.findVideo(videos, "borttagen", "yt", "c"))
    }

    @Test
    fun parsesYouTubeLinks() {
        val id = "dQw4w9WgXcQ"
        listOf(
            id,
            "https://youtu.be/$id",
            "youtu.be/$id?si=abc",
            "https://www.youtube.com/watch?v=$id&t=10s",
            "https://m.youtube.com/watch?feature=share&v=$id",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube.com/live/$id",
        ).forEach { assertEquals(it, id, YouTubeLinks.parseId(it)) }
        assertNull(YouTubeLinks.parseId("https://youtu.be/kort"))
        assertNull(YouTubeLinks.parseId("https://youtu.be/${id}x"))
        assertNull(YouTubeLinks.parseId("https://example.com/watch?v=$id"))
        assertNull(YouTubeLinks.parseId(""))
        assertEquals("https://youtu.be/$id", YouTubeLinks.shareUrl(id))
    }
}

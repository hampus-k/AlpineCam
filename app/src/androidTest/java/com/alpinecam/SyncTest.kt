package com.alpinecam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.alpinecam.data.StillChange
import com.alpinecam.data.db.*
import com.alpinecam.data.sslk.PublishResult
import com.alpinecam.domain.*
import com.alpinecam.ui.session.SessionDetailViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.Random

class SyncTest {
    private val url = "http://localhost:8099"
    private val c = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AlpineCamApp).container
    private fun http(m: String, p: String): ByteArray = (URL(url + p).openConnection() as HttpURLConnection).run {
        requestMethod = m; setRequestProperty("Cookie", "sslk_session=" + c.sslk.account.value.token)
        if (responseCode == 204) ByteArray(0) else inputStream.readBytes()
    }
    private fun list(p: String) = JSONArray(String(http("GET", p))).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun JSONObject.riders() = getJSONArray("riderIds").let { a -> (0 until a.length()).map { a.getString(it) } }
    private fun noise(seed: Long): Bitmap { val r = Random(seed); val px = IntArray(1920 * 1080) { r.nextInt() or (0xFF shl 24) }; return Bitmap.createBitmap(px, 1920, 1080, Bitmap.Config.ARGB_8888) }
    private fun step(s: String) = android.util.Log.i("SYNC", s)

    @Test fun sync(): Unit = runBlocking {
        // Version 6 -> 7
        val old = c.analyses.observeForClip(77).first().single()
        assertEquals("Gammal", old.text); assertNull(old.sslkId); step("migrering ok")

        c.sslk.login(url, "admin", "admin1")
        val racers = c.database.racerDao().getAll()
        val ella = racers.first { it.firstName == "Ella" }; val olle = racers.first { it.firstName == "Olle" }
        val sid = c.sessions.save(SessionEntity(date = LocalDate.now(), discipline = Discipline.SL, status = SessionStatus.ONGOING), setOf(ella.id, olle.id))
        val dao = c.database.clipDao()
        fun clip(yt: String?) = ClipEntity(sessionId = sid, racerId = ella.id, type = ClipType.VIDEO, startedAt = System.currentTimeMillis(), fileName = "a.mp4", relativePath = "x", status = ClipStatus.DONE, youtubeId = yt)
        val k = dao.insert(clip("dQw4w9WgXc1")); val utan = dao.insert(clip(null))
        fun still(seed: Long) = StillChange(noise(seed), null, listOf(Drawing(DrawTool.LINE, -1, listOf(ImagePoint(0f, 0f), ImagePoint(1f, 1f)))), null, 1200)
        c.analyses.save(k, null, "Bra tryck åäö!", still(1)); c.analyses.save(k, null, "Bara text", null); c.analyses.save(utan, null, "Ingen film", null)
        val vm = SessionDetailViewModel(c, sid)
        suspend fun pending(n: Int) = withTimeout(10_000) { vm.state.first { it.session != null && it.sslkPending == n } }
        suspend fun publish(cr: Int, up: Int, de: Int) { val r = c.sslk.publishSession(sid); step(r.toString()); assertEquals(PublishResult(cr, up, de, r.missingYoutube), r); pending(0) }

        pending(3); publish(3, 0, 0)
        val film = list("/api/videos").single()
        var remote = list("/api/analyses"); assertEquals(2, remote.size)
        assertTrue(remote.all { it.getString("videoId") == film.getString("id") && it.riders() == listOf(ella.sslkId) })
        val withImage = remote.first { it.has("height") }
        assertEquals("Bra tryck åäö!", withImage.getString("note"))
        fun image() = http("GET", "/api/analyses/${withImage.getString("id")}/image")
        val first = image(); val b = BitmapFactory.decodeByteArray(first, 0, first.size)
        step("bild ${first.size} B ${b.width}x${b.height} h=${withImage.getInt("height")}")
        assertTrue(first.size <= 600 * 1024); assertEquals(b.height * 1000.0 / b.width, withImage.getDouble("height"), 2.0)
        publish(0, 0, 0)

        // Ändra med en gammal kopia av raden, som när vyn var öppen under publiceringen
        val a = c.analyses.observeForClip(k).first().first { it.imageFile != null }
        c.analyses.save(k, a.copy(sslkId = null, sslkSent = null), "Ny text", still(2))
        assertEquals(setOf(k), pending(1).sslkPendingAnalyses); publish(0, 1, 0)
        assertFalse(first.contentEquals(image())); assertEquals(1, list("/api/analyses").count { it.getString("note") == "Ny text" })

        c.clips.retag(k, olle.id); publish(0, 3, 0)
        assertTrue(list("/api/analyses").all { it.riders() == listOf(olle.sslkId) }); assertEquals(listOf(olle.sslkId), list("/api/videos").single().riders())

        c.analyses.delete(c.analyses.observeForClip(k).first().first { it.text == "Bara text" })
        pending(1); publish(0, 0, 1); assertEquals("Ny text", list("/api/analyses").single().getString("note"))

        // Filmen tas bort i Coachen, analysen ändras här: filmen skapas igen och analysen kopplas
        http("DELETE", "/api/videos/" + film.getString("id"))
        assertFalse(list("/api/analyses").single().has("videoId"))
        c.analyses.save(k, c.analyses.observeForClip(k).first().single(), "Igen", null); publish(1, 1, 0)
        assertEquals(list("/api/videos").single().getString("id"), list("/api/analyses").single().getString("videoId"))

        // Analysen tas bort i Coachen och ändras här
        http("DELETE", "/api/analyses/" + list("/api/analyses").single().getString("id"))
        c.analyses.save(k, c.analyses.observeForClip(k).first().single(), "Åter", null); publish(0, 1, 0)
        assertEquals("Åter", list("/api/analyses").single().getString("note"))

        c.clips.retag(k, null); publish(0, 0, 2)
        assertTrue(list("/api/analyses").isEmpty()); assertTrue(list("/api/videos").isEmpty())
        assertNull(c.analyses.observeForClip(k).first().single().sslkId); step("allt ok")
    }

    @Test fun network(): Unit = runBlocking {
        val ctx = c.appContext
        val sid = c.sessions.save(SessionEntity(date = LocalDate.now()), emptySet())
        val wm = androidx.work.WorkManager.getInstance(ctx)
        suspend fun until(n: androidx.work.NetworkType) = withTimeout(10_000) {
            wm.getWorkInfosForUniqueWorkFlow("youtube-sync-$sid").first { l -> l.lastOrNull()?.constraints?.requiredNetworkType == n }.last() }
        c.youtube.store.setWifiOnly(true); Thread.sleep(1000)
        com.alpinecam.data.youtube.YouTubeSyncWorker.enqueue(ctx, sid, true)
        step("köad " + until(androidx.work.NetworkType.UNMETERED).state)
        c.youtube.store.setWifiOnly(false)
        val i = until(androidx.work.NetworkType.CONNECTED); step("efter ändring " + i.state)
        val end = withTimeout(30_000) { wm.getWorkInfosForUniqueWorkFlow("youtube-sync-$sid").first { l -> l.last().runAttemptCount > 0 || l.last().state.isFinished }.last() }
        step("startad på mobilnät: " + end.state + " försök " + end.runAttemptCount)
    }
}

package com.alpinecam

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.alpinecam.data.db.*
import com.alpinecam.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class FlowTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val app = ctx.applicationContext as AlpineCamApp
    private val d = UiDevice.getInstance(inst)
    private val shots = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private fun shot(n: String) { Thread.sleep(1200); val b = inst.uiAutomation.takeScreenshot(); val k = 900f / maxOf(b.width, b.height)
        File(shots, "$n.jpg").outputStream().use { o -> android.graphics.Bitmap.createScaledBitmap(b.copy(android.graphics.Bitmap.Config.ARGB_8888, false), (b.width * k).toInt(), (b.height * k).toInt(), true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 65, o) } }
    private fun noPlayer() { Thread.sleep(500); assertNull(d.findObject(By.desc("Spela"))); assertNull(d.findObject(By.text("Stillbild"))) }
    private fun find(s: BySelector): UiObject2 = d.wait(Until.findObject(s), 15000) ?: run { shot("FAIL"); d.dumpWindowHierarchy(File(shots, "FAIL.xml")); error("saknas: $s") }
    private fun text(t: String) = find(By.text(t))
    private fun desc(t: String) = find(By.desc(t))
    private fun swipe(x1: Double, y1: Double, x2: Double, y2: Double, box: android.graphics.Rect) = d.swipe(
        (box.left + box.width() * x1).toInt(), (box.top + box.height() * y1).toInt(),
        (box.left + box.width() * x2).toInt(), (box.top + box.height() * y2).toInt(), 30)

    private fun scrollUp() { d.swipe(540, d.displayHeight * 93 / 100, 540, d.displayHeight * 60 / 100, 40) }

    @Test fun flow() {
        val c = app.container
        val clipId = runBlocking {
            assertEquals("Gamla", c.sessions.get(77)!!.location) // sparat av version 4
            val r = ctx.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "t${System.currentTimeMillis()}.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/AlpineCam/t/")
            }
            val uri: Uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
            r.openOutputStream(uri)!!.use { o -> inst.context.assets.open("clip.mp4").use { it.copyTo(o) } }
            val racer = c.database.racerDao().insert(RacerEntity(firstName = "Anna", lastName = "Svensson", club = "SSLK"))
            val sid = c.sessions.save(SessionEntity(date = LocalDate.now(), location = "Testbacken", discipline = Discipline.SL, status = SessionStatus.ONGOING), setOf(racer))
            fun media(asset: String, type: ClipType): String {
                val v2 = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "x${System.nanoTime()}." + FileNaming.extension(type))
                    put(MediaStore.MediaColumns.MIME_TYPE, FileNaming.mimeType(type))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, (if (type == ClipType.VIDEO) "Movies" else "Pictures") + "/AlpineCam/t/")
                }
                val u = r.insert(c.storage.collection(type), v2)!!
                r.openOutputStream(u)!!.use { o -> inst.context.assets.open(asset).use { it.copyTo(o) } }
                return u.toString()
            }
            suspend fun extra(asset: String, type: ClipType, run: Int, ms: Long) = c.database.clipDao().insert(ClipEntity(sessionId = sid, racerId = racer, type = type, startedAt = System.currentTimeMillis() + run, durationMs = ms, uri = media(asset, type), fileName = "x$run", relativePath = "x", runNumber = run, status = ClipStatus.DONE))
            extra("rot.mp4", ClipType.VIDEO, 4, 2000); extra("foto.jpg", ClipType.PHOTO, 5, 0)
            c.database.clipDao().insert(ClipEntity(sessionId = sid, racerId = racer, type = ClipType.VIDEO, startedAt = System.currentTimeMillis(), durationMs = 5000, uri = uri.toString(), fileName = "t.mp4", relativePath = "Movies/AlpineCam/t/", runNumber = 3, status = ClipStatus.DONE))
        }
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        find(By.textContains("Testbacken")).click()
        text("Åk 3 · 0:05").click()
        desc("Spela"); shot("01-spelare")
        repeat(5) { desc("Nästa bild").click(); Thread.sleep(700) }
        shot("02-steg5")
        desc("Föregående bild").click(); shot("03-steg4")
        desc("Spela").click(); Thread.sleep(1500); desc("Pausa").click(); shot("04-pausad")
        d.setOrientationLeft(); shot("05-liggande")
        // nyp
        val w = d.displayWidth; val h = d.displayHeight
        fun p(x: Double, y: Double) = android.graphics.Point((w * x).toInt(), (h * y).toInt())
        d.findObject(androidx.test.uiautomator.UiSelector().packageName("com.alpinecam"))
            .performTwoPointerGesture(p(.3, .35), p(.35, .35), p(.2, .35), p(.45, .35), 20)
        shot("06-zoomad")
        text("Stillbild").click(); desc("Linje"); shot("07-rita-tom")
        val box = android.graphics.Rect((w * .15).toInt(), (h * .15).toInt(), (w * .7).toInt(), (h * .85).toInt())
        swipe(.1, .2, .7, .8, box)
        desc("Pil").click(); desc("Gul").click(); swipe(.9, .2, .5, .5, box)
        desc("Ring").click(); desc("Grön").click(); swipe(.1, .5, .4, .9, box)
        desc("Penna").click(); desc("Blå").click(); swipe(.5, .1, .9, .1, box)
        // Snabba byten: varje ring ska komma med.
        val ring = desc("Ring"); val pen = desc("Penna"); val green = desc("Grön"); val red = desc("Röd")
        repeat(8) { i -> pen.click(); red.click(); ring.click(); green.click(); swipe(.1 * i, .55, .1 * i + .08, .7, box) }
        shot("08-ritad")
        text("Nästa").click()
        text("Spara"); shot("09-text")
        d.setOrientationNatural(); Thread.sleep(1500)
        find(By.clazz("android.widget.EditText")).text = "Bra vinkel i knät. Tidigare på ytterskidan."
        shot("10-text-staende")
        text("Spara").click()
        text("Analys"); shot("10b-lista-efter"); text("Åk 3 · 0:05").click(); find(By.textStartsWith("Visa i filmen")); shot("11-sparad"); noPlayer()
        text("Visa filmen").click(); desc("Spela"); shot("11b-filmen"); desc("Tillbaka").click(); text("Visa filmen"); noPlayer()
        find(By.textStartsWith("Visa i filmen")).click(); desc("Spela"); Thread.sleep(2000); shot("11c-vid-tiden"); d.pressBack(); text("Visa filmen"); noPlayer()
        d.setOrientationLeft(); Thread.sleep(1500); shot("11d-liggande"); noPlayer(); text("Visa filmen").click(); desc("Spela"); shot("11e-liggande-film")
        d.pressBack(); text("Visa filmen"); d.setOrientationNatural(); Thread.sleep(1500)
        val a = runBlocking { c.analyses.observeForClip(clipId).first() }.single()
        assertNotNull(a.imageFile); assertTrue(a.positionMs!! > 500)
        val img = File(ctx.filesDir, "analysis/${a.imageFile}")
        assertTrue(img.exists()); img.copyTo(File(shots, "bild.jpg"), true)
        // Redigera: text och en ritning till
        fun one() = runBlocking { c.analyses.observeForClip(clipId).first() }.single()
        fun files() = File(ctx.filesDir, "analysis").list()!!.toSet()
        assertEquals(12, DrawingCodec.decode(a.drawings).size); assertEquals(setOf(a.imageFile, a.baseImageFile), files())
        desc("Ändra analysen").click(); shot("20-andra")
        find(By.clazz("android.widget.EditText")).text = "Ny text."
        text("Rita").click(); desc("Ångra senaste ritningen").click(); desc("Pil").click()
        d.swipe(d.displayWidth / 3, d.displayHeight * 55 / 100, d.displayWidth * 2 / 3, d.displayHeight / 2, 30); shot("21-rita-vidare")
        text("Nästa").click(); text("Spara").click(); text("Ny text."); shot("22-andrad")
        val b = one()
        assertEquals(12, DrawingCodec.decode(b.drawings).size); assertEquals(DrawTool.ARROW, DrawingCodec.decode(b.drawings).last().tool)
        assertEquals(a.baseImageFile, b.baseImageFile); assertNotEquals(a.imageFile, b.imageFile); assertEquals(b.files, files())
        // Avbryt byte av stillbild, byt sedan på riktigt
        desc("Ändra analysen").click(); text("Byt stillbild").click(); shot("23-valj-still"); text("Avbryt").click(); text("Byt stillbild").click()
        Thread.sleep(3000); desc("Föregående bild").click(); Thread.sleep(3000); text("Stillbild").click(); desc("Ring").click()
        d.swipe(d.displayWidth / 3, d.displayHeight * 55 / 100, d.displayWidth * 2 / 3, d.displayHeight / 2, 30); shot("24-ny-still")
        desc("Rensa alla ritningar").click(); text("Rensa").click(); Thread.sleep(500)
        d.swipe(d.displayWidth / 3, d.displayHeight * 45 / 100, d.displayWidth * 2 / 3, d.displayHeight / 2, 30)
        text("Nästa").click(); text("Spara").click(); find(By.textStartsWith("Visa i filmen")); shot("25-bytt")
        val e = one()
        assertEquals("Ny text.", e.text); assertEquals(1, DrawingCodec.decode(e.drawings).size); assertNotEquals(b.baseImageFile, e.baseImageFile)
        assertTrue(e.positionMs!! < b.positionMs!!); assertEquals(e.files, files())
        // Kasta ändringar: inget sparas
        desc("Ändra analysen").click(); find(By.clazz("android.widget.EditText")).text = "Fel"; desc("Tillbaka").click(); text("Kasta").click()
        text("Ny text."); assertEquals(e, one())
        // Analys från version 5: bara den ritade bilden finns
        val legacyClip = runBlocking { c.database.clipDao().getForSession(c.clips.get(clipId)!!.sessionId) }.single { it.runNumber == 4 }.id
        File(shots, "bild.jpg").copyTo(File(ctx.filesDir, "analysis/gammal.jpg"), true)
        runBlocking { c.database.analysisDao().insert(AnalysisEntity(clipId = legacyClip, createdAt = 1, text = "Gammal", imageFile = "gammal.jpg", positionMs = 500)) }
        d.pressHome(); Thread.sleep(1500)
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        shot("12-ater")
        desc("Tillbaka").click(); text("Analys"); shot("13-lista")
        text("Åk 4 · 0:02").click()
        text("Gammal")
        desc("Ändra analysen").click(); text("Rita").click(); desc("Pil").click()
        d.swipe(d.displayWidth / 3, d.displayHeight * 55 / 100, d.displayWidth * 2 / 3, d.displayHeight / 2, 30)
        text("Nästa").click(); text("Spara").click(); Thread.sleep(1500); text("Gammal"); shot("26-gammal"); noPlayer()
        val g = runBlocking { c.analyses.observeForClip(legacyClip).first() }.single()
        assertEquals("gammal.jpg", g.baseImageFile); assertNotEquals("gammal.jpg", g.imageFile); assertTrue(File(ctx.filesDir, "analysis/gammal.jpg").exists())
        text("Visa filmen").click(); desc("Nästa bild").click(); shot("14-roterad")
        text("Stillbild").click(); desc("Pil"); shot("15-roterad-rita"); d.pressBack(); text("Stillbild"); desc("Tillbaka").click(); text("Visa filmen"); desc("Tillbaka").click()
        text("Åk 5 · Foto").click(); text("Stillbild"); shot("16-foto")
        text("Stillbild").click(); desc("Pil").click()
        val pw = d.displayWidth; val ph = d.displayHeight
        fun q(x: Double, y: Double) = android.graphics.Point((pw * x).toInt(), (ph * y).toInt())
        d.findObject(androidx.test.uiautomator.UiSelector().packageName("com.alpinecam"))
            .performTwoPointerGesture(q(.35, .5), q(.45, .5), q(.15, .5), q(.65, .5), 20)
        shot("17a-zoom"); d.swipe(pw / 4, ph * 47 / 100, pw / 2, ph / 2, 30); shot("17b-zoom-pil")
        desc("Beskär").click(); shot("17c-beskar"); text("Hela bilden").click(); d.swipe(990, 1400, 640, 1200, 30); shot("17d-horn")
        text("Beskär").click(); shot("17e-beskuren"); text("Nästa").click(); shot("17f-text"); text("Spara").click()
        text("Åk 5 · Foto").click(); find(By.desc("Ändra analysen")); shot("18-foto-sparad"); text("Visa fotot").click(); text("Stillbild"); shot("18a-fotot"); desc("Tillbaka").click(); text("Visa fotot")
        val photoClip = runBlocking { c.database.clipDao().getForSession(c.clips.get(clipId)!!.sessionId) }.single { it.runNumber == 5 }.id
        fun ph1() = runBlocking { c.analyses.observeForClip(photoClip).first() }.single()
        fun sz(n: String?) = android.graphics.BitmapFactory.decodeFile(File(ctx.filesDir, "analysis/$n").path).let { it.width to it.height }
        val p1 = ph1(); println("CROP ${p1.crop} ${p1.drawings} ${sz(p1.baseImageFile)} ${sz(p1.imageFile)}"); android.util.Log.i("FLOW", "CROP ${p1.crop} ${p1.drawings} ${sz(p1.baseImageFile)} ${sz(p1.imageFile)}")
        assertEquals(1, DrawingCodec.decode(p1.drawings).size); assertNotNull(DrawingCodec.decodeCrop(p1.crop)); assertTrue(sz(p1.imageFile).first < sz(p1.baseImageFile).first)
        desc("Ändra analysen").click(); text("Rita").click(); desc("Beskär").click(); shot("18b-ater-beskar"); text("Hela bilden").click(); text("Beskär").click(); text("Nästa").click(); text("Spara").click()
        find(By.desc("Ändra analysen")); shot("18c-hela"); val p2 = ph1(); assertEquals("", p2.crop); assertEquals(p1.baseImageFile, p2.baseImageFile); assertEquals(sz(p2.baseImageFile), sz(p2.imageFile)); desc("Stillbild med ritningar").click(); shot("19-helskarm")
        runBlocking { c.clips.delete(listOf(clipId)) }
        assertFalse(img.exists()); e.files.forEach { assertFalse(it in files()) }
    }
}

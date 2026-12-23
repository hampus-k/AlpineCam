package com.alpinecam.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.AnalysisEntity
import com.alpinecam.data.db.SslkDeletionEntity
import com.alpinecam.domain.CropRect
import com.alpinecam.domain.Drawing
import com.alpinecam.domain.DrawingCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/** Analysernas stillbilder. De ligger i appens egen mapp och syns inte i Galleriet. */
class AnalysisImages(context: Context) {
    private val dir = File(context.filesDir, "analysis")

    suspend fun write(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val name = "${UUID.randomUUID()}.jpg"
        val file = File(dir, name)
        try {
            val ok = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!ok) throw IOException("JPEG")
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        name
    }

    /** Läser en bild. Stora bilder halveras om [preview] är sant, så att en lista med många ryms i minnet. */
    suspend fun load(name: String, preview: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        val path = File(dir, name).path
        val options = BitmapFactory.Options()
        if (preview) {
            options.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, options)
            options.inJustDecodeBounds = false
            options.inSampleSize = if (maxOf(options.outWidth, options.outHeight) > 1200) 2 else 1
        }
        BitmapFactory.decodeFile(path, options)
    }

    /** Bilden som JPEG på högst [UPLOAD_MAX_BYTES], för SSLK Pass. Null om den inte går att läsa. */
    suspend fun forUpload(name: String): UploadImage? = withContext(Dispatchers.IO) {
        val file = File(dir, name)
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return@withContext null
        if (file.length() <= UPLOAD_MAX_BYTES) UploadImage(file.readBytes(), bitmap.width, bitmap.height)
        else compress(bitmap)
    }

    private tailrec fun compress(bitmap: Bitmap): UploadImage {
        for (quality in listOf(85, 75, 65)) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= UPLOAD_MAX_BYTES) return UploadImage(out.toByteArray(), bitmap.width, bitmap.height)
        }
        val width = (bitmap.width * 4 / 5).coerceAtLeast(1)
        val height = (bitmap.height * 4 / 5).coerceAtLeast(1)
        return compress(Bitmap.createScaledBitmap(bitmap, width, height, true))
    }

    suspend fun delete(names: Collection<String>) = withContext(Dispatchers.IO) {
        names.forEach { File(dir, it).delete() }
    }

    private companion object {
        /** SSLK Pass tar emot 700 kB. Samma marginal som i dess egen app. */
        const val UPLOAD_MAX_BYTES = 600 * 1024
    }
}

class UploadImage(val jpeg: ByteArray, val width: Int, val height: Int)

/** En ändrad stillbild. */
class StillChange(
    /** Ny stillbild utan ritningar, eller null om den gamla är kvar. */
    val newBase: Bitmap?,
    /** Den beskurna bilden med ritningarna inbrända, eller null om stillbilden är orörd. */
    val rendered: Bitmap?,
    val drawings: List<Drawing>,
    val crop: CropRect?,
    val positionMs: Long?,
)

/** Åkaranalyser: text och stillbilder som hör till ett klipp. */
class AnalysisRepository(private val db: AlpineCamDatabase, private val images: AnalysisImages) {
    private val dao = db.analysisDao()

    fun observeForClip(clipId: Long) = dao.observeForClip(clipId)
    fun observeForSession(sessionId: Long) = dao.observeForSession(sessionId)

    /** Antal raderade analyser i passet som finns kvar i SSLK Pass. */
    fun observeDeletionCount(sessionId: Long) = dao.observeDeletionCount(sessionId)

    /** Id på de klipp i passet som har minst en analys. */
    fun observeAnalyzedClipIds(sessionId: Long) = dao.observeAnalyzedClipIds(sessionId)

    /**
     * Sparar en ny analys ([existing] null) eller ändrar en befintlig. [still] är null när bilden
     * och ritningarna inte har ändrats.
     */
    suspend fun save(clipId: Long, existing: AnalysisEntity?, text: String, still: StillChange?) {
        val old = existing ?: AnalysisEntity(clipId = clipId, createdAt = System.currentTimeMillis(), text = text)
        val written = mutableListOf<String>()
        suspend fun write(bitmap: Bitmap) = images.write(bitmap).also { written += it }
        val new = try {
            val changed = if (still == null) {
                old.copy(text = text)
            } else {
                // En analys från databasversion 5 har bara bilden med inbrända ritningar att utgå från.
                val base = still.newBase?.let { write(it) } ?: old.baseImageFile ?: old.imageFile
                old.copy(
                    text = text,
                    imageFile = still.rendered?.let { write(it) } ?: base,
                    baseImageFile = base,
                    drawings = DrawingCodec.encode(still.drawings),
                    crop = still.crop?.let(DrawingCodec::encodeCrop).orEmpty(),
                    positionMs = still.positionMs,
                )
            }
            if (existing == null) {
                dao.insert(changed)
            } else {
                db.withTransaction {
                    // Analysen kan ha publicerats medan den ändrades.
                    val now = dao.get(changed.id)
                    dao.update(changed.copy(sslkId = now?.sslkId, sslkSent = now?.sslkSent))
                }
            }
            changed
        } catch (e: Exception) {
            // Klippet kan ha raderats under tiden. Lämna inga bilder utan analys.
            withContext(NonCancellable) { images.delete(written) }
            throw e
        }
        images.delete(old.files - new.files)
    }

    /** Raderar analysen. Är den publicerad tas den bort i SSLK Pass vid nästa publicering (SP-14). */
    suspend fun delete(analysis: AnalysisEntity) {
        db.withTransaction {
            val sslkId = dao.get(analysis.id)?.sslkId
            val clip = db.clipDao().get(analysis.clipId)
            if (sslkId != null && clip != null) dao.insertDeletion(SslkDeletionEntity(sslkId, clip.sessionId))
            dao.delete(analysis.id)
        }
        images.delete(analysis.files)
    }

    suspend fun loadImage(name: String, preview: Boolean): Bitmap? = images.load(name, preview)
}

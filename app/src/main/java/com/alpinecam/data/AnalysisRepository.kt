package com.alpinecam.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.AnalysisEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    suspend fun delete(names: Collection<String>) = withContext(Dispatchers.IO) {
        names.forEach { File(dir, it).delete() }
    }
}

/** Åkaranalyser: text och stillbilder som hör till ett klipp. */
class AnalysisRepository(db: AlpineCamDatabase, private val images: AnalysisImages) {
    private val dao = db.analysisDao()

    fun observeForClip(clipId: Long) = dao.observeForClip(clipId)

    /** Id på de klipp i passet som har minst en analys. */
    fun observeAnalyzedClipIds(sessionId: Long) = dao.observeAnalyzedClipIds(sessionId)

    suspend fun add(clipId: Long, text: String, image: Bitmap?, positionMs: Long?) {
        val imageFile = image?.let { images.write(it) }
        try {
            dao.insert(
                AnalysisEntity(
                    clipId = clipId,
                    createdAt = System.currentTimeMillis(),
                    text = text,
                    imageFile = imageFile,
                    positionMs = positionMs,
                )
            )
        } catch (e: Exception) {
            // Klippet kan ha raderats under tiden. Lämna ingen bild utan analys.
            imageFile?.let { images.delete(listOf(it)) }
            throw e
        }
    }

    suspend fun setText(id: Long, text: String) = dao.setText(id, text)

    suspend fun delete(analysis: AnalysisEntity) {
        dao.delete(analysis.id)
        analysis.imageFile?.let { images.delete(listOf(it)) }
    }

    suspend fun loadImage(name: String, preview: Boolean): Bitmap? = images.load(name, preview)
}

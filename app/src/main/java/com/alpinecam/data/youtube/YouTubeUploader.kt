package com.alpinecam.data.youtube

import android.content.ContentResolver
import android.net.Uri
import com.alpinecam.domain.YouTubeUpload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Ett fel från YouTube. [status] 401 betyder att åtkomsttoken inte gäller. */
class YouTubeException(val status: Int, message: String, val reason: String? = null) : IOException(message) {
    val unauthorized: Boolean get() = status == 401
    /** Uppladdningssessionen finns inte längre och måste startas om. */
    val sessionGone: Boolean get() = status == 404 || status == 410
    /** T.ex. slut på dagskvoten. Lönar sig inte att försöka igen direkt. */
    val forbidden: Boolean get() = status == 403
    /** En dygnsgräns är nådd, så inga fler klipp går att ladda upp just nu. */
    val dailyLimit: Boolean get() = YouTubeUpload.isDailyLimit(reason)
}

data class VideoMetadata(val title: String, val description: String)

/**
 * YouTubes återupptagbara uppladdning (videos.insert med uploadType=resumable). Sessionens adress
 * sparas på klippet, så att en avbruten uppladdning fortsätter där den slutade.
 */
class YouTubeUploader(private val resolver: ContentResolver) {

    /** Startar en uppladdningssession och returnerar dess adress. */
    suspend fun start(token: String, meta: VideoMetadata, size: Long, mimeType: String): String =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put(
                    "snippet",
                    JSONObject()
                        .put("title", meta.title.take(100))
                        .put("description", meta.description.take(5000))
                        .put("categoryId", SPORTS_CATEGORY),
                )
                .put("status", JSONObject().put("privacyStatus", "unlisted"))
                .toString().toByteArray(Charsets.UTF_8)
            val conn = open(START_URL, "POST", token).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("X-Upload-Content-Length", size.toString())
                setRequestProperty("X-Upload-Content-Type", mimeType)
                setFixedLengthStreamingMode(body.size)
            }
            try {
                conn.outputStream.use { it.write(body) }
                val status = conn.responseCode
                if (status != 200) throw error(conn, status)
                conn.getHeaderField("Location") ?: throw YouTubeException(500, "YouTube skickade ingen uppladdningsadress")
            } finally {
                conn.disconnect()
            }
        }

    /** Frågar hur mycket YouTube har tagit emot. Returnerar videons id om uppladdningen redan är klar. */
    suspend fun status(token: String, sessionUrl: String, size: Long): Progress = withContext(Dispatchers.IO) {
        val conn = open(sessionUrl, "PUT", token).apply {
            doOutput = true
            setRequestProperty("Content-Range", "bytes */$size")
            setFixedLengthStreamingMode(0)
        }
        try {
            conn.outputStream.close()
            handle(conn, conn.responseCode)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Skickar filen från [offset] i bitar. [onProgress] får antal skickade byte. Returnerar videons id.
     */
    suspend fun upload(
        token: String,
        sessionUrl: String,
        uri: Uri,
        size: Long,
        mimeType: String,
        offset: Long,
        onProgress: suspend (Long) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        var sent = offset
        val input = resolver.openInputStream(uri) ?: throw IOException("Filen går inte att öppna")
        input.use { stream ->
            stream.skipFully(sent)
            while (true) {
                ensureActive()
                val length = YouTubeUpload.chunkLength(sent, size)
                val conn = open(sessionUrl, "PUT", token).apply {
                    doOutput = true
                    setRequestProperty("Content-Type", mimeType)
                    setRequestProperty("Content-Range", YouTubeUpload.contentRange(sent, length, size))
                    setFixedLengthStreamingMode(length)
                }
                val progress = try {
                    conn.outputStream.use { out -> stream.copyExactly(out, length) }
                    handle(conn, conn.responseCode)
                } finally {
                    conn.disconnect()
                }
                when (progress) {
                    is Progress.Done -> return@withContext progress.videoId
                    is Progress.Partial -> {
                        // YouTube kan ha tagit emot mindre än hela biten: läs om från rätt ställe.
                        if (progress.nextOffset != sent + length) {
                            return@withContext upload(token, sessionUrl, uri, size, mimeType, progress.nextOffset, onProgress)
                        }
                        sent = progress.nextOffset
                        onProgress(sent)
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
    }

    sealed interface Progress {
        data class Partial(val nextOffset: Long) : Progress
        data class Done(val videoId: String) : Progress
    }

    private fun handle(conn: HttpURLConnection, status: Int): Progress = when (status) {
        200, 201 -> {
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            Progress.Done(JSONObject(text).getString("id"))
        }
        308 -> Progress.Partial(YouTubeUpload.nextOffset(conn.getHeaderField("Range")))
        else -> throw error(conn, status)
    }

    private fun open(url: String, method: String, token: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 120_000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun error(conn: HttpURLConnection, status: Int): YouTubeException {
        val text = runCatching { conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull().orEmpty()
        val err = runCatching { JSONObject(text).getJSONObject("error") }.getOrNull()
        val reason = err?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason")?.ifBlank { null }
        val message = listOfNotNull(err?.optString("message")?.ifBlank { null }, reason).joinToString(" – ")
        return YouTubeException(status, message.ifEmpty { "HTTP $status" }, reason)
    }

    private fun InputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) {
                if (read() < 0) throw IOException("Filen är kortare än väntat")
                left--
            } else {
                left -= skipped
            }
        }
    }

    private fun InputStream.copyExactly(out: java.io.OutputStream, length: Long) {
        val buf = ByteArray(64 * 1024)
        var left = length
        while (left > 0) {
            val n = read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException("Filen är kortare än väntat")
            out.write(buf, 0, n)
            left -= n
        }
    }

    companion object {
        private const val START_URL =
            "https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status"
        private const val SPORTS_CATEGORY = "17"
    }
}

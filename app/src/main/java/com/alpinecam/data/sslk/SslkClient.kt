package com.alpinecam.data.sslk

import android.util.Base64
import com.alpinecam.data.UploadImage
import com.alpinecam.domain.SslkAnalysis
import com.alpinecam.domain.SslkRider
import com.alpinecam.domain.SslkSession
import com.alpinecam.domain.SslkVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToInt

/** Ett fel från SSLK Pass. [status] 401 betyder att inloggningen gått ut. */
class SslkException(val status: Int, message: String) : IOException(message) {
    val unauthorized: Boolean get() = status == 401
}

data class SslkLogin(val token: String, val username: String, val role: String, val groups: List<String>)

/** Det som skickas för en film (`POST`/`PUT /api/videos`). */
data class SslkVideoRequest(
    val youtubeId: String,
    val date: LocalDate,
    val title: String,
    val sessionId: String?,
    val riderIds: List<String>,
)

/**
 * Klient för SSLK Pass befintliga API (hampus-k/sslk-training-planner). Inloggningen är samma
 * cookie (`sslk_session`) som webbappen använder; den skickas med som Cookie-header.
 */
class SslkClient(private val baseUrl: String, private val token: String? = null) {

    suspend fun login(username: String, password: String): SslkLogin {
        val body = JSONObject().put("username", username).put("password", password)
        val res = request("POST", "/api/auth/login", body)
        val cookie = res.setCookies.firstNotNullOfOrNull { parseCookie(it, COOKIE) }
            ?: throw SslkException(500, "SSLK Coachen skickade ingen inloggning")
        val json = JSONObject(res.body)
        return SslkLogin(
            token = cookie,
            username = json.optString("username", username),
            role = json.optString("role"),
            groups = json.optJSONArray("groups").strings(),
        )
    }

    suspend fun me(): SslkLogin? {
        val body = request("GET", "/api/auth/me").body
        if (body.isBlank() || body == "null") return null
        val json = JSONObject(body)
        return SslkLogin(token.orEmpty(), json.optString("username"), json.optString("role"), json.optJSONArray("groups").strings())
    }

    suspend fun riders(): List<SslkRider> {
        val arr = JSONArray(request("GET", "/api/riders").body)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SslkRider(id = o.getString("id"), name = o.optString("name"), group = o.optString("group"))
        }
    }

    suspend fun sessions(): List<SslkSession> {
        val arr = JSONArray(request("GET", "/api/sessions").body)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val date = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull() ?: return@mapNotNull null
            SslkSession(
                id = o.getString("id"),
                date = date,
                start = o.optString("start"),
                title = o.optString("title"),
                place = o.optString("place"),
                groups = o.optJSONArray("groups").strings(),
                published = o.optBoolean("published", true),
            )
        }
    }

    /** Skapar en film och returnerar dess id. */
    suspend fun createVideo(v: SslkVideoRequest): String =
        JSONObject(request("POST", "/api/videos", v.toJson()).body).getString("id")

    suspend fun updateVideo(id: String, v: SslkVideoRequest) {
        request("PUT", "/api/videos/$id", v.toJson())
    }

    /** Tar bort en film. En film som redan är borta räknas som borttagen. */
    suspend fun deleteVideo(id: String) {
        try {
            request("DELETE", "/api/videos/$id")
        } catch (e: SslkException) {
            if (e.status != 404) throw e
        }
    }

    suspend fun videos(): List<SslkVideo> {
        val arr = JSONArray(request("GET", "/api/videos").body)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SslkVideo(o.getString("id"), o.optString("youtubeId"), o.optJSONArray("riderIds").strings())
        }
    }

    /** Skapar en åkaranalys och returnerar dess id. */
    suspend fun createAnalysis(a: SslkAnalysis, image: UploadImage?): String =
        JSONObject(request("POST", "/api/analyses", a.toJson(image)).body).getString("id")

    suspend fun updateAnalysis(id: String, a: SslkAnalysis, image: UploadImage?) {
        request("PUT", "/api/analyses/$id", a.toJson(image))
    }

    /** Tar bort en åkaranalys. En som redan är borta räknas som borttagen. */
    suspend fun deleteAnalysis(id: String) {
        try {
            request("DELETE", "/api/analyses/$id")
        } catch (e: SslkException) {
            if (e.status != 404) throw e
        }
    }

    /** Rubriken lämnas tom: analysen visas under filmen, som redan har en. */
    private fun SslkAnalysis.toJson(image: UploadImage?): JSONObject = JSONObject()
        .put("title", "")
        .put("note", note)
        .put("date", date.toString())
        .put("riderIds", JSONArray(listOf(riderId)))
        .put("shapes", JSONArray())
        .apply {
            if (sessionId != null) put("sessionId", sessionId)
            if (videoId != null) put("videoId", videoId)
            if (image != null) {
                put("image", "data:image/jpeg;base64," + Base64.encodeToString(image.jpeg, Base64.NO_WRAP))
                // SSLK Pass räknar höjden när bredden är 1000.
                put("height", (image.height * 1000.0 / image.width).roundToInt())
            }
        }

    private fun SslkVideoRequest.toJson(): JSONObject = JSONObject()
        .put("youtube", youtubeId)
        .put("date", date.toString())
        .put("title", title)
        .apply { if (sessionId != null) put("sessionId", sessionId) }
        .put("riderIds", JSONArray(riderIds))
        .put("groups", JSONArray())

    private class Response(val body: String, val setCookies: List<String>)

    private suspend fun request(method: String, path: String, body: JSONObject? = null): Response =
        withContext(Dispatchers.IO) {
            val conn = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (token != null) setRequestProperty("Cookie", "$COOKIE=$token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = conn.responseCode
                val stream = if (status >= 400) conn.errorStream else conn.inputStream
                val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (status !in 200..299) {
                    val message = runCatching { JSONObject(text).optString("error") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: "HTTP $status"
                    throw SslkException(status, message)
                }
                val cookies = conn.headerFields.entries
                    .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { it.value }
                Response(text, cookies)
            } finally {
                conn.disconnect()
            }
        }

    companion object {
        const val COOKIE = "sslk_session"

        /** Tillfällig adress tills SSLK Coachen har en officiell. */
        const val DEFAULT_URL = "https://sslk-pass-f2bqg0bkesftazdu.northeurope-01.azurewebsites.net"

        /** Tidigare standardadresser. De byts mot [DEFAULT_URL]. Lägg till den gamla här när standardadressen ändras. */
        val OLD_DEFAULT_URLS = setOf("https://sslk-pass.azurewebsites.net")

        /** Läser värdet för [name] ur en Set-Cookie-header. Null om headern gäller en annan cookie eller tömmer den. */
        fun parseCookie(header: String, name: String): String? {
            val first = header.substringBefore(';').trim()
            val key = first.substringBefore('=', "")
            val value = first.substringAfter('=', "")
            return if (key == name && value.isNotEmpty()) value else null
        }

        private fun JSONArray?.strings(): List<String> =
            if (this == null) emptyList() else (0 until length()).map { getString(it) }
    }
}

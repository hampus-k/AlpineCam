package com.alpinecam.data.youtube

import android.content.Context
import android.net.Uri
import android.util.Log
import com.alpinecam.data.MediaStorage
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.FileNaming
import com.alpinecam.domain.SslkSync
import com.alpinecam.domain.YouTubeUpload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Inloggningen måste göras om i appen (Googles dialog), t.ex. efter att åtkomsten tagits bort. */
class YouTubeConsentNeeded : Exception("Logga in på YouTube igen i inställningarna")

/** [failed] är klipp som inte gick att ladda upp. [dailyLimit] betyder att YouTube inte tar emot fler i dag. */
data class YouTubeSyncResult(val uploaded: Int = 0, val failed: Int = 0, val dailyLimit: Boolean = false)

/** Hur långt synken har kommit, för passvyn. */
data class YouTubeProgress(val clipIndex: Int, val clipCount: Int, val percent: Int)

/** Uppladdning av passets videoklipp till YouTube som olistade videor. */
class YouTubeRepository(
    private val context: Context,
    private val db: AlpineCamDatabase,
    private val storage: MediaStorage,
    val store: YouTubeStore,
) {
    private val clipDao = db.clipDao()
    private val sessionDao = db.sessionDao()
    private val racerDao = db.racerDao()
    private val uploader = YouTubeUploader(context.contentResolver)

    private val _retryErrors = MutableStateFlow<Set<Long>>(emptySet())

    /** Pass vars synk misslyckades och ska försökas igen. */
    val retryErrors: StateFlow<Set<Long>> = _retryErrors.asStateFlow()

    fun setRetryError(sessionId: Long, failed: Boolean) =
        _retryErrors.update { if (failed) it + sessionId else it - sessionId }

    /** Håller köade synkar i takt med inställningen för wifi, även sådana som köades före en ändring. */
    suspend fun followNetworkSetting() =
        store.settings.map { it.wifiOnly }.distinctUntilChanged().collect { wifiOnly ->
            YouTubeSyncWorker.applyNetwork(context, sessionDao.getIds(), wifiOnly)
        }

    /** Klipp i passet som ska laddas upp: färdiga videor som inte har någon YouTube-länk. */
    suspend fun pendingClips(sessionId: Long): List<ClipEntity> =
        clipDao.getForSession(sessionId).filter { it.needsUpload() }

    /**
     * Laddar upp passets klipp ett i taget. Ett fel på ett klipp stoppar inte de andra. En nådd dygnsgräns
     * avslutar synken, och andra fel som gäller alla (inloggning, nätverk) kastas vidare så att den kan
     * försökas igen. Klipp som redan är uppladdade behåller sin länk och kan publiceras i samtliga fall.
     */
    suspend fun syncSession(sessionId: Long, onProgress: suspend (YouTubeProgress) -> Unit): YouTubeSyncResult {
        val session = sessionDao.get(sessionId) ?: return YouTubeSyncResult()
        val clips = pendingClips(sessionId)
        val racers = racerDao.getAll().associateBy { it.id }
        var token = token()
        var uploaded = 0
        var failed = 0
        for ((index, original) in clips.withIndex()) {
            // Läs om klippet: det kan ha taggats om eller fått en länk sedan listan hämtades.
            val clip = clipDao.get(original.id)?.takeIf { it.needsUpload() } ?: continue
            val uri = Uri.parse(clip.uri!!)
            val size = storage.size(uri)
            if (size <= 0) {
                Log.w(TAG, "${clip.fileName}: filen går inte att läsa")
                failed++
                continue
            }
            val racer = clip.racerId?.let { racers[it] }
            val meta = VideoMetadata(
                title = SslkSync.videoTitle(racer?.firstName ?: "Okänd åkare", racer?.lastName.orEmpty(), session.discipline, session.date, clip.runNumber),
                description = YouTubeUpload.description(session.location, session.discipline, session.date),
            )
            val mime = FileNaming.mimeType(ClipType.VIDEO)
            suspend fun report(sent: Long) = onProgress(YouTubeProgress(index + 1, clips.size, (sent * 100 / size).toInt()))
            report(0)

            var attempt = 0
            while (true) {
                try {
                    val videoId = uploadOne(token, clip.id, uri, size, mime, meta) { report(it) }
                    val fresh = clipDao.get(clip.id) ?: break
                    clipDao.update(
                        fresh.copy(
                            youtubeId = videoId,
                            youtubeUploadUri = null,
                            sslkNeedsUpdate = fresh.sslkVideoId != null,
                        )
                    )
                    uploaded++
                    break
                } catch (e: YouTubeException) {
                    when {
                        e.dailyLimit -> {
                            Log.w(TAG, "${clip.fileName}: ${e.message}")
                            return YouTubeSyncResult(uploaded, failed, dailyLimit = true)
                        }
                        e.unauthorized && attempt == 0 -> {
                            // Token har gått ut: hämta en ny och försök en gång till.
                            YouTubeAuth.clearToken(context, token)
                            token = token()
                            attempt++
                        }
                        e.sessionGone && attempt == 0 -> {
                            clipDao.get(clip.id)?.let { clipDao.update(it.copy(youtubeUploadUri = null)) }
                            attempt++
                        }
                        e.unauthorized || e.forbidden || e.status >= 500 -> throw e
                        else -> {
                            Log.w(TAG, "${clip.fileName}: ${e.message}")
                            failed++
                            break
                        }
                    }
                }
            }
        }
        return YouTubeSyncResult(uploaded, failed)
    }

    private suspend fun uploadOne(
        token: String,
        clipId: Long,
        uri: Uri,
        size: Long,
        mime: String,
        meta: VideoMetadata,
        onProgress: suspend (Long) -> Unit,
    ): String {
        val saved = clipDao.get(clipId)?.youtubeUploadUri
        val session = saved ?: uploader.start(token, meta, size, mime).also { url ->
            clipDao.get(clipId)?.let { clipDao.update(it.copy(youtubeUploadUri = url)) }
        }
        val offset = if (saved == null) {
            0L
        } else {
            when (val p = uploader.status(token, session, size)) {
                is YouTubeUploader.Progress.Done -> return p.videoId
                is YouTubeUploader.Progress.Partial -> p.nextOffset
            }
        }
        onProgress(offset)
        return uploader.upload(token, session, uri, size, mime, offset, onProgress)
    }

    private suspend fun token(): String = when (val r = YouTubeAuth.authorize(context)) {
        is YouTubeAuthResult.Token -> r.accessToken
        is YouTubeAuthResult.NeedsConsent -> {
            store.setConnected(false)
            throw YouTubeConsentNeeded()
        }
    }

    private fun ClipEntity.needsUpload() =
        type == ClipType.VIDEO && status == ClipStatus.DONE && uri != null && youtubeId == null

    private companion object {
        const val TAG = "YouTubeSync"
    }
}

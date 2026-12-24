package com.alpinecam.data

import android.net.Uri
import androidx.room.withTransaction
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.data.db.SessionEntity
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.FileNaming
import com.alpinecam.domain.RunClip
import com.alpinecam.domain.RunNumbers
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ClipRepository(
    private val db: AlpineCamDatabase,
    private val storage: MediaStorage,
    private val analysisImages: AnalysisImages,
) {
    private val dao = db.clipDao()
    private val racerDao = db.racerDao()
    private val analysisDao = db.analysisDao()

    fun observeForSession(sessionId: Long) = dao.observeForSession(sessionId)
    fun observe(clipId: Long) = dao.observe(clipId)

    /**
     * Skapar raden för ett nytt klipp innan inspelningen startar (status RECORDING), så att
     * en krasch mitt i kan upptäckas vid nästa start.
     */
    suspend fun beginClip(
        session: SessionEntity,
        racer: RacerEntity?,
        type: ClipType,
        startedAt: Long = System.currentTimeMillis(),
    ): ClipEntity = db.withTransaction {
        val existing = dao.getForSession(session.id).map { it.toRunClip() }
        val stub = RunClip(id = NEW_ID, racerId = racer?.id, type = type, startedAt = startedAt)
        val run = RunNumbers.assign(existing + stub)[NEW_ID]
        val folder = FileNaming.sessionFolder(session.date, session.location, session.discipline)
        val clip = ClipEntity(
            sessionId = session.id,
            racerId = racer?.id,
            type = type,
            startedAt = startedAt,
            fileName = fileName(racer, run, type, startedAt),
            relativePath = when (type) {
                ClipType.VIDEO -> FileNaming.videoRelativePath(folder)
                ClipType.PHOTO -> FileNaming.photoRelativePath(folder)
            },
            runNumber = run,
            status = ClipStatus.RECORDING,
        )
        clip.copy(id = dao.insert(clip))
    }

    suspend fun get(clipId: Long): ClipEntity? = dao.get(clipId)

    suspend fun finishClip(clipId: Long, uri: Uri, durationMs: Long) {
        val clip = dao.get(clipId) ?: return
        dao.update(clip.copy(uri = uri.toString(), durationMs = durationMs, status = ClipStatus.DONE))
    }

    /** Tar bort raden, klippets analyser och filen om den finns. */
    suspend fun discard(clipId: Long) {
        val clip = dao.get(clipId) ?: return
        clip.uri?.let { storage.delete(Uri.parse(it)) }
        val images = analysisDao.getForClip(clipId).flatMap { it.files }
        dao.delete(clipId)
        analysisImages.delete(images)
    }

    suspend fun delete(clipIds: Collection<Long>) = clipIds.forEach { discard(it) }

    /** Taggar om ett klipp till en annan åkare (eller okänd). Åknummer och filnamn räknas om. */
    suspend fun retag(clipId: Long, racerId: Long?) {
        val clip = dao.get(clipId) ?: return
        if (clip.racerId == racerId) return
        // En publicerad film följer med till den nya åkaren vid nästa publicering (SP-08).
        dao.update(clip.copy(racerId = racerId, sslkNeedsUpdate = clip.sslkVideoId != null))
        renumberSession(clip.sessionId)
    }

    /**
     * Räknar om åknumren i ett pass och byter filnamn på de filer vars namn inte längre
     * stämmer, så att filen och databasen alltid säger samma sak.
     */
    suspend fun renumberSession(sessionId: Long) {
        val clips = dao.getForSession(sessionId)
        val runs = RunNumbers.assign(clips.map { it.toRunClip() })
        val racers = racerDao.getAll().associateBy { it.id }
        for (clip in clips) {
            if (clip.status == ClipStatus.RECORDING) continue
            val run = runs[clip.id]
            val newName = fileName(clip.racerId?.let { racers[it] }, run, clip.type, clip.startedAt)
            if (run == clip.runNumber && newName == clip.fileName) continue
            val renamed = clip.uri == null || clip.status == ClipStatus.MISSING ||
                storage.rename(Uri.parse(clip.uri), newName)
            dao.update(
                clip.copy(
                    runNumber = run,
                    fileName = if (renamed) newName else clip.fileName,
                    // Åknumret står i filmens rubrik i SSLK Pass.
                    sslkNeedsUpdate = clip.sslkNeedsUpdate || (run != clip.runNumber && clip.sslkVideoId != null),
                )
            )
        }
    }

    /** Markerar klipp vars fil tagits bort utanför appen som "saknas", och tvärtom. */
    suspend fun verifyFiles(sessionId: Long) {
        for (clip in dao.getForSession(sessionId)) {
            val uri = clip.uri ?: continue
            val exists = storage.exists(Uri.parse(uri))
            when {
                clip.status == ClipStatus.DONE && !exists -> dao.update(clip.copy(status = ClipStatus.MISSING))
                clip.status == ClipStatus.MISSING && exists -> dao.update(clip.copy(status = ClipStatus.DONE))
            }
        }
    }

    /**
     * Körs vid appstart. Klipp som fortfarande har status RECORDING blev avbrutna av en krasch.
     * En klar fil räddas; en halvfärdig video (fortfarande IS_PENDING) kan inte spelas upp och städas bort.
     */
    suspend fun recoverInterrupted() {
        for (clip in dao.getByStatus(ClipStatus.RECORDING)) {
            val uri = clip.uri?.let(Uri::parse)
            if (uri != null && storage.exists(uri)) {
                dao.update(clip.copy(status = ClipStatus.DONE))
                continue
            }
            val found = storage.findIncludingPending(clip.type, clip.fileName, clip.relativePath)
            val complete = found.firstOrNull { !it.pending }
            found.filter { it.pending }.forEach { storage.delete(it.uri) }
            if (complete != null) {
                // Filen hann bli klar innan appen dog: rädda klippet.
                dao.update(clip.copy(uri = complete.uri.toString(), status = ClipStatus.DONE))
            } else {
                dao.delete(clip.id)
            }
        }
    }

    private fun fileName(racer: RacerEntity?, run: Int?, type: ClipType, startedAt: Long): String {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAt), ZoneId.systemDefault())
        val base = FileNaming.clipBaseName(
            date = time.toLocalDate(),
            lastName = racer?.lastName,
            firstName = racer?.firstName,
            runNumber = run,
            time = time.toLocalTime(),
        )
        return base + "." + FileNaming.extension(type)
    }

    private fun ClipEntity.toRunClip() = RunClip(id, racerId, type, startedAt)

    private companion object {
        const val NEW_ID = -1L
    }
}

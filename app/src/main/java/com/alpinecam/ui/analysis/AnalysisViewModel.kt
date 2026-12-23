package com.alpinecam.ui.analysis

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.R
import com.alpinecam.data.StillChange
import com.alpinecam.data.db.AnalysisEntity
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.domain.CropRect
import com.alpinecam.domain.Drawing
import com.alpinecam.domain.DrawingCodec
import com.alpinecam.domain.PixelRect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AnalysisState(
    val clip: ClipEntity? = null,
    val racer: RacerEntity? = null,
    val analyses: List<AnalysisEntity> = emptyList(),
)

enum class DraftStage { DRAW, TEXT, PICK_STILL }

/** En analys som skrivs eller ändras just nu. */
data class AnalysisDraft(
    /** Analysen som ändras, eller null för en ny. */
    val existing: AnalysisEntity? = null,
    val text: String = existing?.text.orEmpty(),
    /** Stillbilden att rita på, utan ritningar. */
    val image: Bitmap? = null,
    /** [image] är tagen nu och finns inte sparad. */
    val newStill: Boolean = false,
    val positionMs: Long? = existing?.positionMs,
    val drawings: List<Drawing> = existing?.let { DrawingCodec.decode(it.drawings) }.orEmpty(),
    /** Null för hela stillbilden. */
    val crop: CropRect? = existing?.let { DrawingCodec.decodeCrop(it.crop) },
    val stage: DraftStage = DraftStage.TEXT,
    /** Utkastet att gå tillbaka till om ritandet eller bytet av stillbild avbryts. */
    val previous: AnalysisDraft? = null,
) {
    private val savedDrawings: List<Drawing> get() = existing?.let { DrawingCodec.decode(it.drawings) }.orEmpty()

    private val savedCrop: CropRect? get() = existing?.let { DrawingCodec.decodeCrop(it.crop) }
    private val edited: Boolean get() = drawings != savedDrawings || crop != savedCrop

    val stillChanged: Boolean get() = image != null && (newStill || edited)

    /** Något som användaren skulle sakna om utkastet kastades. En ny analys med bara en orörd stillbild räknas inte. */
    val hasChanges: Boolean
        get() = text != existing?.text.orEmpty() || edited || (existing != null && newStill)
    val canSave: Boolean get() = text.isNotBlank() || image != null || existing?.imageFile != null
}

class AnalysisViewModel(private val container: AppContainer, private val clipId: Long) : ViewModel() {
    val state: StateFlow<AnalysisState> = combine(
        container.clips.observe(clipId),
        container.racers.racers,
        container.analyses.observeForClip(clipId),
    ) { clip, racers, analyses ->
        AnalysisState(clip, racers.firstOrNull { it.id == clip?.racerId }, analyses)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalysisState())

    var draft by mutableStateOf<AnalysisDraft?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    /** En ny analys är sparad och vyn ska stängas. */
    var finished by mutableStateOf(false)
        private set

    /** Ett fel att visa för användaren (strängresurs). */
    var error by mutableStateOf<Int?>(null)
        private set

    fun errorShown() {
        error = null
    }

    fun writeText() {
        draft = AnalysisDraft()
    }

    fun edit(analysis: AnalysisEntity) {
        viewModelScope.launch {
            val base = (analysis.baseImageFile ?: analysis.imageFile)?.let { loadImage(it, preview = false) }
            draft = AnalysisDraft(existing = analysis, image = base)
        }
    }

    /** Ritar vidare på utkastets stillbild. */
    fun draw() = updateDraft { it.copy(stage = DraftStage.DRAW, previous = it) }

    /** Visar filmen igen, för att välja en annan stillbild till utkastet. */
    fun pickStill() = updateDraft { it.copy(stage = DraftStage.PICK_STILL, previous = it) }

    /** Tillbaka till texten utan det som ändrats sedan dess. */
    fun revertDraft() = updateDraft { it.previous ?: it }

    /** Beskär [frame] till det som syns på skärmen och öppnar ritvyn. */
    fun drawOn(frame: Bitmap?, crop: PixelRect?, positionMs: Long?) {
        if (frame == null || crop == null) {
            error = R.string.still_failed
            return
        }
        viewModelScope.launch {
            val image = withContext(Dispatchers.Default) { cropAndScale(frame, crop) }
            // Ett utkast som väntar på en ny stillbild behåller sin text. Ritningar och beskärning hör till den gamla bilden.
            draft = (draft ?: AnalysisDraft()).copy(
                image = image,
                newStill = true,
                positionMs = positionMs,
                drawings = emptyList(),
                crop = null,
                stage = DraftStage.DRAW,
            )
        }
    }

    fun updateDraft(change: (AnalysisDraft) -> AnalysisDraft) {
        if (!saving) draft = draft?.let(change)
    }

    fun discardDraft() {
        if (!saving) draft = null
    }

    fun save() {
        val d = draft ?: return
        if (saving || !d.canSave) return
        saving = true
        viewModelScope.launch {
            try {
                val still = d.image?.takeIf { d.stillChanged }?.let { image ->
                    StillChange(
                        newBase = image.takeIf { d.newStill },
                        rendered = if (d.drawings.isEmpty() && d.crop == null) null
                        else withContext(Dispatchers.Default) { renderDrawings(image, d.drawings, d.crop) },
                        drawings = d.drawings,
                        crop = d.crop,
                        positionMs = d.positionMs,
                    )
                }
                container.analyses.save(clipId, d.existing, d.text.trim(), still)
                if (d.existing == null) finished = true
                draft = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = R.string.save_analysis_failed
            } finally {
                saving = false
            }
        }
    }

    fun delete(analysis: AnalysisEntity) {
        viewModelScope.launch { container.analyses.delete(analysis) }
    }

    suspend fun loadImage(name: String, preview: Boolean): Bitmap? = container.analyses.loadImage(name, preview)

    private fun cropAndScale(frame: Bitmap, crop: PixelRect): Bitmap {
        val cropped = Bitmap.createBitmap(frame, crop.left, crop.top, crop.width, crop.height)
        val factor = MAX_IMAGE_SIDE.toFloat() / maxOf(crop.width, crop.height)
        if (factor >= 1f) return cropped
        return Bitmap.createScaledBitmap(
            cropped,
            (crop.width * factor).toInt().coerceAtLeast(1),
            (crop.height * factor).toInt().coerceAtLeast(1),
            true,
        )
    }

    private companion object {
        /** Räcker för helskärm, och håller bilderna små även när filmen är i 4K. */
        const val MAX_IMAGE_SIDE = 1920
    }
}

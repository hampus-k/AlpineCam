package com.alpinecam.ui.analysis

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alpinecam.AppContainer
import com.alpinecam.R
import com.alpinecam.data.db.AnalysisEntity
import com.alpinecam.data.db.ClipEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.domain.Drawing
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

/** En analys som skrivs just nu. */
data class AnalysisDraft(
    /** Analysen som ändras, eller null för en ny. */
    val existing: AnalysisEntity? = null,
    val text: String = existing?.text.orEmpty(),
    /** Ny stillbild att rita på, utan ritningar. */
    val image: Bitmap? = null,
    val positionMs: Long? = null,
    val drawings: List<Drawing> = emptyList(),
    /** Ritvyn visas först, sedan texten. */
    val drawing: Boolean = false,
) {
    val hasChanges: Boolean get() = drawings.isNotEmpty() || text != existing?.text.orEmpty()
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
        draft = AnalysisDraft(existing = analysis)
    }

    /** Beskär [frame] till det som syns på skärmen och öppnar ritvyn. */
    fun drawOn(frame: Bitmap?, crop: PixelRect?, positionMs: Long?) {
        if (frame == null || crop == null) {
            error = R.string.still_failed
            return
        }
        viewModelScope.launch {
            val image = withContext(Dispatchers.Default) { cropAndScale(frame, crop) }
            draft = AnalysisDraft(image = image, positionMs = positionMs, drawing = true)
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
                val text = d.text.trim()
                if (d.existing != null) {
                    container.analyses.setText(d.existing.id, text)
                } else {
                    val image = d.image?.let { withContext(Dispatchers.Default) { renderDrawings(it, d.drawings) } }
                    container.analyses.add(clipId, text, image, d.positionMs)
                    finished = true
                }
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

package com.alpinecam

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VolumeKey { UP, DOWN }

/** En volymknapp som hålls nere sedan [downTimeMs]. */
data class HeldKey(val key: VolumeKey, val downTimeMs: Long)

/**
 * Volymknapparna fångas i aktiviteten och skickas hit, men bara när kameravyn är öppen
 * ([active]). Annars fungerar de som vanligt.
 *
 * Kort tryck på valfri knapp ger en händelse i [presses] när knappen släpps (start/stopp).
 * Hålls knappen längre än [HOLD_MS] är det i stället zoom, och då kommer inget tryck.
 */
class VolumeKeys {
    @Volatile
    var active: Boolean = false
        set(value) {
            field = value
            if (!value) cancel()
        }

    private val _presses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val presses: SharedFlow<Unit> = _presses

    private val _held = MutableStateFlow<HeldKey?>(null)
    val held: StateFlow<HeldKey?> = _held.asStateFlow()

    /** Autorepeterade nedtryckningar och en andra knapp under tiden ignoreras. */
    fun down(key: VolumeKey, timeMs: Long) {
        if (_held.value == null) _held.value = HeldKey(key, timeMs)
    }

    /** [canceled] är sant när systemet tog över trycket, t.ex. för en skärmdump. */
    fun up(key: VolumeKey, timeMs: Long, canceled: Boolean = false) {
        val held = _held.value ?: return
        if (held.key != key) return
        _held.value = null
        if (!canceled && timeMs - held.downTimeMs < HOLD_MS) _presses.tryEmit(Unit)
    }

    /** Släpper en nedtryckt knapp utan att det räknas som ett tryck. */
    fun cancel() {
        _held.value = null
    }

    companion object {
        /** Tilltaget så att ett långsamt tryck med handske fortfarande räknas som ett kort tryck. */
        const val HOLD_MS = 400L
    }
}

package com.alpinecam.domain

import java.util.Locale
import kotlin.math.log2
import kotlin.math.pow

/** Ett streck på zoomhjulet. [major] har en siffra. */
data class ZoomTick(val ratio: Float, val major: Boolean)

/**
 * Zoomhjulets skala. Den räknas i fördubblingar (logaritmiskt), så att zoomen upplevs lika
 * snabb oavsett om man går från 1x till 2x eller från 5x till 10x.
 */
object ZoomScale {
    private val MAJORS = listOf(50, 100, 200, 500, 1000, 2000, 5000, 10000)

    /** Antal fördubblingar från [from] till [to]. Negativt när man zoomar ut. */
    fun doublings(from: Float, to: Float): Float = log2(to / from)

    /** Faktorn som motsvarar ett antal fördubblingar. */
    fun factor(doublings: Float): Float = 2f.pow(doublings)

    /** Strecken mellan [min] och [max], tätast där det behövs. */
    fun ticks(min: Float, max: Float): List<ZoomTick> {
        // Hundradelar, så att stegen blir exakta.
        val result = mutableListOf<ZoomTick>()
        var h = 10
        while (h <= max * 100 + 0.5f) {
            if (h >= min * 100 - 0.5f) result += ZoomTick(h / 100f, h in MAJORS)
            h += when {
                h < 200 -> 10
                h < 500 -> 25
                h < 1000 -> 50
                h < 2000 -> 100
                else -> 500
            }
        }
        return result
    }

    /** "1,4x", men utan decimal för hela tal och från 10x. */
    fun label(ratio: Float): String {
        val tenths = Math.round(ratio * 10)
        return if (tenths >= 100 || tenths % 10 == 0) {
            "${Math.round(tenths / 10f)}x"
        } else {
            String.format(Locale.forLanguageTag("sv"), "%.1fx", tenths / 10f)
        }
    }
}

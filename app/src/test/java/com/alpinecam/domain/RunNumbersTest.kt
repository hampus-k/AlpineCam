package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunNumbersTest {
    private fun video(id: Long, racer: Long?, t: Long) = RunClip(id, racer, ClipType.VIDEO, t)
    private fun photo(id: Long, racer: Long?, t: Long) = RunClip(id, racer, ClipType.PHOTO, t)

    @Test
    fun countsVideosPerRacerInTimeOrder() {
        val result = RunNumbers.assign(
            listOf(video(1, 10, 100), video(2, 20, 110), video(3, 10, 120), video(4, 10, 90))
        )
        assertEquals(2, result[1])
        assertEquals(1, result[2])
        assertEquals(3, result[3])
        assertEquals(1, result[4])
    }

    @Test
    fun photoTakesCurrentRun() {
        val result = RunNumbers.assign(
            listOf(photo(1, 10, 50), video(2, 10, 100), photo(3, 10, 105), video(4, 10, 200))
        )
        assertEquals(1, result[1])
        assertEquals(1, result[2])
        assertEquals(1, result[3])
        assertEquals(2, result[4])
    }

    @Test
    fun unknownRacerHasNoRun() {
        val result = RunNumbers.assign(listOf(video(1, null, 1), video(2, null, 2)))
        assertNull(result[1])
        assertNull(result[2])
        assertEquals(2, result.size)
    }

    @Test
    fun retagRenumbers() {
        // Klipp 2 flyttas från åkare 10 till 20: åkare 10:s senare åk räknas ner.
        val before = listOf(video(1, 10, 1), video(2, 10, 2), video(3, 10, 3))
        val after = before.map { if (it.id == 2L) it.copy(racerId = 20) else it }
        val result = RunNumbers.assign(after)
        assertEquals(1, result[1])
        assertEquals(1, result[2])
        assertEquals(2, result[3])
    }
}

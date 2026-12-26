package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class YouTubeUploadTest {
    @Test
    fun nextOffsetFromRange() {
        assertEquals(0L, YouTubeUpload.nextOffset(null))
        assertEquals(0L, YouTubeUpload.nextOffset(""))
        assertEquals(12346L, YouTubeUpload.nextOffset("bytes=0-12345"))
        assertEquals(1L, YouTubeUpload.nextOffset("bytes=0-0"))
    }

    @Test
    fun chunks() {
        val total = 20L * 1024 * 1024
        assertEquals(YouTubeUpload.CHUNK_BYTES, YouTubeUpload.chunkLength(0, total))
        assertEquals(4L * 1024 * 1024, YouTubeUpload.chunkLength(2 * YouTubeUpload.CHUNK_BYTES, total))
        assertEquals("bytes 0-9/100", YouTubeUpload.contentRange(0, 10, 100))
        assertEquals("bytes 90-99/100", YouTubeUpload.contentRange(90, 10, 100))
        assertEquals(0L, YouTubeUpload.CHUNK_BYTES % (256 * 1024))
    }

    @Test
    fun dailyLimits() {
        assertEquals(true, YouTubeUpload.isDailyLimit("uploadLimitExceeded"))
        assertEquals(true, YouTubeUpload.isDailyLimit("quotaExceeded"))
        assertEquals(false, YouTubeUpload.isDailyLimit("invalidTitle"))
        assertEquals(false, YouTubeUpload.isDailyLimit(null))
    }

    @Test
    fun description() {
        val d = LocalDate.parse("2026-12-20")
        assertEquals("Inspelad med AlpineCam · Åre · SL · 2026-12-20", YouTubeUpload.description(" Åre ", Discipline.SL, d))
        assertEquals("Inspelad med AlpineCam · 2026-12-20", YouTubeUpload.description("", Discipline.FREE, d))
    }
}

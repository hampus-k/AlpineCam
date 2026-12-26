package com.alpinecam.domain

/** Hjälp för YouTubes återupptagbara uppladdning (resumable upload). */
object YouTubeUpload {
    /** Storlek på varje bit som skickas. Måste vara en multipel av 256 KiB. */
    const val CHUNK_BYTES = 8L * 1024 * 1024

    /**
     * Nästa byte att skicka, utifrån Range-headern i ett 308-svar ("bytes=0-12345").
     * Saknas headern har servern inte tagit emot något.
     */
    fun nextOffset(range: String?): Long {
        val end = range?.trim()?.substringAfterLast('-', "")?.toLongOrNull() ?: return 0
        return end + 1
    }

    /** Content-Range för en bit från [offset] med [length] byte av [total]. */
    fun contentRange(offset: Long, length: Long, total: Long): String =
        "bytes $offset-${offset + length - 1}/$total"

    /** Längden på nästa bit. */
    fun chunkLength(offset: Long, total: Long, chunk: Long = CHUNK_BYTES): Long = minOf(chunk, total - offset)

    /**
     * Felkoder som gäller alla klipp till nästa dygn: kanalens gräns för antal videor
     * (`uploadLimitExceeded`) och appens API-kvot (`quotaExceeded`, `dailyLimitExceeded`).
     */
    fun isDailyLimit(reason: String?): Boolean =
        reason in setOf("uploadLimitExceeded", "quotaExceeded", "dailyLimitExceeded")

    /** Beskrivning på videon. */
    fun description(location: String, discipline: Discipline, date: java.time.LocalDate): String {
        val place = location.trim().ifEmpty { null }
        return listOfNotNull("Inspelad med AlpineCam", place, discipline.name.takeIf { discipline in setOf(Discipline.SL, Discipline.GS, Discipline.SG) }, date.toString())
            .joinToString(" · ")
    }
}

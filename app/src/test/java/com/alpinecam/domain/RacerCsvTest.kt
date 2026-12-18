package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RacerCsvTest {
    @Test
    fun roundTrip() {
        val racers = listOf(
            CsvRacer("Anna", "Svensson", "Åre SLK", listOf("U14", "U16"), 2012),
            CsvRacer("Bo", "Lind, jr", "IFK \"Snö\"", emptyList(), null),
        )
        val parsed = RacerCsv.parse(RacerCsv.write(racers))
        assertEquals(racers, parsed.racers)
        assertEquals(emptyList<Int>(), parsed.badLines)
    }

    @Test
    fun semicolonFromExcelWithBomAndSwedishHeader() {
        val text = "\uFEFFFörnamn;Efternamn;Klubb;Grupp;Födelseår\r\nAnna;Svensson;Åre SLK;U14;2012\r\n\r\nBo;Lind;IFK;;\r\n"
        val parsed = RacerCsv.parse(text)
        assertEquals(2, parsed.racers.size)
        assertEquals(listOf("U14"), parsed.racers[0].groups)
        assertEquals(2012, parsed.racers[0].birthYear)
        assertEquals(null, parsed.racers[1].birthYear)
    }

    @Test
    fun reportsBadLines() {
        val parsed = RacerCsv.parse("Anna,Svensson,K,U14,tolv\n,,K,U14,\nBo,Lind,K,,2011\n")
        assertEquals(listOf(1, 2), parsed.badLines)
        assertEquals(1, parsed.racers.size)
    }
}

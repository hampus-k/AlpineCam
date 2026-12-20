package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class FileNamingTest {
    private val date = LocalDate.of(2026, 12, 18)
    private val time = LocalTime.of(10, 15, 12)

    @Test
    fun specExample() {
        assertEquals(
            "2026-12-18_Svensson-Anna_ak03_101512",
            FileNaming.clipBaseName(date, "Svensson", "Anna", 3, time),
        )
    }

    @Test
    fun swedishLettersAndSpaces() {
        assertEquals("Ostberg-Asa", FileNaming.sanitize("Östberg Åsa"))
        assertEquals("Hallstrom", FileNaming.sanitize("Hällström"))
        assertEquals("Andre-Lof", FileNaming.sanitize(" André  Löf! "))
        assertEquals("af-Klint", FileNaming.sanitize("af_Klint"))
    }

    @Test
    fun unknownRacer() {
        assertEquals("2026-12-18_okand_101512", FileNaming.clipBaseName(date, null, null, null, time))
    }

    @Test
    fun runNumberPadding() {
        assertEquals(
            "2026-12-18_Lind-Bo_ak12_101512",
            FileNaming.clipBaseName(date, "Lind", "Bo", 12, time),
        )
    }

    @Test
    fun sessionFolder() {
        assertEquals("2026-12-18_Are_SL", FileNaming.sessionFolder(date, "Åre", Discipline.SL))
        assertEquals("2026-12-18_fri", FileNaming.sessionFolder(date, "  ", Discipline.FREE))
        assertEquals("Movies/AlpineCam/2026-12-18_fri/", FileNaming.videoRelativePath("2026-12-18_fri"))
    }
}

package com.alpinecam.domain

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Bygger mapp- och filnamn enligt specen:
 * `<datum>_<plats>_<disciplin>/` och `<datum>_<efternamn>-<förnamn>_ak<NN>_<HHmmss>.<ext>`.
 * Bara a–z, A–Z, 0–9, bindestreck och understreck. Å, ä och ö blir a, a och o.
 */
object FileNaming {
    const val APP_FOLDER = "AlpineCam"
    const val UNKNOWN_RACER = "okand"

    private val timeFormat = DateTimeFormatter.ofPattern("HHmmss")

    fun sanitize(input: String): String {
        val replaced = buildString {
            for (c in input.trim()) {
                append(
                    when (c) {
                        'å', 'ä' -> 'a'
                        'Å', 'Ä' -> 'A'
                        'ö', 'ø' -> 'o'
                        'Ö', 'Ø' -> 'O'
                        'æ' -> 'a'
                        'Æ' -> 'A'
                        else -> c
                    }
                )
            }
        }
        // Ta bort övriga accenter (é -> e, ü -> u).
        val noAccents = Normalizer.normalize(replaced, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return noAccents
            .replace(Regex("[\\s_]+"), "-")
            .replace(Regex("[^A-Za-z0-9-]"), "")
            .replace(Regex("-{2,}"), "-")
            .trim('-')
    }

    /** Undermapp för ett pass, t.ex. `2026-12-18_Are_SL`. Tom plats utelämnas. */
    fun sessionFolder(date: LocalDate, location: String, discipline: Discipline): String =
        listOf(date.toString(), sanitize(location), discipline.fileCode)
            .filter { it.isNotEmpty() }
            .joinToString("_")

    fun videoRelativePath(folder: String) = "Movies/$APP_FOLDER/$folder/"
    fun photoRelativePath(folder: String) = "Pictures/$APP_FOLDER/$folder/"

    /**
     * Filnamn utan ändelse, t.ex. `2026-12-18_Svensson-Anna_ak03_101512`.
     * Okänd åkare (efternamn och förnamn null) ger `2026-12-18_okand_101512`.
     */
    fun clipBaseName(
        date: LocalDate,
        lastName: String?,
        firstName: String?,
        runNumber: Int?,
        time: LocalTime,
    ): String {
        val who = if (lastName == null && firstName == null) {
            UNKNOWN_RACER
        } else {
            listOf(sanitize(lastName.orEmpty()), sanitize(firstName.orEmpty()))
                .filter { it.isNotEmpty() }
                .joinToString("-")
                .ifEmpty { UNKNOWN_RACER }
        }
        val parts = mutableListOf(date.toString(), who)
        if (runNumber != null) parts += "ak" + runNumber.toString().padStart(2, '0')
        parts += time.format(timeFormat)
        return parts.joinToString("_")
    }

    fun extension(type: ClipType) = when (type) {
        ClipType.VIDEO -> "mp4"
        ClipType.PHOTO -> "jpg"
    }

    fun mimeType(type: ClipType) = when (type) {
        ClipType.VIDEO -> "video/mp4"
        ClipType.PHOTO -> "image/jpeg"
    }
}

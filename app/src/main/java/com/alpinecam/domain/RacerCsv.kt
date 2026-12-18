package com.alpinecam.domain

/** En rad i CSV-filen för åkarregistret: förnamn, efternamn, klubb, grupp, födelseår. */
data class CsvRacer(
    val firstName: String,
    val lastName: String,
    val club: String,
    val groups: List<String>,
    val birthYear: Int?,
)

data class CsvParseResult(
    val racers: List<CsvRacer>,
    /** Radnummer (från 1) som inte gick att läsa. */
    val badLines: List<Int>,
)

/**
 * Läser och skriver åkarregistret som CSV. Både komma och semikolon fungerar som avgränsare
 * (svenska Excel sparar med semikolon). Flera grupper i samma cell skiljs med `|`.
 */
object RacerCsv {
    val HEADER = listOf("fornamn", "efternamn", "klubb", "grupp", "fodelsear")
    private const val GROUP_SEPARATOR = '|'

    fun write(racers: List<CsvRacer>): String = buildString {
        appendLine(HEADER.joinToString(","))
        for (r in racers) {
            val cells = listOf(
                r.firstName,
                r.lastName,
                r.club,
                r.groups.joinToString(GROUP_SEPARATOR.toString()),
                r.birthYear?.toString().orEmpty(),
            )
            appendLine(cells.joinToString(",") { quote(it) })
        }
    }

    fun parse(text: String): CsvParseResult {
        val lines = text.removePrefix("\uFEFF").lines()
        val firstContent = lines.firstOrNull { it.isNotBlank() } ?: return CsvParseResult(emptyList(), emptyList())
        val delimiter = if (firstContent.count { it == ';' } > firstContent.count { it == ',' }) ';' else ','

        val racers = mutableListOf<CsvRacer>()
        val bad = mutableListOf<Int>()
        var headerSkipped = false
        lines.forEachIndexed { index, line ->
            if (line.isBlank()) return@forEachIndexed
            val cells = splitLine(line, delimiter).map { it.trim() }
            if (!headerSkipped) {
                headerSkipped = true
                if (isHeader(cells)) return@forEachIndexed
            }
            val first = cells.getOrNull(0).orEmpty()
            val last = cells.getOrNull(1).orEmpty()
            if (first.isEmpty() && last.isEmpty()) {
                bad += index + 1
                return@forEachIndexed
            }
            val yearCell = cells.getOrNull(4).orEmpty()
            val year = yearCell.toIntOrNull()
            if (yearCell.isNotEmpty() && (year == null || year !in 1900..2100)) {
                bad += index + 1
                return@forEachIndexed
            }
            racers += CsvRacer(
                firstName = first,
                lastName = last,
                club = cells.getOrNull(2).orEmpty(),
                groups = cells.getOrNull(3).orEmpty()
                    .split(GROUP_SEPARATOR)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() },
                birthYear = year,
            )
        }
        return CsvParseResult(racers, bad)
    }

    private fun isHeader(cells: List<String>): Boolean {
        val first = cells.firstOrNull()?.lowercase().orEmpty()
        return first in setOf("fornamn", "förnamn", "first name", "firstname", "first_name")
    }

    private fun quote(value: String): String =
        if (value.any { it == ',' || it == ';' || it == '"' || it == '\n' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    private fun splitLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == delimiter && !inQuotes -> {
                    out += cur.toString(); cur.clear()
                }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }
}

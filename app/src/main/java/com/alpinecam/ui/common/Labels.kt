package com.alpinecam.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alpinecam.R
import com.alpinecam.domain.Discipline
import com.alpinecam.domain.SessionStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun disciplineLabel(d: Discipline): String = stringResource(
    when (d) {
        Discipline.SL -> R.string.discipline_sl
        Discipline.GS -> R.string.discipline_gs
        Discipline.SG -> R.string.discipline_sg
        Discipline.FREE -> R.string.discipline_free
        Discipline.OTHER -> R.string.discipline_other
    }
)

@Composable
fun statusLabel(s: SessionStatus): String = stringResource(
    when (s) {
        SessionStatus.PLANNED -> R.string.status_planned
        SessionStatus.ONGOING -> R.string.status_ongoing
        SessionStatus.FINISHED -> R.string.status_finished
    }
)

private val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.forLanguageTag("sv"))

fun formatDate(date: LocalDate): String = date.format(dateFormat)

/** Datum och eventuell starttid, t.ex. "sön 27 dec. 2026 10:00". */
fun formatDateTime(date: LocalDate, start: String?): String =
    listOf(formatDate(date), start.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/** Position i en film med hundradelar, t.ex. "0:03,42". */
fun formatPosition(ms: Long): String = "%s,%02d".format(formatDuration(ms), ms % 1000 / 10)

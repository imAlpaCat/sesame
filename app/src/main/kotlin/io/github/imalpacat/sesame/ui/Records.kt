package io.github.imalpacat.sesame.ui

import io.github.imalpacat.sesame.data.HistoryEntry
import io.github.imalpacat.sesame.data.HistoryKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How the guest Wi-Fi was signed in on one day. Automatic wins: that is the question the home screen answers. */
enum class DayMark { None, Manual, Automatic }

data class Day(val date: LocalDate, val mark: DayMark)

fun HistoryEntry.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(wallMillis).atZone(zone).toLocalDate()

fun week(history: List<HistoryEntry>, today: LocalDate, zone: ZoneId): List<Day> {
    val signIns = history.filter { it.kind == HistoryKind.SignedIn }.groupBy { it.date(zone) }
    return (6L downTo 0).map { ago ->
        val date = today.minusDays(ago)
        val entries = signIns[date].orEmpty()
        Day(
            date,
            if (entries.isEmpty()) {
                DayMark.None
            } else if (entries.any { it.automatic }) {
                DayMark.Automatic
            } else {
                DayMark.Manual
            }
        )
    }
}

/** What people look for in the records. The steps in between are in the diagnostics. */
fun results(history: List<HistoryEntry>, zone: ZoneId): Map<LocalDate, List<HistoryEntry>> =
    history.filter { it.kind in setOf(HistoryKind.SignedIn, HistoryKind.Failed, HistoryKind.FoundOnline) }.groupBy { it.date(zone) }

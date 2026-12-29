package gr.matchbell.app

import java.time.Instant
import java.time.LocalDate

/** The match list is independent of notification preferences and includes earlier kick-offs. */
fun programmeRows(events: List<Broadcast>, today: LocalDate, dateKey: String,
                  view: String, prefs: Preferences, query: String = ""): List<Broadcast> {
    val week = today..today.plusDays(6)
    return events.filter { e ->
        e.local.toLocalDate() in week && (dateKey == "week" || e.localDay == dateKey) &&
            (query.isBlank() || e.searchText.contains(query)) && when (view) {
                "matches" -> !e.isShow
                "mine" -> prefs.interested(e)
                "stars" -> e.id in prefs.favorites
                else -> e.id in prefs.manual ||
                    ((prefs.channelVisible(e) || e.id in prefs.favorites) && prefs.inScope(e))
            }
    }.sortedWith(compareBy({ it.startsAt }, { it.title }, { it.channel }, { it.id }))
}

fun minutesUntil(now: Instant, start: Instant): Long =
    ((start.toEpochMilli() - now.toEpochMilli() + 59_999L) / 60_000L).coerceAtLeast(0)

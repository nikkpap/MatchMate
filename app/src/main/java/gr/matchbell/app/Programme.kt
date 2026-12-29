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

fun personal(e: Broadcast, p: Preferences) = !e.isShow && e.id !in p.muted &&
    (e.id in p.favorites || p.interested(e))

/** The guide has no end time. Mark a possible clash, never a confirmed end. */
fun overlaps(events: List<Broadcast>, p: Preferences): Map<String,List<Broadcast>> {
    val selected = events.filter { personal(it,p) }.sortedBy { it.startsAt }
    return selected.associate { e ->
        e.id to selected.filter { other ->
            val earlier = if (e.startsAt <= other.startsAt) e else other
            val window = when (earlier.sport) { "basket" -> 120; "podosfairo" -> 115; else -> 90 }
            e.id != other.id && normalized(e.title) != normalized(other.title) &&
                kotlin.math.abs(e.startsAt.epochSecond - other.startsAt.epochSecond) < window * 60L
        }
    }.filterValues { it.isNotEmpty() }
}

data class GuideChange(val old: Broadcast,val current: Broadcast?)
fun guideChanges(old: List<Broadcast>, fresh: List<Broadcast>, p: Preferences, now: Instant): List<GuideChange> {
    if (fresh.isEmpty()) return emptyList()
    val byId = fresh.associateBy { it.id }
    return old.filter { it.startsAt > now && personal(it,p) }.mapNotNull { e ->
        val n = byId[e.id] ?: fresh.singleOrNull { it.sport == e.sport && it.title == e.title }
        if (n == null && fresh.none { it.localDay == e.localDay }) return@mapNotNull null
        if (n != null && n.startsAt == e.startsAt && n.channel == e.channel && n.title == e.title &&
            !(n.description != e.description && normalized(n.description).contains("αναβολ"))) return@mapNotNull null
        GuideChange(e,n)
    }
}

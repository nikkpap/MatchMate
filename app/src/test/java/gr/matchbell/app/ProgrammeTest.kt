package gr.matchbell.app

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ProgrammeTest {
    private val today = LocalDate.of(2026, 12, 29)
    private fun game(id: String, hour: Int, day: Long = 0, sport: String = "basket") =
        Broadcast(id, today.plusDays(day).atTime(hour, 0).atZone(Athens).toInstant(),
            "$id - ΧΧΧ", "TV", listOf(Tag(sport, sport)))
    private val early = game("Παναθηναϊκός", 15)
    private val late = game("ΠΑΟΚ", 17)
    private val show = game("Studio", 16, sport = "show")
    private val games = listOf(late, show, early, game("Tomorrow", 0, 1))
    private fun matches(prefs: Preferences = Preferences(), query: String = "") =
        programmeRows(games, today, today.toString(), "matches", prefs, query)

    @Test fun allMatchesDespiteOldProfile() {
        val prefs = Preferences(programmeView = "stars", scopeGender = "women",
            scopeSports = setOf("tennis"), hiddenChannels = setOf("TV"), sports = setOf("basket"))
        assertEquals(listOf(early, late), matches(prefs))
        assertFalse(prefs.wantsReminder(late))
    }
    @Test fun searchIgnoresAccents() {
        assertEquals(listOf(early), matches(query = normalized("παναθηναικος")))
    }
    @Test fun weekExcludesOldCacheAndNextWeek() {
        val data = listOf(game("Yesterday", 23, -1), game("Next", 0, 7), game("Last", 23, 6)) + games
        assertEquals(listOf(early.id, late.id, "Tomorrow", "Last"),
            programmeRows(data, today, "week", "matches", Preferences()).map { it.id })
    }
    @Test fun simultaneousGamesStaySeparateAndStable() {
        val other = game("A", 17)
        val rows = listOf(late, other)
        assertEquals(listOf(other, late), programmeRows(rows, today, today.toString(), "matches", Preferences()))
    }
    @Test fun personalAndStarredViewsStaySeparate() {
        val prefs = Preferences(manual = setOf(late.id), favorites = setOf(show.id))
        assertEquals(listOf(late), programmeRows(games, today, "week", "mine", prefs))
        assertEquals(listOf(show), programmeRows(games, today, "week", "stars", prefs))
    }
    @Test fun roundingIsSharedByCardsAndAlarms() {
        assertEquals(30L, minutesUntil(early.startsAt.minusSeconds(1798), early.startsAt))
        assertEquals(0L, minutesUntil(late.startsAt, early.startsAt))
    }
    @Test(expected = IllegalArgumentException::class) fun nullIdCannotBecomeAnAlarmKey() {
        FeedParser.parse("""[{"id":null,"scheduleDate":"2026-12-29 17:00:00","title":"Test"}]""")
    }
    @Test fun upgradeFromPreviousRelease() {
        assertTrue(isNewerVersion("v0.4.0", "0.3.15"))
    }
}

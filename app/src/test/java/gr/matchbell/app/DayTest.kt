package gr.matchbell.app

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class DayTest {
    private val now = Instant.parse("2026-12-29T13:00:00Z")
    private val a = Broadcast("1",now.plusSeconds(600),"ΠΑΟΚ - ΑΕΚ","TV",listOf(Tag("basket","Basket")))
    private val b = a.copy(id = "2",title = "Άρης - ΟΦΗ")
    private val p = Preferences(favorites = setOf("1","2"))
    @Test fun simultaneousPicks() {
        assertEquals(listOf(b),overlaps(listOf(a,b),p)[a.id])
        assertTrue(overlaps(listOf(a,b),p.copy(muted = setOf("2"))).isEmpty())
    }
    @Test fun noDoubleCountForSimulcast() {
        assertTrue(overlaps(listOf(a,b.copy(title = a.title,channel = "other")),p).isEmpty())
    }
    @Test fun boundaryIsExclusive() {
        assertTrue(overlaps(listOf(a,b.copy(startsAt = a.startsAt.plusSeconds(7200))),p).isEmpty())
    }
    @Test fun movedChannelAndTime() {
        val n = a.copy(channel = "TV2",startsAt = a.startsAt.plusSeconds(600))
        assertEquals(GuideChange(a,n),guideChanges(listOf(a),listOf(n),p,now).single())
    }
    @Test fun removalNeedsGuideForSameDay() {
        assertTrue(guideChanges(listOf(a),emptyList(),p,now).isEmpty())
        assertNull(guideChanges(listOf(a),listOf(b),p,now).single().current)
    }
    @Test fun alertBackup() {
        val q = p.copy(briefing = true,guideAlerts = false,clashAlerts = false)
        assertEquals(q,PrefsCodec.decode(PrefsCodec.encode(q)))
        assertTrue(backgroundSyncNeeded(Preferences(briefing=true),emptyList(),now))
    }
    @Test fun liveTimeAndAwayFirst() {
        val json = """{"events":[{"date":"2026-12-28T23:15Z","status":{"type":{"state":"in","shortDetail":"37'"}},
          "competitions":[{"competitors":[{"homeAway":"away","team":{"displayName":"B"},"score":"0"},
          {"homeAway":"home","team":{"displayName":"A"},"score":"1"}]}]}]}"""
        val r = Scores.games(json,LocalDate.parse("2026-12-29")).single()
        assertTrue(r.live && r.detail.contains("37'"))
        assertEquals("1 – 0",r.value)
        assertEquals("A",r.name)
    }
    @Test fun conferenceUsesExplicitRank() {
        val json = """{"children":[{"standings":{"entries":[
            {"team":{"displayName":"Last"},"stats":[{"name":"playoffSeed","value":15}]},
            {"team":{"displayName":"Top"},"stats":[{"name":"playoffSeed","value":1}]}
        ]}}]}"""
        assertEquals("1. Top",Scores.standings(json).first().name)
    }
    @Test fun badges() {
        assertNotNull(channelBadge("Novasports 1HD"))
        assertNotNull(channelBadge("ΕΡΤ2 ΣΠΟΡ"))
        assertNotNull(teamBadge("basket","ΠΑΟΚ"))
        assertNull(teamBadge("other","ΠΑΟΚ"))
    }
}

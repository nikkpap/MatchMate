package gr.matchbell.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PersonalScoresTest {
    private val date = LocalDate.of(2026,12,29)
    private val paok = Broadcast("1",date.atTime(20,30).atZone(Athens).toInstant(),
        "ΠΑΟΚ - Μπαχτσεσεχίρ","TV",listOf(Tag("basket","Μπάσκετ"),Tag("cup","EuroCup 2026/27")))
    private val pao = Broadcast("2",date.atTime(19,45).atZone(Athens).toInstant(),
        "Φενέρμπαχτσε - Παναθηναϊκός","TV",listOf(Tag("basket","Μπάσκετ"),Tag("el","EuroLeague 2026/27")))
    private val options = teamOptions(listOf(paok,pao),Preferences(),"all","all")
    @Test fun liveSearch() {
        assertTrue(teamSuggestions(options,"ΠΑ").containsAll(listOf("ΠΑΟΚ","Παναθηναϊκός")))
        assertEquals(listOf("ΠΑΟΚ"),teamSuggestions(options,"παο"))
        assertEquals(listOf("ΠΑΟΚ"),teamSuggestions(options,"PAOK"))
        assertEquals(listOf("Παναθηναϊκός"),teamSuggestions(options,"ΠΑΝΑΘΗΝΑΙ"))
        assertEquals(options.size,teamSuggestions(options,"").size)
    }
    @Test fun duplicatesAndUnknownNames() {
        assertEquals(1,teamSuggestions(listOf("ΠΑΟΚ","παοκ"),"πα").size)
        assertTrue(teamSuggestions(options,"xyz123").isEmpty())
    }
    @Test fun chronologicalAcrossCompetitions() {
        val p = Preferences(teams=listOf(TeamRule("ΠΑΟΚ"),TeamRule("Παναθηναϊκός")))
        assertEquals(listOf(pao,paok),myMatches(listOf(paok,pao),p,date,date))
        assertTrue(myMatches(listOf(paok),p,date,date.plusDays(1)).isEmpty())
        assertEquals("E",leagueFor(pao)?.code)
        assertEquals("U",leagueFor(paok)?.code)
    }
    @Test fun manualAndHidden() {
        val p = Preferences(sports=setOf("basket"),hiddenChannels=setOf("TV"),manual=setOf("1"))
        assertEquals(listOf(paok),myMatches(listOf(pao,paok),p,date,date))
    }
    @Test fun crossLanguageScore() {
        val result = ScoreRow("PAOK","50 – 43","Q3",away="Bahcesehir",live=true)
        val r = personalRow(paok,listOf(result))
        assertEquals("50 – 43",r.value)
        assertTrue(r.live && r.detail.contains("20:30") && r.detail.contains("TV"))
        assertEquals("—",personalRow(pao,listOf(result)).value)
        assertEquals("—",personalRow(paok,listOf(result,result)).value)
    }
    @Test fun noFeedKeepsChannel() {
        assertTrue(personalRow(pao,emptyList()).detail.contains("TV"))
    }
}

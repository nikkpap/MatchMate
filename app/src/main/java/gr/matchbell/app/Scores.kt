package gr.matchbell.app

import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.HttpURLConnection
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter

data class League(val title: String, val code: String, val source: String = "ESPN")
val leagues = listOf(League("EuroLeague", "E", "EuroLeague"), League("EuroCup","U","EuroCup"), League("Super League", "gre.1"),
    League("GBL", "GBL", "ΕΣΑΚΕ"), League("Premier League", "eng.1"), League("NBA", "nba"),
    League("Champions League", "uefa.champions"), League("Europa League", "uefa.europa"),
    League("La Liga", "esp.1"), League("Serie A", "ita.1"), League("Bundesliga", "ger.1"),
    League("Ligue 1", "fra.1"), League("Conference League", "uefa.europa.conf"))
data class ScoreRow(val name: String, val value: String, val detail: String,
                    val logo: String? = null, val away: String? = null, val awayLogo: String? = null,
                    val live: Boolean = false, val gameCode: Int? = null, val kickoff: String? = null)

private fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }

object Scores {
    private fun read(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 12000
        c.setRequestProperty("User-Agent","MatchMate/0.5 Android")
        try {
            check(c.responseCode == 200)
            return c.inputStream.bufferedReader().use { input ->
                val out = StringBuilder()
                val buf = CharArray(8192)
                while (true) {
                    val count = input.read(buf)
                    if (count < 0) break
                    out.append(buf,0,count)
                    check(out.length <= 5000000)
                }
                out.toString()
            }
        } finally { c.disconnect() }
    }

    suspend fun load(league: League, table: Boolean, date: LocalDate): List<ScoreRow> {
        val code = league.code
        val season = code + (date.year - if (date.monthValue < 7) 1 else 0)
        val euro = "https://api-live.euroleague.net"
        val esp = "https://site.api.espn.com/apis"
        val path = if (code == "nba") "basketball/nba" else "soccer/$code"
        val days = (if (code == "nba") listOf(date.minusDays(1),date) else listOf(date)).map { it.format(DateTimeFormatter.BASIC_ISO_DATE) }
        val rows = when {
            code == "GBL" -> gbl(read("https://www.esake.gr/el/action/Esake" + if (table) "Ranking" else "Results"),table)
            (code == "E" || code == "U") && table -> euroTable(read("$euro/v1/standings?seasonCode=$season"))
            code == "E" || code == "U" -> coroutineScope {
                euroGames(read("$euro/v2/competitions/$code/seasons/$season/games"),date).map { row ->
                    async(Dispatchers.IO) {
                        if (row.gameCode == null) row else try {
                            val header = JSONObject(read("https://live.euroleague.net/api/Header?gamecode=${row.gameCode}&seasoncode=$season"))
                            if (header.optBoolean("Live") && header.text("ScoreA") != null && header.text("ScoreB") != null)
                                row.copy(value = "${header.text("ScoreA")} – ${header.text("ScoreB")}",
                                    detail = listOfNotNull(header.text("Quarter"),header.text("RemainingPartialTime") ?: header.text("GameTime")).joinToString(" · "),live = true)
                            else row
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { row }
                    }
                }.awaitAll()
            }
            table -> standings(read("$esp/v2/sports/$path/standings"))
            else -> days.flatMap { d ->
                games(read("$esp/site/v2/sports/$path/scoreboard?dates=$d&limit=100"), date)
            }.distinct()
        }
        check(rows.isNotEmpty() || (!table && code != "GBL"))
        return rows
    }

    fun games(data: String, day: LocalDate): List<ScoreRow> =
        JSONObject(data).getJSONArray("events").objects().sortedBy { it.getString("date") }.mapNotNull { e ->
            val start = OffsetDateTime.parse(e.getString("date")).atZoneSameInstant(Athens)
            if (start.toLocalDate() != day) return@mapNotNull null
            val sides = e.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors").objects()
            val h = sides.firstOrNull { it.text("homeAway") == "home" } ?: return@mapNotNull null
            val a = sides.firstOrNull { it.text("homeAway") == "away" } ?: return@mapNotNull null
            val status = e.getJSONObject("status")
            val type = status.getJSONObject("type")
            val live = type.text("state") == "in"
            val score = if ((live || type.optBoolean("completed")) && h.text("score") != null && a.text("score") != null)
                h.text("score") + " – " + a.text("score") else "—"
            val info = if (type.text("name") == "STATUS_SCHEDULED") "" else type.text("shortDetail").orEmpty()
            fun team(o: JSONObject) = o.getJSONObject("team")
            ScoreRow(team(h).getString("displayName"), score, start.format(TimeFormat) + "  " + info,
                team(h).text("logo"),team(a).getString("displayName"),team(a).text("logo"),live,kickoff = start.format(TimeFormat))
        }

    fun standings(data: String): List<ScoreRow> {
        val root = JSONObject(data)
        val groups = root.optJSONArray("children")?.objects().orEmpty().ifEmpty { listOf(root) }
        return groups.flatMap { group ->
            group.getJSONObject("standings").getJSONArray("entries").objects().sortedBy { entry ->
                // ESPN may return the conference in reverse order. Use its explicit position.
                entry.getJSONArray("stats").objects().firstOrNull {
                    it.text("name") in setOf("rank","playoffSeed")
                }?.optInt("value", Int.MAX_VALUE) ?: Int.MAX_VALUE
            }.mapIndexed { i,row ->
                val stats = row.getJSONArray("stats").objects().associate { it.getString("name") to it.optString("displayValue") }
                val team = row.getJSONObject("team")
                val label = if (groups.size > 1) group.optString("name") + " · " else ""
                ScoreRow("${i+1}. ${team.getString("displayName")}", if ("winPercent" in stats) "${stats["wins"]}–${stats["losses"]}" else stats["points"] ?: "—",
                    label + "W ${stats["wins"] ?: "–"}  ·  L ${stats["losses"] ?: "–"}",
                    team.optJSONArray("logos")?.optJSONObject(0)?.text("href"))
            }
        }
    }

    fun euroTable(data: String): List<ScoreRow> {
        val groups = Jsoup.parse(data,"",Parser.xmlParser()).select("group")
        return groups.flatMapIndexed { index, group ->
            val label = if (groups.size > 1) "Group ${'A' + index} · " else ""
            group.select("team").map {
                ScoreRow(it.select("ranking").text()+". "+it.select("name").text(),
                    it.select("wins").text()+"–"+it.select("losses").text(),label+"W – L")
            }
        }
    }

    fun euroGames(data: String, day: LocalDate) = JSONObject(data).getJSONArray("data").objects()
        .filter { it.text("utcDate") != null }.sortedBy { it.getString("utcDate") }.mapNotNull { e ->
            val start = Instant.parse(e.getString("utcDate")).atZone(Athens)
            if (start.toLocalDate() != day) return@mapNotNull null
            val h = e.getJSONObject("local")
            val a = e.getJSONObject("road")
            val done = e.optBoolean("played")
            val live = !done && e.optString("gameStatus").lowercase() in setOf("live","inprogress","playing")
            val active = !done && Duration.between(start.toInstant(), Instant.now()).toMinutes() in 0L..210L
            val score = if (done || live) "${h.getInt("score")} – ${a.getInt("score")}" else "—"
            fun team(o: JSONObject) = o.getJSONObject("club")
            ScoreRow(team(h).getString("abbreviatedName"),score,
                start.format(TimeFormat)+"  "+(if (done) "FT" else e.optString("gameStatus")),
                team(h).optJSONObject("images")?.text("crest"),team(a).getString("abbreviatedName"),
                team(a).optJSONObject("images")?.text("crest"),live,if (active) e.optInt("gameCode") else null,start.format(TimeFormat))
        }

    fun gbl(data: String, table: Boolean): List<ScoreRow> {
        val doc = Jsoup.parse(data,"https://www.esake.gr/")
        if (table) return doc.select("table.table-esake tbody tr").mapNotNull { row ->
            val cells = row.select("td")
            if (cells.size < 4) return@mapNotNull null
            ScoreRow(cells[0].text(),cells[1].text(),"W – L   "+cells[3].text(),cells[0].selectFirst("img")?.absUrl("src"))
        }
        return doc.select(".esake-program-game-final-score").mapNotNull { row ->
            val spans = row.select("span")
            if (spans.size < 3) return@mapNotNull null
            val logos = row.select("img")
            val time = row.parents().firstOrNull { it.selectFirst(".esake-program-game-info") != null }
                ?.selectFirst(".esake-program-game-info")?.text().orEmpty()
            ScoreRow(spans.first()!!.text(),spans[1].text(),time,logos.first()?.absUrl("src"),
                spans.last()!!.text(),logos.last()?.absUrl("src"))
        }
    }
}

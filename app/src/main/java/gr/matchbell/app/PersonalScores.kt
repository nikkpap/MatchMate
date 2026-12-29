package gr.matchbell.app

import java.time.LocalDate
import kotlinx.coroutines.*

private val clubNames = listOf(
    "ΠΑΟΚ|PAOK|ΠΑΟΚ mateco", "Παναθηναϊκός|Panathinaikos|Παναθηναϊκός AKTOR",
    "Ολυμπιακός|Olympiacos|Olympiakos", "ΑΕΚ|AEK|AEK Athens|ΑΕΚ Betsson", "Άρης|Aris",
    "Μπαχτσεσεχίρ|Bahcesehir", "Φενέρμπαχτσε|Fenerbahce", "Μπασκόνια|Baskonia",
    "Ρεάλ Μαδρίτης|Real Madrid","Μπαρτσελόνα|FC Barcelona|Barcelona","Βαλένθια|Valencia",
    "Ζαλγκίρις Κάουνας|Zalgiris","Παρτίζαν|Partizan","Χάποελ Τελ Αβίβ|Hapoel TLV",
    "Μακάμπι Τελ Αβίβ|Maccabi","Ντουμπάι|Dubai","Αναντολού Εφές|Anadolu Efes",
    "Μπάγερν Μονάχου|Bayern Munich","Μιλάνο|Milan","Παρί|Paris","Μπεσίκτας|Besiktas",
    "Ερυθρός Αστέρας|Crvena Zvezda","Βίρτους Μπολόνια|Virtus Bologna","Βιλερμπάν|LDLC ASVEL",
    "Λίβερπουλ|Liverpool","Μάντσεστερ Σίτι|Manchester City","Μάντσεστερ Γιουνάιτεντ|Manchester United",
    "Άρσεναλ|Arsenal","Τότεναμ|Tottenham Hotspur","Τσέλσι|Chelsea","Γουέστ Χαμ|West Ham United",
    "Έβερτον|Everton","Νιούκαστλ|Newcastle United","Μπράιτον|Brighton & Hove Albion",
    "Μιλγουόκι Μπακς|Milwaukee Bucks","Λος Άντζελες Λέικερς|Los Angeles Lakers",
    "Μπόστον Σέλτικς|Boston Celtics","Κλίβελαντ Καβαλίερς|Cleveland Cavaliers",
    "Παναιτωλικός|Panetolikos","ΟΦΗ|OFI Crete","Ατρόμητος|Atromitos","Αστέρας Τρίπολης|Asteras Tripoli",
    "Πανιώνιος","Πανσερραϊκός","Παναχαϊκή","Πανελευσινιακός","Παναιγιάλειος","Πανθρακικός"
).map { it.split('|') }
private val names = buildMap<String,String> {
    clubNames.forEach { group -> group.forEach { put(normalized(it),group.first()) } }
}
private fun canonical(name: String) = names[normalized(name)] ?: name
private fun key(name: String) = normalized(canonical(name)).replace(" ","")

fun teamOptions(events: List<Broadcast>, p: Preferences, sport: String, gender: String): List<String> {
    val weekly = events.filter { !it.isShow && (sport == "all" || it.sport == sport) && genderMatches(gender,it) }
        .flatMap { it.teamNames }
    return (weekly + p.teams.map { it.name } + CommonTeams + clubNames.map { it.first() })
        .filter { normalized(it).isNotBlank() }.distinctBy { normalized(it) }
}

fun teamSuggestions(options: List<String>, input: String): List<String> {
    val prefix = normalized(input).replace(" ","")
    val alias = names.filterKeys { it.replace(" ","").startsWith(prefix) }.values.toSet()
    return options.distinctBy(::normalized).filter {
        normalized(it).replace(" ","").startsWith(prefix) || canonical(it) in alias
    }.sortedWith(compareBy({ if (key(it) == prefix) 0 else if (it in CommonTeams) 1 else 2 }, { normalized(it) }))
}

fun myMatches(events: List<Broadcast>, p: Preferences, today: LocalDate, day: LocalDate) =
    programmeRows(events,today,day.toString(),"mine",p).filterNot { it.isShow }

fun leagueFor(e: Broadcast): League? {
    if (e.isWomen || e.teamNames.size != 2) return null
    val tags = e.competitions.map { it.key.replace(" ","") }
    val code = when (e.sport) {
        "basket" -> when {
            tags.any { "euroleague" in it } -> "E"
            tags.any { "eurocup" in it } -> "U"
            tags.any { "gbl" in it || "basketleague" in it } -> "GBL"
            tags.any { it.startsWith("nba") } -> "nba"
            else -> null
        }
        "podosfairo" -> when {
            tags.any { it == "superleague" || it == "stoiximansuperleague" || it == "superleague1" } -> "gre.1"
            tags.any { it.startsWith("laliga") } -> "esp.1"
            else -> leagues.firstOrNull { l -> tags.any { it == normalized(l.title).replace(" ","") ||
                it == "uefa"+normalized(l.title).replace(" ","") } }?.code
        }
        else -> null
    }
    return leagues.find { it.code == code }
}

fun personalRow(e: Broadcast, rows: List<ScoreRow>): ScoreRow {
    val first = e.teamNames.firstOrNull() ?: e.title
    val second = e.teamNames.getOrNull(1)
    val time = e.local.format(TimeFormat)
    val gbl = leagueFor(e)?.code == "GBL"
    val hit = if (second == null) null else rows.singleOrNull { r ->
        val away = r.away ?: return@singleOrNull false
        if (gbl) {
            val month = listOf("Ιαν","Φεβ","Μαρ","Απρ","Μαϊ","Ιουν","Ιουλ","Αυγ","Σεπ","Οκτ","Νοε","Δεκ")[e.local.monthValue-1]
            if (!normalized(r.detail).contains(" ${e.local.dayOfMonth} "+normalized(month))) return@singleOrNull false
        }
        val homeMatch = key(first) == key(r.name)
        val awayMatch = key(second) == key(away)
        (homeMatch && awayMatch) || ((homeMatch || awayMatch) && r.kickoff == time)
    }
    val status = hit?.detail?.removePrefix(time)?.trim()?.takeUnless { it == "Confirmed" || gbl }.orEmpty()
    val info = listOf(time,e.competitions.firstOrNull()?.label ?: e.sportLabel,e.channel,status)
        .filter { it.isNotBlank() }.joinToString(" · ")
    return ScoreRow(first,hit?.value ?: "—",info,hit?.logo ?: teamBadge(e.sport,first),
        second,hit?.awayLogo ?: second?.let { teamBadge(e.sport,it) },hit?.live == true)
}

suspend fun personalScores(matches: List<Broadcast>, day: LocalDate) = coroutineScope {
    val sources = matches.mapNotNull(::leagueFor).distinct()
    val results = sources.map { l ->
        async(Dispatchers.IO) {
            l to try { Scores.load(l,false,day) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
    }.awaitAll().toMap()
    matches.map { e -> personalRow(e,leagueFor(e)?.let { results[it] }.orEmpty()) } to results.values.any { it == null }
}

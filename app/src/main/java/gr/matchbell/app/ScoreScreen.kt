package gr.matchbell.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import java.time.*

@Composable fun Badge(url: String?, modifier: Modifier) {
    if (url?.startsWith("https://") == true) {
        var failed by remember(url) { mutableStateOf(false) }
        if (!failed) AsyncImage(url, null, modifier, onError = { failed = true })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ScoreScreen(state: AppSnapshot, choose: () -> Unit, refresh: () -> Unit) {
    val t = LocalTxt.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val table = mode == 1
    val mine = mode == 2
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    val league = leagues[index]
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val dated = mine || (!table && league.code != "GBL")
    var today by remember { mutableStateOf(LocalDate.now(Athens)) }
    val date = today.plusDays(if (dated) offset.toLong() else 0L)
    val list = rememberLazyListState()
    val picks = remember(mine,state.events,state.prefs,today,date) {
        if (mine) myMatches(state.events,state.prefs,today,date) else emptyList()
    }
    var rows by remember(league,mode,date,picks) {
        mutableStateOf(picks.map { personalRow(it,emptyList()) })
    }
    var stamp by remember(league,mode,date,picks) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember(league,mode,date,picks) { mutableStateOf(false) }
    LaunchedEffect(league,mode,date,picks) { list.scrollToItem(0) }
    LaunchedEffect(league,mode,date,picks,reload,lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                busy = true
                try {
                    if (mine) {
                        val (updated,partial) = personalScores(picks,date)
                        rows = updated
                        error = partial
                    } else {
                        rows = withContext(Dispatchers.IO) { Scores.load(league,table,date) }
                        error = false
                    }
                    stamp = ZonedDateTime.now(Athens).format(t.pattern("HH:mm:ss"))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = true }
                finally { busy = false }
                delay(if (table || date != today) 300000L else 60000L)
                today = LocalDate.now(Athens)
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(t("Σκορ","Scores"),t("Βαθμολογία","Standings"),t("Για μένα","For me")).forEachIndexed { i,title ->
                    FilterChip(mode == i, {
                        if (i == 2 && !mine) offset = 0
                        mode = i
                    }, { Text(title) })
                }
            }
            IconButton({ reload++; if (mine && !state.loading) refresh() }, enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh,t("Ανανέωση","Refresh"))
            }
        }
        if (!mine) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(leagues) { i,l -> FilterChip(index == i,{ index = i },{ Text(l.title) }) }
        }
        if (dated) Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically) {
            IconButton({ offset-- },enabled = offset > (if (mine) 0 else -7)) { Icon(Icons.Rounded.ChevronLeft,t("Προηγούμενη μέρα","Previous day")) }
            TextButton({ offset = 0 }) {
                Text((if (offset == 0) t("Σήμερα · ","Today · ") else "")+date.format(t.pattern("EEE d MMM")))
            }
            IconButton({ offset++ },enabled = offset < (if (mine) 6 else 7)) { Icon(Icons.Rounded.ChevronRight,t("Επόμενη μέρα","Next day")) }
        }
        if (mine) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(t("Αγώνες","Matches")+" · "+picks.size+if (stamp.isBlank()) "" else "  ·  $stamp",
                Modifier.weight(1f),style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = choose) { Text(t("Επιλογές","Following")) }
        } else Text(league.source + (if (!table && !dated) t(" · Αγωνιστική"," · Round") else "") +
            (if (stamp.isBlank()) "" else "  ·  $stamp") +
            (if (table) (if (league.code in listOf("E","U","nba")) t(" · Νίκες–Ήττες"," · W–L") else t(" · Βαθμοί"," · Points")) else ""),
            style = MaterialTheme.typography.labelMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (error || (mine && state.error != null)) Text(t("Δεν ανανεώθηκαν όλα τα δεδομένα. Δοκίμασε ξανά.","Some data could not be refreshed. Retry."),
            color = MaterialTheme.colorScheme.error)
        if (mine && rows.isEmpty() && !state.prefs.hasSelections) {
            EmptyState(Icons.Rounded.FavoriteBorder,t("Οι δικοί σου αγώνες","Your games"),
                t("Διάλεξε ομάδες, διοργανώσεις ή αθλήματα για να δεις τα σκορ τους εδώ.",
                  "Follow teams, competitions or sports to see their scores here."),t("Επιλογές","Following"),choose)
        } else if (mine && state.loading && rows.isEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (!busy && !error && rows.isEmpty()) Text(t("Δεν υπάρχουν αγώνες για αυτή την ημέρα.","No games for this date."),Modifier.padding(vertical = 24.dp))
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = 12.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows) { r ->
                Surface(shape = MaterialTheme.shapes.large,color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text((if (r.live && (!error || mine)) "● LIVE   " else "")+r.detail, style = MaterialTheme.typography.labelMedium,
                            color = if (r.live && (!error || mine)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                listOf(r.name to r.logo,r.away to r.awayLogo).forEach { (name,url) ->
                                    if (name != null) Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(top = 5.dp)) {
                                        Badge(url,Modifier.size(23.dp))
                                        Text(name,style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                            Text(r.value,Modifier.padding(start = 8.dp),style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

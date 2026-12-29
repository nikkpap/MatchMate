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

@Composable fun ScoreScreen() {
    val t = LocalTxt.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var table by rememberSaveable { mutableStateOf(false) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    val league = leagues[index]
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val dated = !table && league.code != "GBL"
    var today by remember { mutableStateOf(LocalDate.now(Athens)) }
    val date = today.plusDays(if (dated) offset.toLong() else 0L)
    val list = rememberLazyListState()
    var rows by remember(league,table,date) { mutableStateOf<List<ScoreRow>>(emptyList()) }
    var stamp by remember(league,table,date) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember(league,table,date) { mutableStateOf(false) }
    LaunchedEffect(league,table,date) { list.scrollToItem(0) }
    LaunchedEffect(league,table,date,reload,lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                busy = true
                try {
                    rows = withContext(Dispatchers.IO) { Scores.load(league,table,date) }
                    stamp = ZonedDateTime.now(Athens).format(t.pattern("HH:mm:ss"))
                    error = false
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
            FilterChip(!table, { table = false }, { Text(t("Σκορ","Scores")) })
            Spacer(Modifier.width(8.dp))
            FilterChip(table, { table = true }, { Text(t("Βαθμολογία","Standings")) })
            Spacer(Modifier.weight(1f))
            IconButton({ reload++ }, enabled = !busy) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh,t("Ανανέωση","Refresh"))
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(leagues) { i,l -> FilterChip(index == i,{ index = i },{ Text(l.title) }) }
        }
        if (dated) Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically) {
            IconButton({ offset-- },enabled = offset > -7) { Icon(Icons.Rounded.ChevronLeft,t("Προηγούμενη μέρα","Previous day")) }
            TextButton({ offset = 0 }) {
                Text((if (offset == 0) t("Σήμερα · ","Today · ") else "")+date.format(t.pattern("EEE d MMM")))
            }
            IconButton({ offset++ },enabled = offset < 7) { Icon(Icons.Rounded.ChevronRight,t("Επόμενη μέρα","Next day")) }
        }
        Text(league.source + (if (!table && !dated) t(" · Αγωνιστική"," · Round") else "") +
            (if (stamp.isBlank()) "" else "  ·  $stamp") +
            (if (table) (if (league.code == "E" || league.code == "nba") t(" · Νίκες–Ήττες"," · W–L") else t(" · Βαθμοί"," · Points")) else ""),
            style = MaterialTheme.typography.labelMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (error) Text(t("Δεν έγινε ανανέωση. Έλεγξε την πηγή ή δοκίμασε ξανά.","Refresh failed. Check source or retry."),
            color = MaterialTheme.colorScheme.error)
        if (!busy && !error && rows.isEmpty()) Text(t("Δεν υπάρχουν αγώνες για αυτή την ημέρα.","No games for this date."),Modifier.padding(vertical = 24.dp))
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = 12.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows) { r ->
                Surface(shape = MaterialTheme.shapes.large,color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text((if (r.live && !error) "● LIVE   " else "")+r.detail, style = MaterialTheme.typography.labelMedium,
                            color = if (r.live && !error) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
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

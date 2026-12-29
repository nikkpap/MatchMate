package gr.matchbell.app

import android.annotation.SuppressLint
import android.app.*
import android.appwidget.*
import android.content.*
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.*
import java.time.*

private fun Context.openMatch(id: String? = null): PendingIntent {
    val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (id != null) i.putExtra("eventId",id).setData(android.net.Uri.parse("matchmate://widget/"+android.net.Uri.encode(id)))
    return PendingIntent.getActivity(this,42,i,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

class MatchWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = AppGraph.get(context)
        render(context,app.state.value)
        val work = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("widget-sync",ExistingWorkPolicy.KEEP,work)
    }
    companion object {
        fun installed(c: Context) = AppWidgetManager.getInstance(c)
            .getAppWidgetIds(ComponentName(c,MatchWidget::class.java)).isNotEmpty()
        fun render(c: Context,s: AppSnapshot) {
            val manager = AppWidgetManager.getInstance(c)
            val component = ComponentName(c,MatchWidget::class.java)
            if (manager.getAppWidgetIds(component).isEmpty()) return
            val t = txtFor(s.prefs.language)
            val now = Instant.now()
            val games = s.events.filter { !it.isShow && it.startsAt > now }.sortedBy { it.startsAt }.take(3)
            val v = RemoteViews(c.packageName,R.layout.match_widget)
            v.setTextViewText(R.id.widget_title,"MatchMate   ·   "+t("Επόμενοι αγώνες","Up next"))
            v.setOnClickPendingIntent(R.id.widget_title,c.openMatch())
            listOf(R.id.first_match,R.id.second_match,R.id.third_match).forEachIndexed { index,id ->
                val e = games.getOrNull(index)
                val label = if (e == null) {
                    if (index == 0) t("Άνοιξε το πρόγραμμα","Open schedule") else ""
                } else {
                    val pattern = if (e.local.toLocalDate() == LocalDate.now(Athens)) "HH:mm" else "dd/MM HH:mm"
                    e.local.format(t.pattern(pattern))+"  "+e.title+" · "+e.channel
                }
                v.setTextViewText(id,label)
                v.setOnClickPendingIntent(id,c.openMatch(e?.id))
            }
            manager.updateAppWidget(component,v)
        }
    }
}

object DayAlerts {
    private const val channel = "match-day"
    @SuppressLint("ScheduleExactAlarm")
    fun schedule(c: Context,p: Preferences,allowed: Boolean) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c,9,Intent(c,BriefingReceiver::class.java),PendingIntent.FLAG_IMMUTABLE)
        if (!p.briefing || !allowed || !p.enabled) { am.cancel(pi); return }
        val now = ZonedDateTime.now(Athens)
        val morning = now.toLocalDate().atTime(9,0).atZone(Athens)
        val at = (if (now < morning) morning else morning.plusDays(1)).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi); return }
            catch (_: SecurityException) { }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
    }

    @SuppressLint("MissingPermission")
    private fun send(c: Context,p: Preferences,id: Int,title: String,lines: List<String>) {
        if (lines.isEmpty() || !p.enabled || inQuietHours(Instant.now(),p)) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(channel,txtFor(p.language)("Ημέρα αγώνων","Match day"),
            NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(c,channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(lines.first()).setAutoCancel(true)
            .setContentIntent(c.openMatch()).setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n").take(3500)))
        nm.notify(id,n.build())
    }
    fun summary(c: Context,s: AppSnapshot) {
        val p = s.prefs
        if (!p.briefing) return
        val t = txtFor(p.language)
        val today = LocalDate.now(Athens)
        val events = programmeRows(s.events,today,today.toString(),"matches",p)
        send(c,p,701,t("Σήμερα · ${events.size} αγώνες","Today · ${events.size} matches"),
            events.map { it.local.format(TimeFormat)+"  "+it.title+" · "+it.channel })
    }
    fun compare(c: Context,before: AppSnapshot,after: AppSnapshot) {
        val p = after.prefs
        if (!after.notificationsAllowed || !p.enabled || inQuietHours(Instant.now(),p)) return
        val t = txtFor(p.language)
        fun slot(e: Broadcast) = e.local.format(t.pattern("dd/MM HH:mm"))+" "+e.channel
        if (p.guideAlerts && before.events != after.events) {
            val changes = guideChanges(before.events,after.events,before.prefs,Instant.now())
            send(c,p,702,t("Αλλαγές προγράμματος","Schedule changes"),changes.map { change ->
                val next = change.current
                val info = when {
                    next == null -> t("Αφαιρέθηκε από το πρόγραμμα","Removed from guide")
                    normalized(next.description).contains("αναβολ") -> t("Αναβολή","Postponed")
                    else -> (if (change.old.title != next.title) next.title+" " else "")+slot(next)
                }
                change.old.title+" · "+slot(change.old)+" → "+info
            })
        }
        if (p.clashAlerts) {
            fun pairs(s: AppSnapshot): Set<String> {
                val future = s.events.filter { it.startsAt > Instant.now() }
                val links = overlaps(future,s.prefs)
                return future.flatMap { a -> links[a.id].orEmpty().filter { it.id > a.id }.map { b ->
                    a.title+" "+slot(a)+" / "+b.title+" "+slot(b)
                } }.toSet()
            }
            send(c,p,703,t("Πιθανή επικάλυψη αγώνων","Possible match overlap"),(pairs(after)-pairs(before)).toList())
        }
    }
}

class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val s = AppGraph.get(context).state.value
                DayAlerts.summary(context,s)
                DayAlerts.schedule(context,s.prefs,context.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
            } finally { pending.finish() }
        }
    }
}

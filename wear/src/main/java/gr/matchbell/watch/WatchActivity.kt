package gr.matchbell.watch

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.*
import gr.matchbell.app.*
import java.time.*
import kotlinx.coroutines.*

class WatchActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private var job: Job? = null
    private var page = 0
    private var index = 0
    private var tomorrow = false
    private lateinit var container: LinearLayout
    private lateinit var scroll: ScrollView
    private val mint = Color.rgb(85,228,196)
    private val el get() = resources.configuration.locales[0].language == "el"
    private fun t(greek:String,english:String) = if (el) greek else english
    private fun dp(value:Int) = (resources.displayMetrics.density*value).toInt()
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusableInTouchMode = true
            setOnGenericMotionListener { _,e ->
                if (e.action == MotionEvent.ACTION_SCROLL) {
                    scrollBy(0,(-e.getAxisValue(MotionEvent.AXIS_SCROLL)*dp(32)).toInt())
                    true
                } else false
            }
        }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18),dp(34),dp(18),dp(44))
        }
        scroll.addView(container)
        setContentView(scroll)
        scroll.requestFocus()
    }
    private fun line(label:String,button:Boolean=false,action:(()->Unit)?=null) {
        val v = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = if (button) 15f else 14f
            setTextColor(if (button) Color.BLACK else Color.WHITE)
            minHeight = dp(48)
            setPadding(dp(6),dp(8),dp(6),dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (button) mint else Color.rgb(20,33,45))
            }
            if (action != null) setOnClickListener { action() }
        }
        container.addView(v,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(6) })
    }
    override fun onStart() { super.onStart(); show() }
    override fun onStop() { job?.cancel(); super.onStop() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    private fun show() {
        job?.cancel()
        container.removeAllViews()
        scroll.scrollTo(0,0)
        val modes = listOf(t("Πρόγραμμα","Schedule"),t("Σκορ","Scores"),t("Βαθμολογία","Standings"))
        line(modes[page]+"  ›",true) { page=(page+1)%3; show() }
        if (page == 0) line(if (tomorrow) t("Αύριο","Tomorrow") else t("Σήμερα","Today")) {
            tomorrow = !tomorrow; show()
        } else line(leagues[index].title+"  ›") { index = (index+1)%leagues.size; show() }
        val header = container.childCount
        line("…")
        job = scope.launch {
            while (isActive) {
                val day = LocalDate.now(Athens).plusDays(if (page == 0 && tomorrow) 1L else 0L)
                val lines = try {
                    withContext(Dispatchers.IO) {
                        if (page == 0) {
                            val list = FeedClient().load(day)
                            programmeRows(list,day,day.toString(),"matches",Preferences()).map {
                                it.local.format(TimeFormat)+" · "+it.channel+"\n"+it.title
                            }
                        } else Scores.load(leagues[index],page==2,day).map {
                            (if (it.live) "LIVE " else "")+it.detail+"\n"+it.name+
                                (it.away?.let { name -> " – "+name } ?: "")+"\n"+it.value
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { listOf(t("Δεν έγινε ανανέωση","Refresh failed")) }
                container.removeViews(header,container.childCount-header)
                if (lines.isEmpty()) line(t("Δεν υπάρχουν αγώνες","No games"))
                lines.forEach { line(it) }
                line(t("Ανανέωση","Refresh"),true) { show() }
                delay(if (page==1) 60000L else 600000L)
            }
        }
    }
}

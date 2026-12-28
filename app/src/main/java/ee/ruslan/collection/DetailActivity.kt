package ee.ruslan.collection

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class DetailActivity : Activity() {
    private lateinit var key: String
    private var card: Card? = null
    /** Chosen quality or part; -1 until it is known. */
    private var version = -1
    private var season = 0
    private lateinit var backdrop: Backdrop
    private lateinit var title: TitleView
    private lateinit var facts: TextView
    private lateinit var overview: TextView
    private lateinit var file: TextView
    private lateinit var play: TextView
    private lateinit var buttons: LinearLayout
    /** Question above the buttons when the film has several files. */
    private lateinit var ask: TextView
    private lateinit var seasons: LinearLayout
    private lateinit var episodes: RecyclerView
    private val refresh = { update() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        key = intent.getStringExtra("card") ?: ""
        val c = Library.card(key) ?: return finish()
        val show = c.kind == SERIES
        val root = FrameLayout(this).apply { setBackgroundColor(BG); clipChildren = false }
        backdrop = Backdrop(this, if (show) 0.8f else 1f, strong = true)
        root.addView(backdrop, frame(FILL, WRAP, Gravity.TOP or Gravity.END))
        title = TitleView(this, if (show) 74 else 110, if (show) 36f else 42f)
        facts = label("", 16f, 0xFFDAD6EA.toInt(), lines = 1)
        overview = label("", 16f, 0xFFC9C4DD.toInt(), lines = if (show) 3 else 6).apply { setLineSpacing(0f, 1.25f) }
        file = label("", 13f, MUTED, lines = 1)
        buttons = row(this); seasons = row(this)
        play = button("", R.drawable.ic_play, true) { play() }
        val box = column(this)
        box.addView(title, linear(dp(560), dp(if (show) 74 else 110)))
        box.addView(facts, linear(WRAP, WRAP, t = dp(16)))
        box.addView(overview, linear(dp(540), WRAP, t = dp(12)))
        ask = label("", 18f, bold = true, lines = 1)
        if (!show) box.addView(ask, linear(WRAP, WRAP, t = dp(24)))
        box.addView(buttons, linear(WRAP, WRAP, t = dp(if (show) 16 else 12)))
        if (!show) box.addView(file, linear(dp(700), WRAP, t = dp(18)))
        root.addView(box, frame(FILL, WRAP, (if (show) Gravity.TOP else Gravity.CENTER_VERTICAL) or Gravity.START, l = dp(56), t = dp(if (show) 26 else 0)))
        if (show) {
            root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; clipChildren = false; setPadding(dp(56), 0, dp(56), 0); addView(seasons) },
                frame(FILL, WRAP, Gravity.BOTTOM, b = dp(196)))
            episodes = RecyclerView(this).apply {
                layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
                clipToPadding = false; clipChildren = false
                setPadding(dp(48), dp(10), dp(48), 0)
                itemAnimator = null; isFocusable = false
                adapter = Episodes()
            }
            root.addView(episodes, frame(FILL, dp(188), Gravity.BOTTOM))
            season = Library.nextEpisode(c).season
        }
        setContentView(root)
        Library.listeners += refresh
        update()
        mainButton().requestFocus()
        if (show) scrollToNext()
    }

    override fun onDestroy() { Library.listeners -= refresh; super.onDestroy() }
    override fun onRestart() {
        super.onRestart()
        val c = card
        if (c != null && c.kind == SERIES) Library.nextEpisode(c).season.let { if (it != season) { season = it; update(); scrollToNext() } }
        if (c?.parts == true) version = -1
        val had = buttons.findFocus()?.tag is Int
        update()
        // The next part may have started meanwhile.
        if (had) mainButton().requestFocus()
    }

    private fun choices(c: Card) = if (c.parts) c.episodes else c.versions

    private fun choiceName(c: Card, l: List<VideoFile>, i: Int): String {
        if (c.parts) return "${l[i].episode} серия"
        val names = l.map { f -> listOf(Names.source(File(f.path).name), f.quality).filter { it.isNotEmpty() }.joinToString(" · ") }
        return if (names[i].isEmpty() || names.count { it == names[i] } > 1) listOf(names[i], gigabytes(l[i].size)).filter { it.isNotEmpty() }.joinToString(" · ") else names[i]
    }

    /** "Смотреть", or the chosen file when there are several. */
    private fun mainButton(): View = (0 until buttons.childCount).map { buttons.getChildAt(it) }.firstOrNull { it.tag == version } ?: play

    private fun scrollToNext() {
        val c = card ?: return
        val i = list().indexOfFirst { it == Library.nextEpisode(c) }
        if (i > 0) (episodes.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(i, 0)
    }

    private fun update() {
        val c = Library.card(key) ?: return finish()
        card = c
        val files = choices(c)
        if (version < 0) version = if (c.parts) files.indexOf(Library.nextEpisode(c)) else Library.lastVersion(c)
        backdrop.show(c.info?.backdrop ?: "")
        title.show(c)
        facts.text = facts(c)
        overview.text = c.info?.overview?.ifEmpty { null } ?: if (c.searching) "Подбираю описание…"
            else "Не удалось уверенно узнать, что это. Нажмите «Исправить» и выберите правильное название."
        version = version.coerceIn(0, files.size - 1)
        val target = if (c.kind == SERIES) Library.nextEpisode(c) else files[version]
        val stop = Library.stop(c, target)
        val word = if (stop?.started == true) "Продолжить" else "Смотреть"
        play.text = if (c.kind == SERIES && c.files.size > 1) "$word: ${target.season} сезон, ${target.episode} серия"
            else if (stop?.started == true) "$word с ${clock(stop.position)}" else word
        file.text = "Файл: ${File(files[version].path).name}   ·   ${gigabytes(files[version].size)}"

        val many = c.kind == MOVIE && files.size > 1
        ask.visibility = if (many) View.VISIBLE else View.GONE
        if (many) ask.text = if (c.parts) (if (stop?.started == true) "Вы остановились: ${target.episode} серия, ${clock(stop.position)}" else "Какую серию смотреть?")
            else if (stop?.started == true) "Вы остановились на ${clock(stop.position)}. Какую версию продолжить?" else "Какую версию смотреть?"

        // The same buttons stay in place, so the focus is not lost.
        val want = files.map { it.path }
        if (buttons.tag != want) {
            buttons.tag = want
            val had = buttons.findFocus() != null
            buttons.removeAllViews()
            if (!many) buttons.addView(play, linear(WRAP, WRAP))
            else files.forEachIndexed { i, f ->
                buttons.addView(button(choiceName(c, files, i), R.drawable.ic_play) { version = i; play(f) }.apply {
                    tag = i
                    setOnFocusChangeListener { v, on -> scale(v, if (on) 1.05f else 1f); if (on && version != i) { version = i; update() } }
                }, linear(WRAP, WRAP, l = if (i == 0) 0 else dp(12)))
            }
            buttons.addView(button("Исправить", R.drawable.ic_edit) {
                startActivity(Intent(this, FixActivity::class.java).putExtra("card", key))
            }, linear(WRAP, WRAP, l = dp(12)))
            if (had) mainButton().requestFocus()
        }
        val needAgain = stop?.started == true
        if (needAgain && again.parent == null) buttons.addView(again, if (many) files.size else 1, linear(WRAP, WRAP, l = dp(12)))
        if (!needAgain && again.parent != null) { if (again.hasFocus()) mainButton().requestFocus(); buttons.removeView(again) }
        for (i in 0 until buttons.childCount) (buttons.getChildAt(i) as TextView).let { v ->
            (v.tag as? Int)?.let { v.paint(if (it == version) ACCENT else PANEL) }
        }

        if (c.kind == SERIES) {
            if (season !in c.seasons) season = c.seasons[0]
            if (seasons.tag != c.seasons) {
                seasons.tag = c.seasons
                seasons.removeAllViews()
                c.seasons.forEachIndexed { i, s ->
                    seasons.addView(button(if (s == 0) "Дополнительно" else "$s сезон") { season = s; update(); episodes.scrollToPosition(0) }.apply { tag = s; minHeight = dp(34) },
                        linear(WRAP, WRAP, l = if (i == 0) 0 else dp(10)))
                }
            }
            for (i in 0 until seasons.childCount) (seasons.getChildAt(i) as TextView).let { it.paint(if (it.tag == season) ACCENT else PANEL) }
            episodes.adapter!!.notifyDataSetChanged()
        }
    }

    private val again by lazy { button("Сначала") { play(fromStart = true) } }

    private fun list() = card?.episodes?.filter { it.season == season } ?: emptyList()

    private fun play(f: VideoFile? = null, fromStart: Boolean = false) {
        val c = card ?: return
        val file = f ?: if (c.kind == SERIES) Library.nextEpisode(c) else choices(c)[version.coerceAtLeast(0)]
        if (!File(file.path).exists()) {
            message("Файл сейчас недоступен", "Подключите к приставке диск с фильмами и попробуйте ещё раз. Место остановки не пропадёт.")
            return
        }
        if (c.kind == MOVIE && !c.parts) Library.rememberVersion(c, file.path)
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("card", key).putExtra("path", file.path).putExtra("start", fromStart))
    }

    /** An episode left halfway asks where to start, like a film does. */
    private fun open(f: VideoFile) {
        val stop = card?.let { Library.stop(it, f) }
        if (stop?.started != true) return play(f)
        choose("${f.season} сезон, ${f.episode} серия", listOf("Продолжить с ${clock(stop.position)}", "Смотреть с начала"), -1) { play(f, fromStart = it == 1) }
    }

    private inner class Episodes : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        init { setHasStableIds(true) }
        override fun getItemCount() = list().size
        override fun getItemId(i: Int) = list()[i].let { it.season * 10000L + it.episode }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val v = EpisodeView()
            val h = object : RecyclerView.ViewHolder(v) {}
            v.setOnClickListener { list().getOrNull(h.bindingAdapterPosition)?.let { open(it) } }
            return h
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) = (h.itemView as EpisodeView).show(list()[i])
    }

    private inner class EpisodeView : LinearLayout(this) {
        val art = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val number = label("", 26f, MUTED, bold = true)
        val bar = View(context).apply { setBackgroundColor(ACCENT); pivotX = 0f }
        val box = FrameLayout(context).apply {
            clipRound(12); background = round(PANEL, 12)
            addView(number, frame(WRAP, WRAP, Gravity.CENTER)); addView(art, frame(FILL, FILL))
            addView(bar, frame(FILL, dp(4), Gravity.BOTTOM))
        }
        val name = label("", 14f, lines = 1); val time = label("", 12f, MUTED, lines = 1)

        init {
            orientation = VERTICAL
            isFocusable = true; isClickable = true
            layoutParams = RecyclerView.LayoutParams(dp(196), WRAP).apply { setMargins(dp(8), dp(4), dp(8), 0) }
            addView(box, linear(FILL, dp(110)))
            addView(name, linear(FILL, WRAP, t = dp(9))); addView(time, linear(FILL, WRAP, t = dp(4)))
            setOnFocusChangeListener { _, f -> scale(this, if (f) 1.06f else 1f); box.foreground = if (f) round(0, 12, 3, WHITE) else null }
        }

        fun show(f: VideoFile) {
            val c = card ?: return
            val i = c.episodeInfo(f)
            number.text = f.episode.toString()
            name.text = "${f.episode}. " + (i?.name?.ifEmpty { null } ?: "Серия ${f.episode}")
            val s = Library.stop(c, f)
            time.text = if (s?.finished == true) "Просмотрено" else i?.runtime ?: ""
            bar.visibility = if (s?.started == true) VISIBLE else GONE
            bar.scaleX = s?.part ?: 0f
            Images.into(art, i?.image ?: "", 300)
        }
    }

    private fun gigabytes(b: Long) = if (b < 1_000_000_000) "${b / 1_000_000} МБ" else "%.1f ГБ".format(java.util.Locale.GERMANY, b / 1e9)
}

fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

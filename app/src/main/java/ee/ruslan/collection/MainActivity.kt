package ee.ruslan.collection

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class MainActivity : Activity() {
    private val names = listOf("Главная", "Фильмы", "Сериалы", "Настройки")
    private val icons = listOf(R.drawable.ic_home, R.drawable.ic_film, R.drawable.ic_tv, R.drawable.ic_set)
    private val tabs = ArrayList<LinearLayout>()
    private lateinit var backdrop: Backdrop
    private lateinit var body: FrameLayout
    private lateinit var notice: TextView
    // Not "handler": inside a view that word means the view's own one, which is null before it is shown.
    private val ui = Handler(Looper.getMainLooper())
    private var section = -1
    private var grid: Grid? = null
    private var settings: SettingsPage? = null
    /** Poster last under focus in each section. */
    private val places = arrayOfNulls<String>(3)
    private val refresh = { update() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = FrameLayout(this).apply { setBackgroundColor(BG); clipChildren = false }
        backdrop = Backdrop(this, 0.76f)
        root.addView(backdrop, frame(FILL, WRAP, Gravity.TOP or Gravity.END))
        body = FrameLayout(this)
        root.addView(body, frame(FILL, FILL, l = dp(RAIL)))
        val rail = column(this).apply { setPadding(0, dp(22), 0, dp(18)); setBackgroundColor(0xB3141126.toInt()) }
        names.forEachIndexed { i, n ->
            if (i == 3) rail.addView(View(this), linear(1, 0, 1f))
            rail.addView(tab(i, n), linear(dp(76), dp(62), l = dp(6), t = dp(4), r = dp(6), b = dp(4)))
        }
        root.addView(rail, frame(dp(RAIL), FILL))
        notice = label("", 15f, bold = true).apply { background = round(0xF2272342.toInt(), 14, 1, ACCENT); setPadding(dp(18), dp(11), dp(18), dp(11)) }
        root.addView(notice, frame(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, b = dp(20)))
        setContentView(root)
        Library.listeners += refresh
        open(0)
        play(intent)
        if (b == null) Update.clean(this)
        if (b == null) Update.check { v, _ -> if (v != null && !Update.postponed(v)) { found = v; offer() } }
        if (!Library.allowed()) requestPermissions(arrayOf(Library.permission), 1)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); play(i) }

    /** For checks from the computer: starts the film whose file name has the given words. */
    private fun play(i: Intent) {
        val words = i.getStringExtra("play") ?: return
        i.removeExtra("play")
        for (c in Library.cards) c.files.firstOrNull { words in it.path }?.let {
            startActivity(Intent(this, PlayerActivity::class.java).putExtra("card", c.key).putExtra("path", it.path).putExtra("start", true))
            return
        }
    }

    /** A new version not offered yet. It waits until this screen is in front, so a film is never interrupted. */
    private var found: Update.Version? = null
    private var front = false

    override fun onPause() { front = false; super.onPause() }

    private fun offer() {
        val v = found ?: return
        if (!front || isFinishing) return
        found = null
        ask(v)
    }

    private fun ask(v: Update.Version) {
        var answered = false
        choose("Вышла версия ${v.name}", listOf("Скачать", "Отложить"), note = v.news) { answered = true; if (it == 0) load(v) else Update.postpone(v) }
            .setOnDismissListener { if (!answered) Update.postpone(v) }
    }

    private fun load(v: Update.Version) {
        var state: Update.Loading? = null
        var asked = false
        val d = choose("Скачиваю версию ${v.name}", listOf("Отменить"), note = "0%") { state?.stopped = true }
        d.setOnDismissListener { if (!asked) state?.stopped = true }
        state = Update.download(this, v, { d.findViewById<TextView>(NOTE)?.text = "$it%" }) { f, why ->
            asked = true
            if (isFinishing) return@download
            d.dismiss()
            if (f == null) message("Обновление не установлено", why)
            else Update.install(this, f) { if (!isFinishing) message("Обновление не установлено", it) }
        }
    }

    /** From the settings: answers in any case. */
    fun checkUpdate(done: () -> Unit) = Update.check { v, ok ->
        done()
        if (!front || isFinishing) return@check
        if (v != null) ask(v) else if (ok) message("Обновлений нет", "У вас последняя версия, ${BuildConfig.VERSION_NAME}.")
        else message("Не удалось проверить", "Страница с обновлениями не отвечает. Проверьте интернет.")
    }

    override fun onDestroy() { Library.listeners -= refresh; super.onDestroy() }

    override fun onResume() {
        super.onResume()
        front = true
        offer()
        // New files may have come while the app was in the background.
        if (Library.allowed()) Library.scan()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<String>, r: IntArray) { Library.scan() }

    private fun tab(i: Int, name: String) = column(this).apply {
        gravity = Gravity.CENTER
        isFocusable = true; isClickable = true
        contentDescription = name
        addView(ImageView(context).apply { setImageResource(icons[i]) }, linear(dp(24), dp(24)))
        addView(label(name, 12f, bold = true), linear(WRAP, WRAP, t = dp(5)))
        setOnClickListener { open(i); enter() }
        setOnFocusChangeListener { _, f ->
            paintTabs()
            ui.removeCallbacksAndMessages(TAB)
            if (f && i != section) ui.postAtTime({ open(i) }, TAB, android.os.SystemClock.uptimeMillis() + 180)
        }
        tabs += this
    }

    private fun paintTabs() = tabs.forEachIndexed { i, t ->
        val f = t.hasFocus()
        val c = if (f) DARK else if (i == section) WHITE else MUTED
        t.background = if (f) t.round(WHITE, 14) else if (i == section) t.round(ACCENT, 14) else null
        (t.getChildAt(0) as ImageView).setColorFilter(c)
        (t.getChildAt(1) as TextView).setTextColor(c)
    }

    private fun open(i: Int) {
        if (section == i) return
        val focusInside = body.hasFocus()
        section = i
        body.removeAllViews()
        grid = null; settings = null
        if (i == 3) {
            backdrop.show("")
            settings = SettingsPage(this).also { body.addView(it, frame(FILL, FILL)) }
        } else grid = Grid(i).also { body.addView(it, frame(FILL, FILL)) }
        body.alpha = 0f
        body.animate().alpha(1f).setDuration(160).start()
        update()
        paintTabs()
        if (focusInside || currentFocus == null) enter()
    }

    private fun enter() { if (section == 3) settings?.enter() else if (grid?.enter() != true) tabs[section].requestFocus() }

    fun update() {
        grid?.update()
        settings?.update()
        val s = when {
            !Library.allowed() || Library.cards.isEmpty() -> ""
            Library.diskMissing -> "Диск не подключён. Подключите его к приставке, чтобы смотреть."
            Library.searching > 0 -> "Подбираю постеры и описания. Осталось: ${Library.searching}"
            else -> ""
        }
        notice.text = s
        notice.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Up and down inside the menu. Left to itself the focus may jump from the menu to a line beside it. */
    private fun along(step: Int) { tabs.getOrNull(tabs.indexOfFirst { it.hasFocus() } + step)?.requestFocus() }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) {
            val inRail = tabs.any { it.hasFocus() }
            when (e.keyCode) {
                KeyEvent.KEYCODE_BACK -> if (!inRail) { tabs[section].requestFocus(); return true }
                    else if (section != 0) { tabs[0].requestFocus(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (inRail) {
                    tabs.indexOfFirst { it.hasFocus() }.let { if (it != section) open(it) }
                    enter(); return true
                } else if (grid?.slide(1) == true || grid?.stopsAt(e.keyCode) == true) return true
                KeyEvent.KEYCODE_DPAD_UP -> if (inRail) { along(-1); return true } else if (grid?.stopsAt(e.keyCode) == true) return true
                KeyEvent.KEYCODE_DPAD_DOWN -> if (inRail) { along(1); return true } else if (grid?.stopsAt(e.keyCode) == true) return true
                KeyEvent.KEYCODE_DPAD_LEFT -> if (inRail) return true else if (section == 3 || grid?.atLeft() == true) { tabs[section].requestFocus(); return true }
                    else if (grid?.slide(-1) == true) return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    /** Posters and, above them, the picture and description of the one in focus. */
    private inner class Grid(val which: Int) : FrameLayout(this@MainActivity) {
        private val home = which == 0
        /** All posters in one line, scrolled sideways. */
        private val single = Library.prefs.getBoolean("oneRow", true)
        /** Only the grid of films or series has no description above it. */
        private val rich = home || single
        private val titleHeight = if (single) 110 else 84
        private val title = TitleView(context, titleHeight, if (single) 42f else 36f)
        private val facts = label("", 15f, 0xFFDAD6EA.toInt(), lines = 1)
        private val text = label("", 15f, 0xFFC9C4DD.toInt(), lines = 3).apply { setLineSpacing(0f, 1.22f) }
        private val list = RecyclerView(context)
        private val empty = column(context)
        private val emptyTitle = label("", 24f, bold = true)
        private val emptyText = label("", 16f, MUTED).apply { setLineSpacing(0f, 1.25f) }
        private val emptyButton = button("", main = true) { emptyAction() }
        private var emptyAction: () -> Unit = {}
        private val head = label("", 28f, bold = true)
        private val count = label("", 15f, MUTED)
        private var cards: List<Card> = emptyList()
        private var span = 0
        /** What is on the screen now; without a change nothing is redrawn and the focus stays. */
        private var drawn: List<Any?>? = null
        private var shown: Card? = null

        init {
            // With one row the picture also fills the space beside and behind the posters.
            backdrop.part = if (single) 0.91f else 0.76f
            for (t in listOf(facts, text)) t.setShadowLayer(dp(4).toFloat(), 0f, 0f, 0xFF000000.toInt())
            if (rich) {
                val hero = column(context)
                hero.addView(title, linear(dp(520), dp(titleHeight)))
                hero.addView(facts, linear(WRAP, WRAP, t = dp(14)))
                hero.addView(text, linear(dp(if (single) 540 else 500), WRAP, t = dp(10)))
                addView(hero, frame(WRAP, WRAP, l = dp(30), t = dp(26)))
            } else {
                val line = row(context).apply { isBaselineAligned = true; gravity = Gravity.NO_GRAVITY }
                head.text = names[which]
                line.addView(head); line.addView(count, linear(WRAP, WRAP, l = dp(14)))
                addView(line, frame(WRAP, WRAP, l = dp(30), t = dp(26)))
            }
            list.apply {
                clipToPadding = false
                if (single) setPadding(dp(20), dp(14), dp(20), dp(26)) else setPadding(dp(20), dp(18), dp(20), dp(340))
                itemAnimator = null
                isFocusable = false
                setHasFixedSize(true)
                setItemViewCacheSize(12)
            }
            if (single) { clipChildren = false; addView(list, frame(FILL, WRAP, Gravity.BOTTOM)) }
            else addView(list, frame(FILL, FILL, t = dp(if (rich) 236 else 60)))
            empty.setPadding(dp(12), dp(12), dp(12), dp(12))
            empty.addView(emptyTitle); empty.addView(emptyText, linear(dp(560), WRAP, t = dp(12)))
            empty.addView(emptyButton, linear(WRAP, WRAP, t = dp(22)))
            addView(empty, frame(WRAP, WRAP, Gravity.CENTER_VERTICAL or Gravity.START, l = dp(48)))
        }

        fun update() {
            val want = Library.prefs.getInt("columns", 6)
            if (want != span) {
                span = want
                if (single) {
                    list.layoutParams.height = posterWidth() * 3 / 2 + list.paddingTop + list.paddingBottom
                    // The description takes all the lines that fit above the posters.
                    val free = resources.displayMetrics.heightPixels - list.layoutParams.height - dp(26 + titleHeight + 14 + 20 + 10 + 6)
                    text.maxLines = (free / text.lineHeight).coerceIn(2, 8)
                    list.layoutManager = object : LinearLayoutManager(context, HORIZONTAL, false) {
                        override fun calculateExtraLayoutSpace(s: RecyclerView.State, e: IntArray) { e[0] = dp(300); e[1] = dp(300) }
                    }
                } else list.layoutManager = object : GridLayoutManager(context, span) {
                    // A row beyond the screen is ready, so a held arrow never loses the focus.
                    override fun calculateExtraLayoutSpace(s: RecyclerView.State, e: IntArray) { e[0] = dp(260); e[1] = dp(300) }
                }
                list.adapter = Posters()
            }
            val new = Library.cards.filter { home || it.kind == if (which == 1) MOVIE else SERIES }
            val state = listOf(span, Library.allowed(), Library.scanned) + new.map { c ->
                listOf(c.key, c.info?.id, c.info?.loaded, c.searching, c.best, if (c.kind == MOVIE) Library.stop(c, if (c.parts) Library.nextEpisode(c) else c.versions[0])?.position else null)
            }
            if (state == drawn) return
            drawn = state
            val had = list.hasFocus()
            cards = new
            list.adapter!!.notifyDataSetChanged()
            if (!home) count.text = if (new.isEmpty()) "" else if (which == 1) plural(new.size, "фильм", "фильма", "фильмов") else plural(new.size, "сериал", "сериала", "сериалов")
            list.visibility = if (new.isEmpty()) GONE else VISIBLE
            empty.visibility = if (new.isEmpty()) VISIBLE else GONE
            if (new.isEmpty()) {
                explain(); hero(null)
                if (had || (!isFocusedElsewhere())) if (emptyButton.visibility == VISIBLE) emptyButton.requestFocus() else tabs[section].requestFocus()
            } else {
                val i = place()
                if (rich) hero(cards[i]) else backdrop.show("")
                // The list itself keeps the focus on the same poster, if it is still there.
                if (had) list.postDelayed({ if (list.hasFocus()) align() else if (!isFocusedElsewhere()) focus(place()) }, 60)
                else if (!isFocusedElsewhere()) focus(i)
                // While the menu has the focus, the posters still stand at the film described above.
                else jumpTo(i)
            }
        }

        private fun posterWidth() = (resources.displayMetrics.widthPixels - dp(RAIL) - list.paddingLeft - list.paddingRight) / span - dp(20)

        private fun isFocusedElsewhere() = tabs.any { it.hasFocus() } || (list.hasFocus()) || emptyButton.hasFocus() && emptyButton.isShown

        private fun place() = cards.indexOfFirst { c -> c.files.any { it.key == places[which] } }.coerceAtLeast(0)

        private fun explain() {
            emptyButton.visibility = GONE
            when {
                !Library.allowed() -> {
                    emptyTitle.text = "Нужен доступ к видео"
                    emptyText.text = "Приложение только читает файлы и ничего не меняет на диске. Нажмите «Разрешить», а потом выберите «Разрешить все»."
                    emptyButton.visibility = VISIBLE; emptyButton.text = "Разрешить"
                    emptyAction = {
                        if (shouldShowRequestPermissionRationale(Library.permission) || !asked) { asked = true; requestPermissions(arrayOf(Library.permission), 1) }
                        else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                }
                !Library.scanned -> { emptyTitle.text = "Смотрю, что есть на диске…"; emptyText.text = "" }
                which == 2 && Library.cards.isNotEmpty() -> {
                    emptyTitle.text = "Сериалов пока нет"
                    emptyText.text = "Создайте на диске папку «TV Shows» и положите в неё сериалы, каждый в своей папке. Они появятся здесь сами."
                }
                else -> {
                    emptyTitle.text = "Фильмы не найдены"
                    emptyText.text = "Подключите к приставке диск с папками «Movies» и «TV Shows». Если папки называются иначе, добавьте их в настройках."
                    emptyButton.visibility = VISIBLE; emptyButton.text = "Открыть настройки"
                    emptyAction = { open(3); settings?.enter() }
                }
            }
        }

        private fun hero(c: Card?) {
            if (c === shown) return
            shown = c
            backdrop.show(c?.info?.backdrop ?: "")
            title.visibility = if (c == null) INVISIBLE else VISIBLE
            if (c != null) title.show(c)
            facts.text = c?.let { facts(it) } ?: ""
            text.text = c?.info?.overview ?: if (c != null && !c.searching) "Описание не найдено. Откройте фильм и нажмите «Исправить»." else ""
        }

        fun atLeft(): Boolean {
            val v = list.focusedChild ?: return true
            return list.getChildAdapterPosition(v).let { if (single) it == 0 else it % span == 0 }
        }

        /** In the single row the neighbour is chosen here: a search by place on the screen may jump back while the row still moves. */
        fun slide(step: Int): Boolean {
            if (!single) return false
            val i = list.getChildAdapterPosition(list.focusedChild ?: return false)
            if (i >= 0) list.findViewHolderForAdapterPosition(i + step)?.itemView?.requestFocus()
            return true
        }

        /** At the edge of the grid the arrow does nothing, so the focus never jumps into the menu. */
        fun stopsAt(key: Int): Boolean {
            val i = list.getChildAdapterPosition(list.focusedChild ?: return false)
            if (i < 0) return true
            if (single) return true
            return when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> i < span
                KeyEvent.KEYCODE_DPAD_RIGHT -> i % span == span - 1 || i == cards.size - 1
                else -> if (i + span < cards.size) false else {
                    if (i / span < (cards.size - 1) / span) focus(cards.size - 1)
                    true
                }
            }
        }

        fun enter(): Boolean {
            if (cards.isEmpty()) return emptyButton.isShown && emptyButton.requestFocus()
            focus(place()); return true
        }

        private fun focus(i: Int) {
            val holder = list.findViewHolderForAdapterPosition(i)
            if (holder != null && !list.isLayoutRequested) { holder.itemView.requestFocus(); return }
            jumpTo(i)
            // The focus must have an owner until the posters are laid out.
            if (currentFocus == null) tabs[section].requestFocus()
            waitFor(i, 20)
        }

        private fun jumpTo(i: Int) = (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(i, if (single && i > 0) posterWidth() + dp(20) else 0)

        private fun waitFor(i: Int, tries: Int) {
            list.postDelayed({
                val v = list.findViewHolderForAdapterPosition(i)?.itemView
                if (v != null) v.requestFocus() else if (tries > 0 && grid === this) waitFor(i, tries - 1)
            }, 16)
        }

        private fun focused(v: PosterView, on: Boolean) {
            v.focusLook(on)
            val i = list.getChildAdapterPosition(v)
            if (!on || i < 0) return
            places[which] = cards[i].key
            if (rich) {
                ui.removeCallbacksAndMessages(HERO)
                ui.postAtTime({ if (grid === this) hero(cards.getOrNull(place())) }, HERO, android.os.SystemClock.uptimeMillis() + 130)
            }
            // The row in focus always stands at the top.
            list.post { align() }
        }

        private fun align() {
            if (single) {
                // The poster in focus stands second, so its neighbours on both sides are seen.
                val v = list.focusedChild ?: return if (place() == 0) list.smoothScrollToPosition(0) else Unit
                val x = v.left - dp(10) - list.paddingLeft - v.width - dp(20)
                if (x != 0) list.smoothScrollBy(x, 0, null, 200)
                return
            }
            val d = (list.focusedChild ?: return).top - list.paddingTop
            if (d != 0) list.smoothScrollBy(0, d, null, 200)
        }

        private inner class Posters : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            init { setHasStableIds(true) }
            override fun getItemCount() = cards.size
            override fun getItemId(i: Int) = cards[i].key.let { k -> k.fold(7L) { a, c -> a * 1099511628211L + c.code } }
            override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
                val v = PosterView(this@MainActivity, !rich)
                v.layoutParams = RecyclerView.LayoutParams(if (single) posterWidth() else FILL, WRAP).apply { setMargins(dp(10), 0, dp(10), if (single) 0 else dp(22)) }
                val h = object : RecyclerView.ViewHolder(v) {}
                v.setOnFocusChangeListener { _, f -> focused(v, f) }
                v.setOnClickListener {
                    cards.getOrNull(h.bindingAdapterPosition)?.let {
                        startActivity(Intent(this@MainActivity, DetailActivity::class.java).putExtra("card", it.key))
                    }
                }
                return h
            }
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) = (h.itemView as PosterView).show(cards[i])
        }
    }

    private var asked = false

    companion object {
        private const val RAIL = 88
        private val TAB = Any()
        private val HERO = Any()
    }
}

class SettingsPage(private val a: MainActivity) : ScrollView(a) {
    private val box = column(a).apply { setPadding(dp(30), dp(26), dp(40), dp(40)) }
    private val lines = LinkedHashMap<String, Triple<LinearLayout, TextView, () -> String>>()
    private val folders = column(a)
    private var updating = false
    private var checking = false

    private val columns = listOf(7 to "Маленькие", 6 to "Средние", 5 to "Большие")

    init {
        isVerticalScrollBarEnabled = false
        addView(box)
        box.addView(a.label("Настройки", 28f, bold = true))
        group("Просмотр")
        option("Звук", "sound", "direct", listOf("direct" to "Напрямую на телевизор", "decode" to "Обрабатывать в приставке"))
        line("Субтитры", { if (Library.noSubtitles) "Выключены во всех фильмах" else "Включены" }) { Library.noSubtitles = !Library.noSubtitles; update() }
        group("Коллекция")
        line("Вид постеров", { if (Library.prefs.getBoolean("oneRow", true)) "Один ряд" else "Сетка" }) {
            Library.prefs.edit().putBoolean("oneRow", !Library.prefs.getBoolean("oneRow", true)).apply(); update()
        }
        line("Порядок по годам", { if (Library.prefs.getBoolean("newFirst", false)) "Сначала новые" else "Сначала старые" }) {
            Library.prefs.edit().putBoolean("newFirst", !Library.prefs.getBoolean("newFirst", false)).apply(); Library.reorder()
        }
        line("Размер постеров", { columns.first { it.first == Library.prefs.getInt("columns", 6) }.second }) {
            val i = columns.indexOfFirst { it.first == Library.prefs.getInt("columns", 6) }
            Library.prefs.edit().putInt("columns", columns[(i + 1) % columns.size].first).apply(); update()
        }
        line("Обновить коллекцию", { if (updating) "Проверяю…" else plural(Library.cards.size, "название", "названия", "названий") }) {
            if (!updating) { updating = true; update(); Library.refresh { updating = false; update() } }
        }
        group("Папки с фильмами")
        box.addView(folders, linear(FILL, WRAP))
        line("Добавить папку", { "" }) { disks() }
        group("О приложении")
        line("Проверить обновление", { if (checking) "Проверяю…" else "Версия ${BuildConfig.VERSION_NAME}" }) {
            if (!checking) { checking = true; update(); a.checkUpdate { checking = false; update() } }
        }
        val about = row(a).apply { setPadding(dp(16), dp(12), dp(16), dp(8)) }
        about.addView(ImageView(a).apply { setImageResource(R.drawable.tmdb); contentDescription = "TMDB" }, linear(dp(110), dp(15)))
        about.addView(a.label("This product uses the TMDB API but is not endorsed or certified by TMDB.", 13f, MUTED), linear(0, WRAP, 1f, l = dp(18)))
        box.addView(about)
        update()
    }

    private fun group(s: String) = box.addView(a.label(s, 14f, MUTED, bold = true), linear(WRAP, WRAP, l = dp(16), t = dp(22), b = dp(6)))

    private fun makeLine(title: String, value: String, click: () -> Unit): Pair<LinearLayout, TextView> {
        val l = row(a).apply {
            isFocusable = true; isClickable = true
            setPadding(dp(16), 0, dp(16), 0)
            minimumHeight = dp(46)
            background = round(0x99272342.toInt(), 12)
            setOnClickListener { click() }
        }
        val name = a.label(title, 16f, lines = 1); val v = a.label(value, 16f, MUTED, lines = 1)
        l.addView(name, linear(0, WRAP, 1f)); l.addView(v, linear(WRAP, WRAP, l = dp(16)))
        l.setOnFocusChangeListener { _, f ->
            l.background = l.round(if (f) WHITE else 0x99272342.toInt(), 12)
            name.setTextColor(if (f) DARK else WHITE); v.setTextColor(if (f) DARK else MUTED)
        }
        return l to v
    }

    private fun line(title: String, value: () -> String, click: () -> Unit) {
        val (l, v) = makeLine(title, value(), click)
        lines[title] = Triple(l, v, value)
        box.addView(l, linear(FILL, WRAP, b = dp(6)))
    }

    private fun option(title: String, key: String, def: String, all: List<Pair<String, String>>, then: () -> Unit = {}) =
        line(title, { all.firstOrNull { it.first == Library.prefs.getString(key, def) }?.second ?: "" }) {
            a.choose(title, all.map { it.second }, all.indexOfFirst { it.first == Library.prefs.getString(key, def) }) {
                Library.prefs.edit().putString(key, all[it].first).apply(); then(); update()
            }
        }

    private var folderState = ""

    fun update() {
        lines.values.forEach { it.second.text = it.third() }
        val all = if (Library.allowed()) Library.folders() else emptyList()
        val state = all.joinToString { it.path + it.kind + it.added }
        if (state == folderState && folders.childCount > 0) return
        folderState = state
        val had = folders.hasFocus()
        folders.removeAllViews()
        if (all.isEmpty()) folders.addView(a.label("Папки «Movies» и «TV Shows» на дисках находятся сами. Сейчас их не видно.", 14f, MUTED), linear(FILL, WRAP, l = dp(16), b = dp(10)))
        for (f in all) {
            val (l, _) = makeLine(where(f.path), if (f.kind == MOVIE) "Фильмы" else "Сериалы") {
                if (f.added) a.choose(File(f.path).name, listOf("Оставить", "Убрать из списка"), note = "Файлы на диске не изменятся.") { if (it == 1) Library.removeFolder(f.path) }
                else a.message(File(f.path).name, "Эта папка найдена сама. Файлы в ней приложение только читает.")
            }
            folders.addView(l, linear(FILL, WRAP, b = dp(6)))
        }
        if (had) folders.getChildAt(0)?.requestFocus()
    }

    /** Disk name instead of the long internal path. */
    private fun where(path: String): String {
        val d = Library.disks(false).firstOrNull { path == it.first.path || path.startsWith(it.first.path + "/") } ?: return path
        return d.second + path.removePrefix(d.first.path).split('/').filter { it.isNotEmpty() }.joinToString("") { "  ›  $it" }
    }

    fun enter() { lines.values.first().first.requestFocus() }

    private fun disks() {
        val all = Library.disks(false)
        a.choose("Где лежит папка?", all.map { it.second }) { browse(all[it].first) }
    }

    private fun browse(dir: File) {
        val inside = (dir.listFiles() ?: emptyArray()).filter { it.isDirectory && !it.name.startsWith(".") && !it.name.startsWith("$") }.sortedBy { it.name.lowercase() }
        a.choose(where(dir.path), listOf("Выбрать эту папку") + inside.map { it.name }) { i ->
            if (i > 0) browse(inside[i - 1])
            else a.choose("Что в этой папке?", listOf("Фильмы", "Сериалы")) { Library.addFolder(dir.path, if (it == 0) MOVIE else SERIES) }
        }
    }
}

package ee.ruslan.collection

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.media3.ui.PlayerView
import java.io.File

class PlayerActivity : Activity(), Watcher {
    private lateinit var card: Card
    private lateinit var file: VideoFile
    private var player: Exo? = null
    private lateinit var root: FrameLayout
    /** The picture of the player at work. */
    private var picture: View? = null
    private lateinit var panel: FrameLayout
    private lateinit var name: TextView
    private lateinit var bar: SeekLine
    private lateinit var now: TextView
    private lateinit var total: TextView
    private lateinit var pause: TextView
    private lateinit var wait: ProgressBar
    private val handler = Handler(Looper.getMainLooper())
    /** Where the person is rewinding to, or -1. The jump is made when the arrow rests. */
    private var target = -1L
    private var fromStart = false
    /** The TV did not take the sound as it is, so the box decodes it. */
    private var plain = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val c = Library.card(intent.getStringExtra("card"))
        val f = c?.files?.firstOrNull { it.path == intent.getStringExtra("path") }
        if (c == null || f == null) return finish()
        card = c; file = f
        fromStart = b == null && intent.getBooleanExtra("start", false)
        root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        wait = ProgressBar(this)
        root.addView(wait, frame(dp(54), dp(54), Gravity.CENTER))

        panel = FrameLayout(this).apply {
            clipChildren = false
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xF00F0D1C.toInt(), 0x900F0D1C.toInt(), 0))
        }
        val box = column(this)
        name = label("", 24f, bold = true, lines = 1)
        box.addView(name)
        val line = row(this)
        now = label("0:00", 14f); total = label("0:00", 14f, MUTED)
        bar = SeekLine()
        line.addView(now, linear(dp(62), WRAP)); line.addView(bar, linear(0, dp(26), 1f)); line.addView(total, linear(dp(62), WRAP).apply { marginStart = dp(12) })
        box.addView(line, linear(FILL, WRAP, t = dp(14)))
        val buttons = row(this)
        pause = button("Пауза", R.drawable.ic_pause) { toggle() }
        buttons.addView(pause)
        buttons.addView(button("Субтитры", R.drawable.ic_subs) { tracks(true) }, linear(WRAP, WRAP, l = dp(12)))
        buttons.addView(button("Звук", R.drawable.ic_sound) { tracks(false) }, linear(WRAP, WRAP, l = dp(12)))
        box.addView(buttons, linear(WRAP, WRAP, t = dp(12)))
        panel.addView(box, frame(FILL, WRAP, Gravity.BOTTOM, l = dp(48), r = dp(48), b = dp(28)))
        root.addView(panel, frame(FILL, dp(250), Gravity.BOTTOM))
        setContentView(root)
        panel.visibility = View.INVISIBLE
    }

    override fun onStart() { super.onStart(); if (::file.isInitialized) begin() }

    // The film's page reads the place as soon as it is back, so it is saved before that.
    override fun onPause() { save(); super.onPause() }

    override fun onStop() {
        save()
        handler.removeCallbacksAndMessages(null)
        close()
        super.onStop()
    }

    private fun close() {
        player?.release(); player = null
        picture?.let { root.removeView(it) }; picture = null
    }

    /** Starts the file where it was left, or exactly [at] when only the way of sound changes. */
    private fun begin(at: Long = -1) {
        close()
        name.text = if (card.kind == SERIES) card.title + "   ·   ${file.season} сезон, ${file.episode} серия" + (card.episodeInfo(file)?.name?.let { "   ·   $it" } ?: "") else card.title + if (card.parts) "   ·   ${file.episode} серия" else ""
        target = -1
        wait.visibility = View.VISIBLE
        val stop = Library.stop(card, file)
        val from = if (at >= 0) at else if (!fromStart && stop?.started == true) maxOf(0, stop.position - 3000) else 0
        fromStart = false
        Log.i("Player", "start at ${from / 1000}s")
        val v = PlayerView(this).apply { useController = false; isFocusable = false }; picture = v
        root.addView(v, 0, frame(FILL, FILL))
        val p = Exo(this, v, card, file.path, from, plain || Library.prefs.getString("sound", "direct") == "decode", this)
        player = p
        // The TV needs a moment to switch, and the first seconds of the film should not be lost in it.
        if (Build.VERSION.SDK_INT >= 30 && Screen.match(this, Screen.frameRate(File(file.path)))) handler.postDelayed({ if (player === p) p.going = true }, 2500)
        else p.going = true
        handler.removeCallbacks(tick); handler.post(tick)
    }

    override fun waiting(on: Boolean) { wait.visibility = if (on) View.VISIBLE else View.GONE }
    override fun going() = showPause()

    override fun failed(why: String, sound: Boolean) {
        if (player == null) return
        Log.w("Player", "failed: $why, sound $sound")
        save()
        val at = player!!.position.coerceAtLeast(0)
        // Once more from the same place, now with the sound decoded in the box.
        if (sound && !plain && File(file.path).exists()) { plain = true; begin(at); return }
        wait.visibility = View.GONE
        val gone = !File(file.path).exists()
        close()
        message(if (gone) "Диск отключился" else "Этот файл не играет",
            if (gone) "Подключите диск к приставке. Место остановки сохранено." else if (why.startsWith("Приставка")) "$why." else "Возможно, файл повреждён ($why).").setOnDismissListener { finish() }
    }

    private val tick = object : Runnable {
        var n = 0
        override fun run() {
            draw()
            if (++n % 10 == 0) save()
            if (n % 20 == 0) { player?.log(); Log.i("Player", "screen ${display?.refreshRate}") }
            handler.postDelayed(this, 500) }
    }

    private fun draw() {
        val p = player ?: return
        val d = p.duration
        val at = if (target >= 0) target else p.position
        now.text = clock(at); total.text = clock(d)
        bar.part = if (d > 0) at.toFloat() / d else 0f
        bar.invalidate()
    }

    private fun save() {
        val p = player ?: return
        if (p.duration > 0 && p.position > 5000) Library.saveStop(file, p.position, p.duration)
    }

    override fun ended() {
        player?.let { if (it.duration > 0) Library.saveStop(file, it.duration, it.duration) }
        val next = if (card.kind == SERIES || card.parts) card.episodes.let { l ->
            l.getOrNull(l.indexOfFirst { it.season == file.season && it.episode == file.episode } + 1)
        } else null
        if (next == null) finish() else { file = next; begin(); show() }
    }

    private fun showPause() {
        val on = player?.going == true
        pause.text = if (on) "Пауза" else "Смотреть"
        pause.setCompoundDrawablesRelativeWithIntrinsicBounds(if (on) R.drawable.ic_pause else R.drawable.ic_play, 0, 0, 0)
    }

    private fun toggle() { player?.let { it.going = !it.going }; stay() }

    private val hide = Runnable {
        if (player?.going == true) panel.animate().alpha(0f).setDuration(200).withEndAction { panel.visibility = View.INVISIBLE }.start()
    }

    private val open get() = panel.visibility == View.VISIBLE && panel.alpha > 0f

    /** Shows the panel and starts the countdown to hiding it anew. */
    private fun show(focus: View? = null) {
        panel.animate().cancel()
        panel.visibility = View.VISIBLE; panel.alpha = 1f
        (focus ?: if (panel.hasFocus()) null else pause)?.requestFocus()
        draw(); stay()
    }

    private fun stay() { handler.removeCallbacks(hide); handler.postDelayed(hide, 4500) }

    private val jump = Runnable { if (target >= 0) { player?.seek(target); target = -1 } }

    private fun rewind(sign: Int, repeat: Int) {
        val p = player ?: return
        if (p.duration <= 0) return
        // Holding the arrow speeds up.
        val step = when { repeat > 40 -> 120000L; repeat > 15 -> 60000L; repeat > 4 -> 30000L; else -> 10000L }
        target = ((if (target >= 0) target else p.position) + sign * step).coerceIn(0, maxOf(0, p.duration - 1000))
        handler.removeCallbacks(jump); handler.postDelayed(jump, 500)
        draw(); stay()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val side = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
            else -> 0
        }
        val media = e.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND || e.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        if (side != 0 && (media || !open || bar.hasFocus())) {
            if (down) { if (!open || media) show(bar); rewind(side, e.repeatCount) }
            return true
        }
        when (e.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                if (down && e.repeatCount == 0) { show(); toggle() }; return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!open) {
                if (down && e.repeatCount == 0) { show(pause); toggle() }; return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (!open) { if (down) show(pause); return true }
            KeyEvent.KEYCODE_BACK -> if (open && player?.going == true) {
                if (down) { handler.removeCallbacks(hide); hide.run() }; return true
            }
        }
        if (down) stay()
        return super.dispatchKeyEvent(e)
    }

    private fun tracks(text: Boolean) {
        val p = player ?: return
        val all = p.tracks(text)
        if (all.isEmpty()) { message(if (text) "Субтитры" else "Звук", if (text) "В этом файле нет субтитров." else "В этом файле нет звука."); return }
        // Tracks that look the same get a number, otherwise there is no telling them apart.
        val names = all.mapIndexed { i, t ->
            if (all.count { it.name == t.name } > 1) "${t.name}  ·  ${all.take(i + 1).count { it.name == t.name }}" else t.name
        }
        val on = all.indexOfFirst { it.on }
        if (text) choose("Субтитры", listOf("Выключить") + names, on + 1) { if (it == 0) p.subtitlesOff() else all[it - 1].pick() }
        else choose("Звук", names, on) { all[it].pick() }
    }

    private inner class SeekLine : View(this) {
        var part = 0f
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        init { isFocusable = true; contentDescription = "Перемотка"; setOnClickListener { toggle() } }
        override fun onFocusChanged(g: Boolean, d: Int, r: android.graphics.Rect?) { super.onFocusChanged(g, d, r); invalidate() }
        override fun onDraw(c: android.graphics.Canvas) {
            val h = dp(if (hasFocus()) 3 else 2).toFloat(); val y = height / 2f
            val r = dp(9).toFloat(); val x = r + (width - 2 * r) * part.coerceIn(0f, 1f)
            paint.color = 0x55FFFFFF; c.drawRoundRect(r, y - h, width - r, y + h, h, h, paint)
            paint.color = ACCENT; c.drawRoundRect(r, y - h, x, y + h, h, h, paint)
            paint.color = WHITE; c.drawCircle(x, y, if (hasFocus()) r else r * 0.55f, paint)
        }
    }
}

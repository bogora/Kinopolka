package ee.ruslan.collection

import android.animation.ObjectAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

const val BG = 0xFF0F0D1C.toInt()
const val PANEL = 0xFF272342.toInt()
const val WHITE = 0xFFFFFFFF.toInt()
const val MUTED = 0xFFA9A3C2.toInt()
const val ACCENT = 0xFF7C5CFF.toInt()
/** Asks [Images] for a logo: its empty borders are cut off. */
const val LOGO = 500
const val STAR = 0xFFFFC93C.toInt()
const val DARK = 0xFF15122A.toInt()
const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Int) = context.dp(v)

fun Context.label(s: CharSequence, size: Float, color: Int = WHITE, bold: Boolean = false, lines: Int = 0) = TextView(this).apply {
    text = s
    setTextSize(TypedValue.COMPLEX_UNIT_DIP, size)
    setTextColor(color)
    includeFontPadding = false
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END }
}

fun View.round(shape: Int, radius: Int, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(shape); cornerRadius = dp(radius).toFloat()
    if (stroke > 0) setStroke(dp(stroke), strokeColor)
}

fun View.clipRound(radius: Int) {
    val r = dp(radius).toFloat()
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, r)
    }
    clipToOutline = true
}

fun linear(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }

fun frame(w: Int, h: Int, g: Int = Gravity.TOP or Gravity.START, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    FrameLayout.LayoutParams(w, h, g).apply { setMargins(l, t, r, b) }

fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
fun row(c: Context) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }

/** White with dark text under focus. */
fun Context.button(s: String, icon: Int = 0, main: Boolean = false, click: () -> Unit) = label(s, 16f, bold = true).apply {
    gravity = Gravity.CENTER
    setPadding(dp(if (icon != 0) 14 else 20), 0, dp(20), 0)
    minHeight = dp(42)
    isFocusable = true; isClickable = true
    paint(if (main) ACCENT else PANEL)
    if (icon != 0) {
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        compoundDrawablePadding = dp(8)
        compoundDrawableTintList = focusColors(WHITE)
    }
    grow(this, 1.05f)
    setOnClickListener { click() }
}

private fun focusColors(rest: Int) = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(DARK, rest))

fun TextView.paint(rest: Int, radius: Int = 21, stroke: Int = 0) {
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), round(WHITE, radius))
        addState(intArrayOf(), round(rest, radius, stroke, ACCENT))
    }
    setTextColor(focusColors(WHITE))
}

fun grow(v: View, by: Float) = v.setOnFocusChangeListener { _, f -> scale(v, if (f) by else 1f) }

fun scale(v: View, to: Float) {
    v.animate().scaleX(to).scaleY(to).setDuration(140).start()
    v.translationZ = if (to > 1f) v.dp(6).toFloat() else 0f
}

/** ★ 7.8 IMDb · 1987 · 1 ч 44 мин · фантастика */
fun facts(c: Card): CharSequence {
    val s = SpannableStringBuilder()
    fun add(t: String) { if (t.isNotEmpty()) { if (s.isNotEmpty()) s.append("   ·   "); s.append(t) } }
    c.info?.rating?.takeIf { it.isNotEmpty() }?.let {
        s.append("★ ", ForegroundColorSpan(STAR), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.append(it, ForegroundColorSpan(WHITE), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append(" ${c.info.ratingSource}")
    }
    if (c.year > 0) add(c.year.toString())
    if (c.kind == SERIES) add(plural(c.seasons.size, "сезон", "сезона", "сезонов")) else add(c.info?.runtime ?: "")
    add(c.info?.genres ?: "")
    add(c.best)
    return s
}

fun plural(n: Int, one: String, few: String, many: String) = "$n " + when {
    n % 10 == 1 && n % 100 != 11 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}

/** Large film still that melts into the background to the left and down. */
class Backdrop(c: Context, part: Float, private val strong: Boolean = false) : FrameLayout(c) {
    /** Share of the screen's width. */
    var part = part
        set(v) { if (v != field) { field = v; requestLayout() } }
    private var front = ImageView(c); private var back = ImageView(c)
    private var url = ""

    init {
        for (v in listOf(back, front)) { v.scaleType = ImageView.ScaleType.CENTER_CROP; v.alpha = 0f; addView(v, frame(FILL, FILL)) }
        foreground = object : Drawable() {
            private val side = Paint(); private val low = Paint()
            override fun onBoundsChange(b: android.graphics.Rect) {
                val clear = BG and 0xFFFFFF
                // On a film's page much text lies on the picture, so the shade is thicker there.
                val full = strong || part > 0.8f
                side.shader = LinearGradient(0f, 0f, b.width() * (if (full) 0.8f else 0.75f), 0f, intArrayOf(BG, clear or (if (full) 0xD8000000 else 0xB0000000).toInt(), clear), floatArrayOf(0f, if (full) 0.55f else 0.4f, 1f), Shader.TileMode.CLAMP)
                low.shader = LinearGradient(0f, b.height() * 0.35f, 0f, b.height().toFloat(), clear, BG, Shader.TileMode.CLAMP)
            }
            override fun draw(c: Canvas) { c.drawRect(bounds, side); c.drawRect(bounds, low) }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: ColorFilter?) {}
            @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val mine = (MeasureSpec.getSize(w) * part).toInt()
        super.onMeasure(MeasureSpec.makeMeasureSpec(mine, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(mine * 9 / 16, MeasureSpec.EXACTLY))
    }

    fun show(u: String) {
        if (u == url) return
        url = u
        if (u.isEmpty()) { for (v in listOf(front, back)) v.animate().alpha(0f).setDuration(250).start(); return }
        Images.load(u, 1280) { b ->
            if (u != url) return@load
            front.animate().cancel(); back.animate().cancel()
            front.alpha = 1f
            val old = front
            front = back; back = old
            front.setImageBitmap(b)
            front.bringToFront()
            front.alpha = 0f
            front.animate().alpha(1f).setDuration(300).withEndAction { back.alpha = 0f }.start()
        }
    }
}

/** The film's logo, or its name in large letters when there is no good logo. */
class TitleView(c: Context, private val h: Int, private val size: Float) : FrameLayout(c) {
    private val logo = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_START }
    private val name = c.label("", size, bold = true, lines = 2)

    init {
        addView(logo, frame(c.dp(300), c.dp(h), Gravity.BOTTOM or Gravity.START))
        addView(name, frame(WRAP, WRAP, Gravity.BOTTOM or Gravity.START))
    }

    fun show(c: Card) {
        val url = c.info?.logo ?: ""
        name.text = c.title
        name.visibility = if (url.isEmpty()) VISIBLE else INVISIBLE
        contentDescription = c.title
        Images.into(logo, url, LOGO) { b ->
            if (b == null || Images.tooDark(b)) { logo.setImageDrawable(null); name.visibility = VISIBLE }
            else {
                // As large as fits, standing on the line above the facts.
                val k = minOf(dp(300).toFloat() / b.width, dp(h).toFloat() / b.height)
                logo.layoutParams = frame((b.width * k).toInt(), (b.height * k).toInt(), Gravity.BOTTOM or Gravity.START)
            }
        }
    }
}

class PosterView(c: Context, private val captions: Boolean) : LinearLayout(c) {
    private val art = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val name = c.label("", 15f, bold = true, lines = 5).apply { gravity = Gravity.CENTER; setPadding(dp(10), dp(10), dp(10), dp(10)) }
    private val bar = View(c).apply { setBackgroundColor(ACCENT); pivotX = 0f }
    private val track = FrameLayout(c).apply { setBackgroundColor(0x99000000.toInt()); addView(bar, frame(FILL, FILL)) }
    private val frame = object : FrameLayout(c) {
        override fun onMeasure(w: Int, h: Int) {
            val s = MeasureSpec.getSize(w)
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(s * 3 / 2, MeasureSpec.EXACTLY))
        }
    }
    private val title = c.label("", 13f, lines = 1).apply { isSingleLine = true }
    private val year = c.label("", 12f, MUTED, lines = 1)

    init {
        orientation = VERTICAL
        isFocusable = true; isClickable = true
        clipChildren = false
        frame.clipRound(12)
        frame.background = round(PANEL, 12)
        frame.addView(name, frame(FILL, FILL))
        frame.addView(art, frame(FILL, FILL))
        frame.addView(track, frame(FILL, dp(4), Gravity.BOTTOM))
        addView(frame, linear(FILL, WRAP))
        if (captions) { addView(title, linear(FILL, WRAP, t = dp(8))); addView(year, linear(FILL, WRAP, t = dp(3))) }
    }

    fun focusLook(on: Boolean) {
        pivotX = width / 2f; pivotY = frame.height / 2f
        scale(this, if (on) 1.08f else 1f)
        frame.foreground = if (on) round(0, 12, 3, WHITE) else null
        title.setTextColor(if (on) WHITE else 0xFFDAD6EA.toInt())
        // A long name runs while its poster is in focus.
        title.ellipsize = if (on) TextUtils.TruncateAt.MARQUEE else TextUtils.TruncateAt.END
        title.isSelected = on
    }

    fun show(c: Card) {
        contentDescription = c.title
        name.text = when { c.info != null -> c.title; c.searching -> c.title; else -> java.io.File(c.files[0].path).nameWithoutExtension }
        name.visibility = VISIBLE
        Images.into(art, c.info?.poster ?: "", 342) { if (it != null) name.visibility = INVISIBLE }
        val stop = if (c.kind == MOVIE) Library.stop(c, if (c.parts) Library.nextEpisode(c) else c.versions[0]) else null
        track.visibility = if (stop?.started == true) VISIBLE else GONE
        bar.scaleX = stop?.part ?: 0f
        title.text = c.title
        year.text = listOf(if (c.year > 0) c.year.toString() else "", c.best).filter { it.isNotEmpty() }.joinToString("  ·  ")
    }

    /** A search result on the "Исправить" screen. */
    fun show(f: Addons.Found) {
        contentDescription = "${f.name} ${f.year}"
        name.text = f.name; name.visibility = VISIBLE
        Images.into(art, f.poster, 342) { if (it != null) name.visibility = INVISIBLE }
        track.visibility = GONE
        title.text = f.name; year.text = if (f.year > 0) f.year.toString() else ""
    }
}

/** A list to choose one line from. */
/** The line under the title of a dialog, to change it while the dialog is open. */
const val NOTE = 0x4B01

fun Activity.choose(title: String, options: List<String>, current: Int = -1, note: String = "", pick: (Int) -> Unit): Dialog {
    val d = Dialog(this)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val box = column(this).apply { background = round(0xFF1D1933.toInt(), 20); setPadding(dp(24), dp(24), dp(24), dp(20)) }
    box.addView(label(title, 21f, bold = true))
    if (note.isNotEmpty()) box.addView(label(note, 14f, MUTED, lines = 9).apply { id = NOTE }, linear(FILL, WRAP, t = dp(8)))
    val list = column(this)
    options.forEachIndexed { i, s ->
        list.addView(label((if (i == current) "✓  " else "") + s, 16f, lines = 2).apply {
            paint(0, 10); isFocusable = true; isClickable = true
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(9)); minHeight = dp(42)
            setOnClickListener { d.dismiss(); pick(i) }
        }, linear(FILL, WRAP, t = dp(3)))
    }
    val scroll = object : ScrollView(this) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(dp(360), MeasureSpec.AT_MOST))
    }.apply { addView(list); isVerticalScrollBarEnabled = false }
    // A long list must not slide over the title.
    box.clipChildren = true
    box.addView(scroll, linear(FILL, WRAP, t = dp(12)))
    d.setContentView(box, ViewGroup.LayoutParams(dp(440), WRAP))
    d.window?.setBackgroundDrawable(ColorDrawable(0))
    d.window?.setDimAmount(0.65f)
    d.setOnShowListener { list.getChildAt(maxOf(0, current))?.requestFocus() }
    d.show()
    return d
}

fun Activity.message(title: String, text: String) = choose(title, listOf("Понятно"), note = text) {}

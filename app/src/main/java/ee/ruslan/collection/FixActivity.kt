package ee.ruslan.collection

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import kotlin.concurrent.thread

/** Choosing the right film by hand. */
class FixActivity : Activity() {
    private var found: List<Addons.Found> = emptyList()
    private lateinit var list: RecyclerView
    private lateinit var state: TextView
    private lateinit var field: EditText
    private lateinit var card: Card
    private var turn = 0
    private var saving = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        card = Library.card(intent.getStringExtra("card")) ?: return finish()
        val box = column(this).apply { setBackgroundColor(BG); setPadding(dp(56), dp(30), 0, 0) }
        box.addView(label(if (card.kind == SERIES) "Какой это сериал?" else "Какой это фильм?", 28f, bold = true))
        box.addView(label("Файл: ${File(card.files[0].path).name}", 14f, MUTED, lines = 1), linear(FILL, WRAP, t = dp(8)))
        field = EditText(this).apply {
            setText(card.files[0].title); setSelection(text.length)
            setTextColor(WHITE); textSize = 18f
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setPadding(dp(18), 0, dp(18), 0)
            background = round(PANEL, 14)
            setOnFocusChangeListener { _, f -> background = round(PANEL, 14, if (f) 3 else 0, WHITE) }
            setOnClickListener { getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }
            setOnEditorActionListener { _, _, _ -> search(); true }
        }
        val line = row(this)
        line.addView(field, linear(dp(480), dp(46)))
        line.addView(button("Найти", main = true) { search() }, linear(WRAP, WRAP, l = dp(14)))
        box.addView(line, linear(FILL, WRAP, t = dp(18)))
        state = label("", 15f, MUTED)
        box.addView(state, linear(FILL, WRAP, t = dp(18)))
        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
            clipToPadding = false; clipChildren = false; itemAnimator = null; isFocusable = false
            setPadding(0, dp(16), dp(56), 0)
            adapter = Results()
        }
        box.clipToPadding = false; box.clipChildren = false
        box.addView(list, linear(FILL, WRAP, t = dp(2)))
        setContentView(box)
        search()
    }

    private fun search() {
        val text = field.text.toString().trim()
        if (text.isEmpty()) return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        state.text = "Ищу…"
        val mine = ++turn
        thread {
            val r = try { Addons.search(card.kind, text) } catch (e: Exception) { null }
            runOnUiThread {
                if (mine != turn || isDestroyed) return@runOnUiThread
                found = r ?: emptyList()
                state.text = if (r == null) "Нет связи с интернетом. Попробуйте позже." else if (r.isEmpty()) "Ничего не найдено. Попробуйте другое название." else "Выберите правильный постер. Выбор запомнится."
                list.adapter!!.notifyDataSetChanged()
                list.scrollToPosition(0)
                if (found.isNotEmpty()) list.post { list.getChildAt(0)?.requestFocus() }
            }
        }
    }

    private inner class Results : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = found.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val v = PosterView(this@FixActivity, true)
            v.layoutParams = RecyclerView.LayoutParams(dp(136), WRAP).apply { setMargins(dp(2), 0, dp(18), 0) }
            v.setOnFocusChangeListener { _, f -> v.focusLook(f) }
            val h = object : RecyclerView.ViewHolder(v) {}
            v.setOnClickListener {
                val f = found.getOrNull(h.bindingAdapterPosition)
                if (f != null && !saving) {
                    saving = true
                    state.text = "Сохраняю «${f.name}»…"
                    Library.choose(card, f.id) { ok -> saving = false; if (ok) finish() else state.text = "Не удалось загрузить описание. Попробуйте ещё раз." }
                }
            }
            return h
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) = (h.itemView as PosterView).show(found[i])
    }
}

package com.ratskey.v2.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.SymbolCatalog
import com.ratskey.v2.data.SymbolEntry
import java.util.concurrent.Executors

/** A separate, paged offline picker. Its search pad never writes into the host editor. */
class SymbolPicker(
    context: Context,
    initialMode: String,
    private val theme: KeyboardTheme,
    private val insert: (String) -> Unit,
    private val dismiss: () -> Unit,
) : LinearLayout(context), AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val catalog = SymbolCatalog(context.applicationContext)
    private val preference = context.getSharedPreferences("emotes", Context.MODE_PRIVATE)
    private var mode = initialMode
    private var query = ""
    private var offset = 0
    private var group: Int? = null
    private var filter = "block:Mathematical Operators"
    private var version = 0
    private var closed = false
    private var entries = emptyList<SymbolEntry>()
    private val count = 144
    private lateinit var title: TextView
    private lateinit var grid: GridView
    private lateinit var pad: LinearLayout
    private lateinit var filters: LinearLayout
    private var symbolKeys = false
    private val tabButtons = mutableMapOf<String, Button>()
    private val emojiFont by lazy {
        Typeface.createFromAsset(context.assets, "emoji/NotoColorEmoji.ttf")
    }

    init {
        orientation = VERTICAL
        background = ThemeSurface(theme.deck, theme.deckFill)
        setPadding(dp(8), dp(8), dp(8), dp(4))
        val tabs = row()
        listOf("emoji" to "Emoji", "unicode" to "Unicode", "emotes" to "Emotes").forEach {
            (value, label) ->
            val tab =
                button(label) {
                    if (mode != value) {
                        mode = value
                        query = ""
                        offset = 0
                        entries = emptyList()
                        grid.adapter = null
                        updateTabs()
                        rebuildFilters()
                        load()
                    }
                }
            tabButtons[value] = tab
            tabs.addView(tab, LayoutParams(0, -1, 1f).apply { marginEnd = dp(2) })
        }
        updateTabs()
        tabs.addView(button("×") { dismiss() }, LayoutParams(dp(52), -1))
        addView(tabs, LayoutParams(-1, dp(52)))
        val tools = row()
        title =
            TextView(context).apply {
                textSize = 17f
                setTextColor(theme.text)
                gravity = Gravity.CENTER_VERTICAL
                minWidth = dp(80)
                setPadding(dp(12), 0, dp(8), 0)
            }
        tools.addView(title, LayoutParams(0, -1, 1f))
        tools.addView(
            button("Search") {
                pad.visibility = if (pad.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        )
        tools.addView(
            button("‹") {
                offset = (offset - count).coerceAtLeast(0)
                load()
            }
        )
        tools.addView(
            button("›") {
                if (entries.size >= count) {
                    offset += count
                    load()
                }
            }
        )
        addView(tools, LayoutParams(-1, dp(48)))
        filters = row()
        addView(
            HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(filters)
            },
            LayoutParams(-1, dp(48)),
        )
        grid =
            GridView(context).apply {
                numColumns = GridView.AUTO_FIT
                columnWidth = dp(56)
                stretchMode = GridView.STRETCH_COLUMN_WIDTH
                horizontalSpacing = dp(4)
                verticalSpacing = dp(4)
                setPadding(0, dp(6), 0, dp(4))
                clipToPadding = false
                setOnItemClickListener { _, _, position, _ ->
                    entries.getOrNull(position)?.let { insert(it.text) }
                }
                setOnItemLongClickListener { _, _, position, _ ->
                    val entry =
                        entries.getOrNull(position) ?: return@setOnItemLongClickListener false
                    if (mode == "unicode") {
                        worker.execute {
                            val description =
                                runCatching { catalog.details(entry) }
                                    .getOrDefault(entry.description)
                            main.post { if (!closed) title.text = description.replace("\n", " · ") }
                        }
                    } else title.text = entry.description
                    true
                }
            }
        addView(grid, LayoutParams(-1, 0, 1f))
        pad =
            LinearLayout(context).apply {
                orientation = VERTICAL
                visibility = View.GONE
            }
        addView(pad, LayoutParams(-1, -2))
        rebuildPad()
        rebuildFilters()
        load()
    }

    private fun updateTabs() {
        tabButtons.forEach { (value, button) ->
            val selected = value == mode
            button.background = controlSurface(if (selected) theme.accent else theme.function)
            button.setTextColor(if (selected) contrastText(theme.accent) else theme.text)
            button.isSelected = selected
        }
    }

    private fun contrastText(color: Int): Int {
        val brightness =
            (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
        return if (brightness >= 150) Color.BLACK else Color.WHITE
    }

    private fun controlSurface(fill: Int): RippleDrawable {
        val gradient =
            when (fill) {
                theme.key -> theme.keyFill
                theme.function -> theme.functionFill
                else -> com.ratskey.v2.data.ThemeFill.solid(fill)
            }
        val shape = ThemeSurface(fill, gradient, dp(10).toFloat(), theme.border, dp(1).toFloat())
        return RippleDrawable(ColorStateList.valueOf(0x33ffffff), shape, null)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun row() = LinearLayout(context).apply { orientation = HORIZONTAL }

    private fun button(label: String, action: () -> Unit) =
        Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            minWidth = dp(48)
            minimumWidth = dp(48)
            minimumHeight = 0
            setTextColor(theme.text)
            background = controlSurface(theme.function)
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LayoutParams(-2, -1).apply { marginEnd = dp(4) }
            setOnClickListener { action() }
        }

    private fun rebuildPad() {
        pad.removeAllViews()
        val rows =
            if (symbolKeys) listOf("1234567890", "+-{}\\_#", "!@$%&*()")
            else listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        for (chars in rows) {
            val line = row()
            for (c in chars) line.addView(
                button(c.toString()) {
                    query += c
                    offset = 0
                    load()
                },
                LayoutParams(0, dp(42), 1f),
            )
            pad.addView(line)
        }
        val controls = row()
        controls.addView(
            button(if (symbolKeys) "ABC" else "123") {
                symbolKeys = !symbolKeys
                rebuildPad()
            }
        )
        controls.addView(
            button("Space") {
                query += " "
                offset = 0
                load()
            },
            LayoutParams(0, dp(44), 1f),
        )
        controls.addView(
            button("⌫") {
                if (query.isNotEmpty()) query = query.dropLast(1)
                offset = 0
                load()
            }
        )
        controls.addView(
            button("Clear") {
                query = ""
                offset = 0
                load()
            }
        )
        controls.addView(
            button("Done") {
                pad.visibility = View.GONE
                load()
            }
        )
        pad.addView(controls, LayoutParams(-1, dp(44)))
    }

    private fun rebuildFilters() {
        filters.removeAllViews()
        when (mode) {
            "emoji" -> {
                filters.addView(
                    button("All") {
                        group = null
                        offset = 0
                        load()
                    }
                )
                listOf(
                        "Faces",
                        "People",
                        "Animals",
                        "Food",
                        "Travel",
                        "Activities",
                        "Objects",
                        "Symbols",
                        "Flags",
                        "Components",
                    )
                    .forEachIndexed { index, label ->
                        filters.addView(
                            button(label) {
                                group = index
                                offset = 0
                                load()
                            }
                        )
                    }
            }
            "unicode" -> {
                listOf(
                        "Math" to "block:Mathematical Operators",
                        "All" to "all",
                        "CP437" to "oem",
                        "CP1252" to "win",
                    )
                    .forEach { (label, value) ->
                        filters.addView(
                            button(label) {
                                filter = value
                                query = ""
                                offset = 0
                                load()
                            }
                        )
                    }
                filters.addView(
                    button("Blocks") {
                        worker.execute {
                            val blocks = runCatching { catalog.blocks() }.getOrDefault(emptyList())
                            main.post {
                                if (closed) return@post
                                filters.removeAllViews()
                                filters.addView(button("Back") { rebuildFilters() })
                                blocks.forEach { block ->
                                    filters.addView(
                                        button(block) {
                                            filter = "block:$block"
                                            query = ""
                                            offset = 0
                                            load()
                                            rebuildFilters()
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
            else ->
                filters.addView(
                    button("+ Save query") {
                        if (query.isNotEmpty()) {
                            val values =
                                preference
                                    .getStringSet("custom", emptySet())
                                    .orEmpty()
                                    .toMutableSet()
                            values.add(query)
                            preference.edit().putStringSet("custom", values).apply()
                            query = ""
                            offset = 0
                            load()
                        }
                    }
                )
        }
    }

    private fun load() {
        if (closed) return
        val request = ++version
        val q = query
        val page = offset
        val selected = mode
        val g = group
        val f = filter
        val heading = if (query.isEmpty()) mode.replaceFirstChar { it.uppercase() } else query
        title.text = if (grid.adapter == null) "$heading · Loading…" else heading
        worker.execute {
            val result =
                runCatching {
                        when (selected) {
                            "emoji" -> catalog.emojiPage(q, g, page, count)
                            "unicode" -> catalog.unicodePage(q, f, page, count)
                            else ->
                                (listOf(
                                        "(◕‿◕)",
                                        "¯\\_(ツ)_/¯",
                                        "(╯°□°）╯︵ ┻━┻",
                                        "ʕ•ᴥ•ʔ",
                                        "(ง •̀_•́)ง",
                                    ) + preference.getStringSet("custom", emptySet()).orEmpty())
                                    .distinct()
                                    .filter { q.isEmpty() || q in it }
                                    .drop(page)
                                    .take(count)
                                    .map { SymbolEntry(it, "Text emote") }
                        }
                    }
                    .getOrDefault(emptyList())
            main.post {
                if (closed || request != version) return@post
                entries = result
                title.text = if (result.isEmpty()) "$heading · No results" else heading
                grid.columnWidth = dp(if (selected == "emotes") 120 else 56)
                grid.adapter =
                    object : BaseAdapter() {
                        override fun getCount() = entries.size

                        override fun getItem(position: Int) = entries[position]

                        override fun getItemId(position: Int) = position.toLong()

                        override fun getView(position: Int, old: View?, parent: ViewGroup?): View {
                            val t = (old as? TextView) ?: TextView(context)
                            val entry = entries[position]
                            t.text = entry.text
                            t.contentDescription = entry.description
                            t.gravity = Gravity.CENTER
                            t.textSize = if (selected == "emotes") 17f else 29f
                            t.typeface = if (selected == "emoji") emojiFont else Typeface.DEFAULT
                            t.setTextColor(theme.text)
                            if (old == null) t.background = controlSurface(theme.key)
                            t.layoutParams = android.widget.AbsListView.LayoutParams(-1, dp(56))
                            return t
                        }
                    }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        version++
        worker.execute { catalog.close() }
        worker.shutdown()
    }
}

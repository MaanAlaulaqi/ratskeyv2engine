package com.ratskey.v2.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

data class SymbolEntry(val text: String, val description: String)

/** Offline catalog access. A caller owns the worker thread and this database lifecycle. */
class SymbolCatalog(private val context: Context) : AutoCloseable {
    private var database: SQLiteDatabase? = null

    private data class Emoji(
        val group: Int,
        val text: String,
        val name: String,
        val keywords: String,
        val search: SymbolSearchRanking.Index = SymbolSearchRanking.Index(text, name, keywords),
    )

    private val emoji by lazy {
        val keywords =
            context.assets.open("emoji/keywords.tsv").bufferedReader().useLines { lines ->
                lines
                    .mapNotNull { line ->
                        line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
                    }
                    .toMap()
            }
        context.assets.open("emoji/catalog.tsv").bufferedReader().useLines { lines ->
            lines
                .mapNotNull { line ->
                    line
                        .split('\t', limit = 3)
                        .takeIf { it.size == 3 }
                        ?.let { Emoji(it[0].toInt(), it[1], it[2], keywords[it[1]].orEmpty()) }
                }
                .toList()
        }
    }

    private fun db(): SQLiteDatabase {
        database?.let {
            return it
        }
        val revision =
            context.assets.open("unicode/revision.txt").bufferedReader().use { it.readLine() }
        require(revision.matches(Regex("[0-9a-f]{64}")))
        val directory = File(context.cacheDir, "unicode").apply { mkdirs() }
        val file = File(directory, "$revision.db")
        if (!file.exists()) {
            val temporary = File.createTempFile("unicode-", ".tmp", directory)
            try {
                GZIPInputStream(context.assets.open("unicode/catalog.kuc")).use { input ->
                    temporary.outputStream().use { input.copyTo(it) }
                }
                check(temporary.renameTo(file) || file.exists())
            } finally {
                temporary.delete()
            }
        }
        return SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
            .also { database = it }
    }

    fun emojiPage(query: String, group: Int?, offset: Int, count: Int): List<SymbolEntry> {
        val normalized = SymbolSearchRanking.normalize(query)
        val words = SymbolSearchRanking.terms(query)
        val available = emoji.asSequence().filter { group == null || it.group == group }
        val ordered = if (words.isEmpty()) available else available
            .mapNotNull { item -> item.search.score(normalized, words)?.let { item to it } }
            .sortedBy { it.second }
            .map { it.first }
        return ordered.drop(offset).take(count).map { SymbolEntry(it.text, it.name) }.toList()
    }

    fun blocks(): List<String> =
        db()
            .rawQuery(
                "SELECT name FROM blocks WHERE id IN(SELECT DISTINCT block FROM chars) ORDER BY name COLLATE NOCASE",
                null,
            )
            .use { buildList { while (it.moveToNext()) add(it.getString(0)) } }

    private fun scalar(cp: Int): String? =
        if (Character.isValidCodePoint(cp) && cp !in 0xd800..0xdfff) String(Character.toChars(cp))
        else null

    private fun exact(cp: Int): List<SymbolEntry> {
        val value = scalar(cp) ?: return emptyList()
        val name =
            db().rawQuery("SELECT name FROM chars WHERE cp=?", arrayOf(cp.toString())).use {
                if (it.moveToNext()) it.getString(0) else "Unassigned code point"
            }
        return listOf(SymbolEntry(value, "${code(cp)} · $name"))
    }

    fun unicodePage(query: String, filter: String, offset: Int, count: Int): List<SymbolEntry> {
        val q = query.trim()
        val hex = Regex("(?i)(?:U\\+|0x)([0-9a-f]{1,6})").matchEntire(q)
        val decimal = Regex("(?i)(?:dec(?:imal)?|U#)\\s*(\\d{1,7})").matchEntire(q)
        val alt = Regex("(?i)alt\\s*[+-]?\\s*(\\d{1,8})").matchEntire(q)
        if (hex != null)
            return if (offset == 0) exact(hex.groupValues[1].toInt(16)) else emptyList()
        if (decimal != null)
            return if (offset == 0) exact(decimal.groupValues[1].toInt()) else emptyList()
        val args = mutableListOf<String>()
        val select = "SELECT c.cp,c.name FROM chars c "
        val sql =
            when {
                alt != null -> {
                    val digits = alt.groupValues[1]
                    args += if (digits.length > 1 && digits.startsWith("0")) "win" else "oem"
                    args += digits
                    select + "JOIN alt a ON a.cp=c.cp WHERE a.page=? AND a.num=?"
                }
                q.startsWith("\\") -> {
                    args += q
                    args += q.length.toString()
                    args += q
                    select + "WHERE c.cp IN(SELECT cp FROM tex WHERE cmd=? OR substr(cmd,1,?)=?)"
                }
                q.isNotEmpty() && q.codePointCount(0, q.length) == 1 ->
                    return if (offset == 0) exact(q.codePointAt(0)) else emptyList()
                q.isNotEmpty() -> {
                    val where = StringBuilder("WHERE 1")
                    for (word in
                        q.uppercase(Locale.ROOT).split(Regex("[\\s_-]+")).filter {
                            it.isNotEmpty()
                        }) {
                        where.append(
                            " AND (instr(c.name,?)>0 OR c.block IN(SELECT id FROM blocks WHERE instr(upper(name),?)>0) OR c.cp IN(SELECT cp FROM alias WHERE instr(name,?)>0))"
                        )
                        repeat(3) { args += word }
                    }
                    select + where
                }
                filter == "oem" || filter == "win" -> {
                    args += filter
                    select + "JOIN alt a ON a.cp=c.cp WHERE a.page=?"
                }
                filter.startsWith("block:") -> {
                    args += filter.substring(6)
                    select + "WHERE c.block=(SELECT id FROM blocks WHERE name=?)"
                }
                else -> select
            }
        args += count.toString()
        args += offset.toString()
        val order = if (q.isEmpty() && filter in listOf("oem", "win")) "a.num" else "c.cp"
        return db().rawQuery("$sql ORDER BY $order LIMIT ? OFFSET ?", args.toTypedArray()).use {
            cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val cp = cursor.getInt(0)
                    scalar(cp)?.let { add(SymbolEntry(it, "${code(cp)} · ${cursor.getString(1)}")) }
                }
            }
        }
    }

    fun details(entry: SymbolEntry): String {
        if (entry.text.codePointCount(0, entry.text.length) != 1) return entry.description
        val cp = entry.text.codePointAt(0)
        val lines = mutableListOf(entry.description, "Decimal $cp")
        db()
            .rawQuery("SELECT page,num FROM alt WHERE cp=? ORDER BY page", arrayOf(cp.toString()))
            .use {
                while (it.moveToNext()) lines +=
                    if (it.getString(0) == "win")
                        "CP1252 Alt+${it.getInt(1).toString().padStart(4,'0')}"
                    else "CP437 Alt+${it.getInt(1)}"
            }
        db().rawQuery("SELECT cmd FROM tex WHERE cp=?", arrayOf(cp.toString())).use {
            while (it.moveToNext()) lines += it.getString(0)
        }
        return lines.joinToString("\n")
    }

    override fun close() {
        database?.close()
        database = null
    }

    private fun code(cp: Int) = "U+" + cp.toString(16).uppercase(Locale.ROOT).padStart(4, '0')
}

package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import java.io.Closeable
import java.io.File

/**
 * [ChunkStore] in a SQLite file on the phone (one file per book), so a 20,000-page book is never held
 * in memory. Keyword search uses SQLite's built-in full-text index (FTS4) over the words [Terms] made,
 * so it works the same for English, Urdu, Arabic and Chinese. Not thread-safe: use from one coroutine.
 */
class SqliteChunkStore private constructor(private val db: SQLiteDatabase, writing: Boolean) : ChunkStore, Closeable {

    private val insertChunk: SQLiteStatement? = if (writing) db.compileStatement(INSERT_CHUNK) else null
    private val insertTerms: SQLiteStatement? = if (writing) db.compileStatement(INSERT_TERMS) else null
    private var pending = 0
    private var count = -1
    private var totalTerms = 0L
    private var statsSaved = false

    private val chunkCache = object : LinkedHashMap<Int, Pair<BookChunk, Int>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Pair<BookChunk, Int>>) = size > 4_000
    }
    private val dfCache = HashMap<String, Int>()
    private val countCache = HashMap<String, Int>()
    private var cachedHeadings: List<Pair<String, Int>>? = null

    init {
        if (writing) db.beginTransaction()
        statsSaved = meta(META_STATS) != null
    }

    override val size: Int
        get() {
            if (count < 0) count = db.rawQuery("SELECT COUNT(*) FROM chunks", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            return count
        }

    override val pageCount: Int get() = meta(BookBuilder.META_PAGES)?.toIntOrNull() ?: 0

    override fun get(index: Int): BookChunk? {
        chunkCache[index]?.let { return it.first }
        return db.rawQuery("SELECT page, tlen, text FROM chunks WHERE id = ?", arrayOf(index.toString())).use { c ->
            if (!c.moveToFirst()) null
            else BookChunk(index, c.getInt(0), c.getString(2)).also { chunkCache[index] = it to c.getInt(1) }
        }
    }

    override fun range(from: Int, toExclusive: Int): List<BookChunk> {
        val out = ArrayList<BookChunk>()
        db.rawQuery(
            "SELECT id, page, tlen, text FROM chunks WHERE id >= ? AND id < ? ORDER BY id",
            arrayOf(from.toString(), toExclusive.toString()),
        ).use { c ->
            while (c.moveToNext()) out.add(BookChunk(c.getInt(0), c.getInt(1), c.getString(3)))
        }
        return out
    }

    override fun chunksWith(term: String, limit: Int): IntArray {
        val out = ArrayList<Int>()
        db.rawQuery("SELECT docid FROM fts WHERE terms MATCH ? LIMIT $limit", arrayOf(quote(term))).use { c ->
            while (c.moveToNext()) out.add(c.getInt(0))
        }
        return out.toIntArray()
    }

    override fun docFreq(term: String): Int = dfCache.getOrPut(term) {
        stat(term, "df") ?: if (statsSaved) {
            // Not in the saved statistics: a rare word (very big books forget words seen once).
            if (chunksWith(term, 1).isEmpty()) 0 else 1
        } else {
            db.rawQuery("SELECT COUNT(*) FROM fts WHERE terms MATCH ?", arrayOf(quote(term))).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        }
    }

    override fun bookCount(term: String): Int = countCache.getOrPut(term) { stat(term, "cnt") ?: 1 }

    /** A saved word statistic ([column] is "df" or "cnt"), or null when the word is not in the saved statistics. */
    private fun stat(term: String, column: String): Int? =
        db.rawQuery("SELECT $column FROM stats WHERE term = ?", arrayOf(term)).use { if (it.moveToFirst()) it.getInt(0) else null }

    override fun termLength(index: Int): Int {
        chunkCache[index]?.let { return it.second }
        get(index)
        return chunkCache[index]?.second ?: 0
    }

    override val averageTermLength: Double
        get() = meta(META_AVG)?.toDoubleOrNull()
            ?: db.rawQuery("SELECT AVG(tlen) FROM chunks", null).use { if (it.moveToFirst()) it.getDouble(0) else 1.0 }.coerceAtLeast(1.0)

    override val headings: List<Pair<String, Int>>
        get() = cachedHeadings ?: ArrayList<Pair<String, Int>>().also { list ->
            db.rawQuery("SELECT text, chunk FROM headings ORDER BY rowid", null).use { c ->
                while (c.moveToNext()) list.add(c.getString(0) to c.getInt(1))
            }
            cachedHeadings = list
        }

    override fun meta(key: String): String? =
        db.rawQuery("SELECT value FROM meta WHERE \"key\" = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    // ---- writing ----

    override fun addChunk(chunk: BookChunk, distinctTerms: Collection<String>, termLength: Int) {
        val ins = insertChunk ?: error("store opened read-only")
        ins.bindLong(1, chunk.index.toLong()); ins.bindLong(2, chunk.page.toLong())
        ins.bindLong(3, termLength.toLong()); ins.bindString(4, chunk.text)
        ins.executeInsert(); ins.clearBindings()
        val terms = insertTerms!!
        terms.bindLong(1, chunk.index.toLong()); terms.bindString(2, distinctTerms.joinToString(" "))
        terms.executeInsert(); terms.clearBindings()
        count = maxOf(count, 0) + 1
        totalTerms += termLength
        if (++pending >= BATCH) commit()
    }

    override fun addHeading(text: String, chunkIndex: Int) {
        db.execSQL("INSERT INTO headings(chunk, text) VALUES(?, ?)", arrayOf<Any>(chunkIndex, text))
        cachedHeadings = null
    }

    override fun putTermStats(stats: Map<String, IntArray>) {
        val st = db.compileStatement("INSERT OR REPLACE INTO stats(term, df, cnt) VALUES(?, ?, ?)")
        var n = 0
        for ((term, v) in stats) {
            st.bindString(1, term); st.bindLong(2, v[0].toLong()); st.bindLong(3, v[1].toLong())
            st.executeInsert(); st.clearBindings()
            if (++n % BATCH == 0) commit()
        }
        st.close()
        putMeta(META_AVG, (if (count > 0) totalTerms.toDouble() / count else 1.0).toString())
        putMeta(META_STATS, "1")
        statsSaved = true
        dfCache.clear(); countCache.clear()
        commit()
    }

    override fun putMeta(key: String, value: String) {
        db.execSQL("INSERT OR REPLACE INTO meta(\"key\", value) VALUES(?, ?)", arrayOf<Any>(key, value))
    }

    /** Saves what was written so far (writing happens in batches inside transactions). */
    private fun commit() {
        if (!db.inTransaction()) return
        db.setTransactionSuccessful()
        db.endTransaction()
        db.beginTransaction()
        pending = 0
    }

    override fun close() {
        if (db.inTransaction()) {
            db.setTransactionSuccessful()
            db.endTransaction()
        }
        insertChunk?.close(); insertTerms?.close()
        db.close()
    }

    companion object {
        private const val BATCH = 500
        private const val META_AVG = "avg_terms"
        private const val META_STATS = "stats_saved"
        private const val INSERT_CHUNK = "INSERT INTO chunks(id, page, tlen, text) VALUES(?, ?, ?, ?)"
        private const val INSERT_TERMS = "INSERT INTO fts(docid, terms) VALUES(?, ?)"

        /** A new, empty book file (an old one with the same name is replaced). */
        fun create(file: File): SqliteChunkStore {
            file.parentFile?.mkdirs()
            SQLiteDatabase.deleteDatabase(file)
            val db = SQLiteDatabase.openOrCreateDatabase(file, null)
            db.execSQL("CREATE TABLE chunks(id INTEGER PRIMARY KEY, page INTEGER NOT NULL, tlen INTEGER NOT NULL, text TEXT NOT NULL)")
            // "simple" tokenizer: splits on spaces, keeps every non-ASCII letter, so the words made by Terms are kept as they are.
            // Android Studio's SQL check doesn't know FTS4 options like tokenize=; SQLite does.
            // language=TEXT
            val createFts = "CREATE VIRTUAL TABLE fts USING fts4(terms, tokenize=simple)"
            db.execSQL(createFts)
            db.execSQL("CREATE TABLE stats(term TEXT PRIMARY KEY, df INTEGER NOT NULL, cnt INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE headings(chunk INTEGER NOT NULL, text TEXT NOT NULL)")
            db.execSQL("CREATE TABLE meta(\"key\" TEXT PRIMARY KEY, value TEXT NOT NULL)")
            return SqliteChunkStore(db, writing = true)
        }

        /** An existing book file, or null when it is missing or damaged. */
        fun open(file: File): SqliteChunkStore? = runCatching {
            if (!file.exists()) return null
            SqliteChunkStore(SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY), writing = false)
        }.getOrNull()

        private fun quote(term: String) = "\"" + term.replace("\"", "") + "\""
    }
}

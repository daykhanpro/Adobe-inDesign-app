package com.partsez.kitapchy.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import android.util.Base64
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class Chapter(val title: String, val text: String)

/** Layout settings; 0 or empty means "as the chosen style and page size". Lengths are in mm. */
data class Design(
    val width: Int = 0, val height: Int = 0,
    val inner: Int = 0, val outer: Int = 0, val top: Int = 0, val bottom: Int = 0,
    val columns: Int = 1, val font: String = "", val fontSize: Int = 0, val headingSize: Int = 18,
    val spacing: Int = 0, val indent: Int = 0, val align: Int = 0,
    val headerLeft: String = "", val headerRight: String = "", val footer: String = "",
    val hyphens: Boolean = false, val widows: Boolean = true
)
/** A free object on a page. Position and size are fractions of the page; list order is layer order. */
data class Frame(
    val page: Int, val type: String, val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String = "", val image: String = "", val color: Int = 0xFF14213D.toInt(),
    val textSize: Int = 14, val filled: Boolean = true, val behind: Boolean = false, val all: Boolean = false
) {
    /** Is the frame seen on this page? */
    fun on(index: Int) = all || page == index
}

data class Book(val id: Long, val title: String, val author: String, val chapters: List<Chapter> = emptyList(),
    val style: Int = 0, val cover: Int = (id % 4).toInt(), val toc: Boolean = true,
    val size: Int = 0, val header: Boolean = true, val coverImage: String = "",
    val year: String = "", val publisher: String = "", val rights: String = "", val dedication: String = "",
    val design: Design = Design(), val frames: List<Frame> = emptyList())

class BookStore(context: Context) {
    private companion object {
        const val DELAY_MS = 800L
        val io = Executors.newSingleThreadScheduledExecutor()
        val lock = Any()
        @Volatile var cache: List<Book>? = null
        // Guarded by lock: what still has to reach the disk.
        val dirty = mutableSetOf<Long>()
        val removed = mutableSetOf<Long>()
        var pending = false
        // Ids whose files exist but could not be read. They stay in the order file.
        @Volatile var broken: List<String> = emptyList()
        var warned = false
        // The last deleted book and its place, until the user dismisses it.
        var trash: Pair<Int, Book>? = null
    }
    private val app = context.applicationContext
    private val dir = File(context.filesDir, "books").apply { mkdirs() }
    private val order = File(dir, "order")

    private val prefs = context.getSharedPreferences("kitaplar", Context.MODE_PRIVATE)

    fun load(): List<Book> = synchronized(lock) { cache ?: read().also { cache = it } }

    private fun toast(message: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
    }

    /** AtomicFile may have left only its backup or new file behind. */
    private fun exists(file: File) =
        listOf("", ".bak", ".new").any { File(file.path + it).exists() }

    private fun read(): List<Book> {
        // order.bak remains if the app died while AtomicFile was writing.
        if (!order.exists() && !File(dir, "order.bak").exists()) return migrate()
        val failed = mutableListOf<String>()
        val ids = String(AtomicFile(order).readFully()).lines().filter { it.isNotBlank() }.distinct()
        val books = ids.mapNotNull { id ->
            val file = File(dir, "$id.json")
            runCatching { fromJson(JSONObject(String(AtomicFile(file).readFully()))) }
                .onFailure { if (exists(file)) failed += id }.getOrNull()
        }
        broken = failed
        if (failed.isNotEmpty()) toast("${failed.size} kitap okalmady. Faýly pozulmady.")
        // Delete unused pictures, but never when a book could not be read.
        if (failed.isEmpty()) {
            val used = books.flatMap { pictures(it) }.toSet()
            Images.dir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
        }
        return books
    }

    /** Moves books saved by older versions; the old copy goes only after every file is written. */
    private fun migrate(): List<Book> {
        val array = JSONArray(prefs.getString("list", "[]"))
        val books = List(array.length()) { fromJson(array.getJSONObject(it)) }
        if (books.all { write(File(dir, "${it.id}.json"), toJson(it).toString()) } &&
            write(order, books.joinToString("\n") { it.id.toString() })
        ) prefs.edit().remove("list").apply()
        else {
            // Try again with the next save.
            dirty += books.map { it.id }
            toast("Kitaplar saklanmady! Telefonda boş ýer barmy?")
        }
        return books
    }

    private fun write(file: File, text: String): Boolean {
        val atomic = AtomicFile(file)
        return runCatching {
            val out = atomic.startWrite()
            try {
                out.write(text.toByteArray())
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }.isSuccess
    }

    private fun pictures(book: Book) = book.chapters.flatMap { it.text.lines() }
        .mapNotNull { Images.marker.find(it.trim())?.groupValues?.get(1) } + book.coverImage + book.frames.map { it.image }.filter { it.isNotEmpty() }

    val deleted: Book? get() = trash?.second

    fun delete(id: Long) {
        val books = load()
        val at = books.indexOfFirst { it.id == id }
        if (at < 0) return
        trash = at to books[at]
        save(books.filter { it.id != id })
    }

    fun undoDelete() {
        val (at, book) = trash ?: return
        trash = null
        val books = load()
        save(books.toMutableList().apply { add(at.coerceAtMost(size), book) })
    }

    fun forgetDeleted() { trash = null }

    fun update(book: Book) = save(load().map { if (it.id == book.id) book else it })

    /** Remembers what changed; typing is written at most once per DELAY_MS. */
    fun save(books: List<Book>) {
        synchronized(lock) {
            val old = load()
            val before = old.associateBy { it.id }
            val ids = books.map { it.id }
            cache = books
            dirty += books.filter { before[it.id] !== it }.map { it.id }
            removed += before.keys - ids.toSet()
            removed -= ids.toSet()
            if (old.map { it.id } != ids) {
                // A book was added or deleted: write now.
                io.execute(Runnable { flush() })
            } else if (!pending) {
                pending = true
                io.schedule(Runnable { flush() }, DELAY_MS, TimeUnit.MILLISECONDS)
            }
        }
    }

    /** Writes everything that is still waiting; called when the app leaves the screen. */
    fun sync() {
        runCatching { io.submit(Runnable { flush() }).get(3, TimeUnit.SECONDS) }
    }

    /** Runs only on the io thread. */
    private fun flush() {
        val (books, changed, gone) = synchronized(lock) {
            pending = false
            val all = cache ?: return
            val step = Triple(all, all.filter { it.id in dirty }, removed.toList())
            dirty.clear()
            removed.clear()
            step
        }
        val failed = changed.filterNot {
            runCatching { write(File(dir, "${it.id}.json"), toJson(it).toString()) }.getOrDefault(false)
        }
        val ordered = write(order, (books.map { it.id.toString() } + broken).joinToString("\n"))
        if (ordered) gone.forEach { AtomicFile(File(dir, "$it.json")).delete() }
        synchronized(lock) {
            dirty += failed.map { it.id }
            if (!ordered) removed += gone
        }
        val ok = failed.isEmpty() && ordered
        if (!ok && !warned) toast("Kitap saklanmady! Telefonda boş ýer barmy?")
        warned = !ok
    }

    fun backup(book: Book): String {
        val images = JSONObject()
        pictures(book).distinct().forEach { n ->
            Images.file(n)?.let { images.put(n, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) }
        }
        val out = toJson(book).put("format", "kitapchy").put("images", images)
        Fonts.file(book.design.font)?.let { out.put("fontData", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) }
        return out.toString(2)
    }

    /** Adds the book from a backup file; never overwrites an existing one. */
    fun restore(json: String) {
        val o = JSONObject(json)
        require(o.optString("format") == "kitapchy")
        var book = fromJson(o)
        o.optJSONObject("images")?.let { images ->
            images.keys().forEach { n ->
                if (Images.name.matches(n)) {
                    File(Images.dir, n).writeBytes(Base64.decode(images.getString(n), Base64.DEFAULT))
                }
            }
        }
        val font = book.design.font
        if (Fonts.name.matches(font) && o.has("fontData")) {
            File(Fonts.dir, font).writeBytes(Base64.decode(o.getString("fontData"), Base64.DEFAULT))
        }
        val books = load()
        if (books.any { it.id == book.id } || book.id.toString() in broken) book = book.copy(id = System.currentTimeMillis())
        save(books + book)
    }

    private fun toJson(book: Book): JSONObject {
        val chapters = JSONArray()
        book.chapters.forEach { chapters.put(JSONObject().put("title", it.title).put("text", it.text)) }
        return JSONObject().put("id", book.id).put("title", book.title).put("author", book.author)
            .put("chapters", chapters).put("style", book.style).put("cover", book.cover).put("toc", book.toc).put("size", book.size).put("header", book.header)
            .put("coverImage", book.coverImage).put("year", book.year).put("publisher", book.publisher)
            .put("rights", book.rights).put("dedication", book.dedication)
            .put("frames", JSONArray().also { out ->
                book.frames.forEach {
                    out.put(JSONObject().put("page", it.page).put("type", it.type).put("x", it.x.toDouble())
                        .put("y", it.y.toDouble()).put("w", it.w.toDouble()).put("h", it.h.toDouble())
                        .put("text", it.text).put("image", it.image).put("color", it.color)
                        .put("textSize", it.textSize).put("filled", it.filled).put("behind", it.behind).put("all", it.all))
                }
            })
            .put("design", with(book.design) {
                JSONObject().put("width", width).put("height", height).put("inner", inner).put("outer", outer)
                    .put("top", top).put("bottom", bottom).put("columns", columns).put("font", font)
                    .put("fontSize", fontSize).put("headingSize", headingSize).put("spacing", spacing)
                    .put("indent", indent).put("align", align).put("headerLeft", headerLeft)
                    .put("headerRight", headerRight).put("footer", footer).put("hyphens", hyphens).put("widows", widows)
            })
    }

    private fun design(o: JSONObject?): Design = if (o == null) Design() else Design(
        o.optInt("width"), o.optInt("height"), o.optInt("inner"), o.optInt("outer"), o.optInt("top"),
        o.optInt("bottom"), o.optInt("columns", 1), o.optString("font"), o.optInt("fontSize"),
        o.optInt("headingSize", 18), o.optInt("spacing"), o.optInt("indent"), o.optInt("align"),
        o.optString("headerLeft"), o.optString("headerRight"), o.optString("footer"),
        o.optBoolean("hyphens"), o.optBoolean("widows", true))

    private fun frames(a: JSONArray?): List<Frame> = List(a?.length() ?: 0) {
        val f = a!!.getJSONObject(it)
        fun n(key: String) = f.getDouble(key).toFloat()
        Frame(f.getInt("page"), f.getString("type"), n("x"), n("y"), n("w"), n("h"), f.optString("text"),
            f.optString("image"), f.getInt("color"), f.optInt("textSize", 14), f.optBoolean("filled", true),
            f.optBoolean("behind"), f.optBoolean("all"))
    }

    private fun fromJson(o: JSONObject): Book {
        val c = o.optJSONArray("chapters") ?: JSONArray()
        val chapters = List(c.length()) {
            val x = c.getJSONObject(it)
            Chapter(x.getString("title"), x.getString("text"))
        }
        val id = o.getLong("id")
        return Book(id, o.getString("title"), o.getString("author"), chapters,
            o.optInt("style", 0), o.optInt("cover", (id % 4).toInt()), o.optBoolean("toc", true),
            o.optInt("size", 0), o.optBoolean("header", true), o.optString("coverImage"),
            o.optString("year"), o.optString("publisher"), o.optString("rights"), o.optString("dedication"),
            design(o.optJSONObject("design")), frames(o.optJSONArray("frames")))
    }
}

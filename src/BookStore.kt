package com.partsez.kitapchy.data

import android.content.Context
import android.util.AtomicFile
import java.util.concurrent.Executors
import android.util.Base64
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class Chapter(val title: String, val text: String)
data class Book(val id: Long, val title: String, val author: String, val chapters: List<Chapter> = emptyList(),
    val style: Int = 0, val cover: Int = (id % 4).toInt(), val toc: Boolean = true,
    val size: Int = 0, val header: Boolean = true, val coverImage: String = "",
    val year: String = "", val publisher: String = "", val rights: String = "", val dedication: String = "")

class BookStore(context: Context) {
    private companion object {
        val io = Executors.newSingleThreadExecutor()
        var cache: List<Book>? = null
    }
    private val dir = File(context.filesDir, "books").apply { mkdirs() }
    private val order = File(dir, "order")

    private val prefs = context.getSharedPreferences("kitaplar", Context.MODE_PRIVATE)

    fun load(): List<Book> = cache ?: read().also { cache = it }

    private fun read(): List<Book> {
        // order.bak remains if the app died while AtomicFile was writing.
        if (!order.exists() && !File(dir, "order.bak").exists()) return migrate()
        var complete = true
        val books = String(AtomicFile(order).readFully()).lines().filter { it.isNotBlank() }.mapNotNull { id ->
            runCatching { fromJson(JSONObject(String(AtomicFile(File(dir, "$id.json")).readFully()))) }
                .onFailure { complete = false }.getOrNull()
        }
        // Delete unused pictures, but never when a book could not be read.
        if (complete) {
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
        .mapNotNull { Images.marker.find(it.trim())?.groupValues?.get(1) } + book.coverImage

    fun update(book: Book) = save(load().map { if (it.id == book.id) book else it })

    /** Writes only the books that changed, off the main thread. */
    fun save(books: List<Book>) {
        val old = load().associateBy { it.id }
        cache = books
        val changed = books.filter { old[it.id] !== it }
        val removed = old.keys - books.map { it.id }.toSet()
        io.execute {
            changed.forEach { write(File(dir, "${it.id}.json"), toJson(it).toString()) }
            write(order, books.joinToString("\n") { it.id.toString() })
            removed.forEach { AtomicFile(File(dir, "$it.json")).delete() }
        }
    }

    fun backup(book: Book): String {
        val images = JSONObject()
        pictures(book).distinct().forEach { n ->
            Images.file(n)?.let { images.put(n, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) }
        }
        return toJson(book).put("format", "kitapchy").put("images", images).toString(2)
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
        val books = load()
        if (books.any { it.id == book.id }) book = book.copy(id = System.currentTimeMillis())
        save(books + book)
    }

    private fun toJson(book: Book): JSONObject {
        val chapters = JSONArray()
        book.chapters.forEach { chapters.put(JSONObject().put("title", it.title).put("text", it.text)) }
        return JSONObject().put("id", book.id).put("title", book.title).put("author", book.author)
            .put("chapters", chapters).put("style", book.style).put("cover", book.cover).put("toc", book.toc).put("size", book.size).put("header", book.header)
            .put("coverImage", book.coverImage).put("year", book.year).put("publisher", book.publisher)
            .put("rights", book.rights).put("dedication", book.dedication)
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
            o.optString("year"), o.optString("publisher"), o.optString("rights"), o.optString("dedication"))
    }
}

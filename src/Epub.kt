package com.partsez.kitapchy.engine

import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.Images
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Epub {
    private val inline = Regex("(\\*\\*\\*|\\*\\*|\\*)(?=\\S)(.+?)(?<=\\S)\\1")

    private fun esc(s: String) = s.filter { it >= ' ' || it == '\t' || it == '\n' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun rich(s: String): String = inline.replace(s) {
        val inner = rich(it.groupValues[2])
        when (it.groupValues[1].length) {
            3 -> "<b><i>$inner</i></b>"
            2 -> "<b>$inner</b>"
            else -> "<i>$inner</i>"
        }
    }

    private fun page(title: String, body: String) =
        """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="tk"><head><title>${esc(title)}</title>
<style>h1,.c{text-align:center}.v{margin:0 0 0 2em}p{margin:0 0 .5em}img{max-width:100%}</style></head><body>$body</body></html>"""

    fun export(book: Book, out: OutputStream) {
        val zip = ZipOutputStream(out)
        fun put(name: String, data: ByteArray) {
            zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
        }
        fun put(name: String, text: String) = put(name, text.toByteArray())

        // mimetype must be first and uncompressed.
        val mime = "application/epub+zip".toByteArray()
        zip.putNextEntry(ZipEntry("mimetype").apply {
            method = ZipEntry.STORED
            size = mime.size.toLong()
            crc = CRC32().apply { update(mime) }.value
        })
        zip.write(mime); zip.closeEntry()
        put("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")

        val manifest = StringBuilder()
        val spine = StringBuilder()
        val toc = StringBuilder()
        val images = linkedMapOf<String, File>()
        fun add(id: String, title: String, body: String) {
            put("OEBPS/$id.xhtml", page(title, body))
            manifest.append("""<item id="$id" href="$id.xhtml" media-type="application/xhtml+xml"/>""")
            spine.append("""<itemref idref="$id"/>""")
        }

        Images.file(book.coverImage)?.let {
            images[it.name] = it
            add("cover", book.title, """<p class="c"><img src="${it.name}" alt=""/></p>""")
        }
        val front = listOf(book.publisher, book.year, if (book.rights.isBlank()) "" else "© ${book.rights}")
            .filter { it.isNotBlank() }.joinToString("") { "<p>${esc(it)}</p>" }
        add("title", book.title, "<h1>${esc(book.title)}</h1><p class=\"c\">${esc(book.author)}</p>$front")
        if (book.dedication.isNotBlank())
            add("dedication", book.title, "<p class=\"c\"><i>${esc(book.dedication).replace("\n", "<br/>")}</i></p>")

        book.chapters.forEachIndexed { i, c ->
            val name = c.title.ifBlank { "Atsyz bap" }
            val body = StringBuilder("<h1>${esc(name)}</h1>")
            val notes = mutableListOf<String>()
            // Escaped text with bold, italic and footnote links.
            fun inner(s: String) = Marks.note.replace(rich(esc(s))) {
                notes += it.groupValues[1]
                "<sup><a epub:type=\"noteref\" href=\"#n${notes.size}\">${notes.size}</a></sup>"
            }
            var table = false
            c.text.trim().lines().forEach { raw ->
                val line = raw.trimEnd()
                val cells = Marks.cells(line)
                if (cells == null && table) { body.append("</table>"); table = false }
                if (cells != null) {
                    val tag = if (table) "td" else "th"
                    if (!table) { body.append("<table border=\"1\" style=\"border-collapse:collapse;width:100%\">"); table = true }
                    body.append("<tr>" + cells.joinToString("") { "<$tag>${inner(it)}</$tag>" } + "</tr>")
                    return@forEach
                }
                val pic = Images.parse(line)
                val picture = pic?.let { Images.file(it.name) }
                body.append(when {
                    pic != null && picture != null -> {
                        images[picture.name] = picture
                        val side = when (pic.align) { "l" -> "left"; "r" -> "right"; else -> "center" }
                        val caption = if (pic.caption.isBlank()) "" else "<br/><small><i>${esc(pic.caption)}</i></small>"
                        val place = if (pic.floats) "float:$side;width:${pic.width}%;margin:0 .5em" else "text-align:$side"
                        val size = if (pic.floats) 100 else pic.width
                        "<div style=\"$place\"><img src=\"${picture.name}\" style=\"width:$size%\" alt=\"\"/>$caption</div>"
                    }
                    line.isBlank() || line.trim() == ">" -> "<p><br/></p>"
                    line.startsWith("## ") -> "<h2>${inner(line.drop(3))}</h2>"
                    line.startsWith(">") -> "<p class=\"v\">${inner(line.drop(1).removePrefix(" "))}</p>"
                    else -> "<p>${inner(line)}</p>"
                })
            }
            if (table) body.append("</table>")
            notes.forEachIndexed { n, note ->
                body.append("<aside epub:type=\"footnote\" id=\"n${n + 1}\"><p>${n + 1}. ${esc(note)}</p></aside>")
            }
            add("c$i", name, body.toString())
            toc.append("""<li><a href="c$i.xhtml">${esc(name)}</a></li>""")
        }
        if (book.chapters.isEmpty()) toc.append("""<li><a href="title.xhtml">${esc(book.title)}</a></li>""")

        put("OEBPS/nav.xhtml", page("Mazmuny", """<nav epub:type="toc"><h1>Mazmuny</h1><ol>$toc</ol></nav>"""))
        images.entries.forEachIndexed { i, (name, file) ->
            put("OEBPS/$name", file.readBytes())
            val cover = if (name == book.coverImage) " properties=\"cover-image\"" else ""
            manifest.append("""<item id="img$i" href="$name" media-type="image/jpeg"$cover/>""")
        }
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        put("OEBPS/book.opf", """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="id">kitapchy-${book.id}</dc:identifier><dc:title>${esc(book.title)}</dc:title><dc:creator>${esc(book.author)}</dc:creator><dc:language>tk</dc:language><meta property="dcterms:modified">$now</meta></metadata>
<manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>$manifest</manifest><spine>$spine</spine></package>""")
        zip.finish()
    }
}

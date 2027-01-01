package com.partsez.kitapchy.engine

import android.graphics.Canvas
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.StyleSpan
import androidx.compose.ui.graphics.toArgb
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.Images
import com.partsez.kitapchy.ui.theme.Covers
import java.io.File
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val BLEED = 9
private const val SHEET_MM = 0.1f
private const val PT_PER_MM = 72f / 25.4f

data class PageSize(
    val name: String, val w: Int, val h: Int,
    val inner: Float, val outer: Float, val top: Float, val bottom: Float
) {
    val textW get() = (w - inner - outer).toInt()
}

val PageSizes = listOf(
    PageSize("A5", 420, 595, 56f, 40f, 56f, 64f),
    PageSize("A6", 298, 420, 40f, 28f, 40f, 48f),
    PageSize("B5", 499, 709, 64f, 48f, 64f, 72f)
)

data class BookStyle(
    val name: String, val family: Typeface, val size: Float,
    val spacing: Float, val justify: Boolean
)

val Styles = listOf(
    BookStyle("Klassyk", Typeface.SERIF, 11.5f, 3f, true),
    BookStyle("H\u00e4zirki zaman", Typeface.SANS_SERIF, 11f, 4f, false),
    BookStyle("Uly harply", Typeface.SERIF, 14f, 5f, false)
)

data class Report(
    val size: String, val pages: Int, val blank: Int, val spineMm: Float, val issues: List<String>
)

private typealias Op = Canvas.(Float) -> Unit

private class Sheet(val number: Boolean = true) {
    val ops = mutableListOf<Op>()
}

object PdfExporter {
    private val inline = Regex("(\\*\\*\\*|\\*\\*|\\*)(?=\\S)(.+?)(?<=\\S)\\1")

    private fun paint(size: Float, bold: Boolean = false, family: Typeface = Typeface.SERIF) =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun layout(
        text: CharSequence, paint: TextPaint, width: Int, center: Boolean = false,
        spacing: Float = 3f, justify: Boolean = false
    ) = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(spacing, 1f)
        .setJustificationMode(
            if (justify) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE
        )
        .build()

    /** Turns **bold**, *italic* and ***both*** into real spans. */
    private fun rich(text: String): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        var last = 0
        inline.findAll(text).forEach { m ->
            out.append(text.substring(last, m.range.first))
            val start = out.length
            out.append(rich(m.groupValues[2]))
            val kind = when (m.groupValues[1].length) {
                3 -> Typeface.BOLD_ITALIC
                2 -> Typeface.BOLD
                else -> Typeface.ITALIC
            }
            out.setSpan(StyleSpan(kind), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            last = m.range.last + 1
        }
        out.append(text.substring(last))
        return out
    }

    private fun Canvas.draw(l: StaticLayout, x: Float, y: Float) {
        save()
        translate(x, y)
        l.draw(this)
        restore()
    }

    private fun Canvas.image(file: File, area: RectF) {
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return
        drawBitmap(bitmap, null, area, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun style(book: Book) = Styles[book.style.coerceIn(Styles.indices)]
    private fun size(book: Book) = PageSizes[book.size.coerceIn(PageSizes.indices)]

    private fun heading(title: String, style: BookStyle, width: Int) =
        layout(title, paint(18f, true, style.family), width, true)

    private fun chapterPages(book: Book, index: Int): List<Sheet> {
        val style = style(book)
        val page = size(book)
        val chapter = book.chapters[index]
        val bottom = page.h - page.bottom
        val body = paint(style.size, family = style.family)
        val sheets = mutableListOf(Sheet())
        var y = page.top
        var used = false

        fun newSheet() {
            sheets += Sheet()
            if (book.header) {
                val small = paint(8.5f, family = style.family)
                val title = TextUtils.ellipsize(
                    book.title, small, page.textW.toFloat(), TextUtils.TruncateAt.END
                ).toString()
                sheets.last().ops.add { x ->
                    drawText(title, x + (page.textW - small.measureText(title)) / 2, page.top - 20f, small)
                }
            }
            y = page.top
            used = false
        }

        fun text(l: StaticLayout, indent: Float, keep: Boolean) {
            if (keep && used && y + l.height + 3 * style.size > bottom) newSheet()
            var line = 0
            while (line < l.lineCount) {
                val start = l.getLineTop(line)
                var end = line
                while (end < l.lineCount && l.getLineBottom(end) - start <= bottom - y) end++
                if (end == line) {
                    if (used) { newSheet(); continue }
                    end = line + 1
                }
                val height = l.getLineBottom(end - 1) - start
                val at = y
                sheets.last().ops.add { x ->
                    save()
                    translate(x + indent, at - start)
                    clipRect(0, start, l.width, start + height)
                    l.draw(this)
                    restore()
                }
                y += height
                used = true
                line = end
                if (line < l.lineCount) newSheet()
            }
        }

        val head = heading(chapter.title, style, page.textW)
        sheets.last().ops.add { x -> draw(head, x, page.top + 24f) }
        y += head.height + 60f
        used = true

        chapter.text.trim().lines().forEach { raw ->
            val line = raw.trimEnd()
            val picture = Images.marker.find(line.trim())?.let { Images.file(it.groupValues[1]) }
            when {
                picture != null -> {
                    val (w, h) = Images.size(picture)
                    val scale = minOf(page.textW.toFloat() / w, (bottom - page.top) / h)
                    val width = w * scale
                    val height = h * scale
                    if (used && y + height + 8 > bottom) newSheet()
                    val at = y + 4
                    sheets.last().ops.add { x ->
                        val left = x + (page.textW - width) / 2
                        image(picture, RectF(left, at, left + width, at + height))
                    }
                    y += height + 8
                    used = true
                }
                line.isBlank() || line.trim() == ">" -> if (used) y += style.size + style.spacing
                line.startsWith("## ") -> {
                    if (used) y += 8f
                    val sub = paint(style.size + 2.5f, true, style.family)
                    text(layout(rich(line.drop(3)), sub, page.textW), 0f, true)
                    y += 4f
                }
                line.startsWith(">") -> {
                    val indent = page.textW / 8
                    val verse = line.drop(1).removePrefix(" ")
                    text(layout(rich(verse), body, page.textW - indent, spacing = style.spacing), indent.toFloat(), false)
                }
                else -> text(
                    layout(rich(line), body, page.textW, spacing = style.spacing, justify = style.justify), 0f, false
                )
            }
        }
        return sheets
    }

    private fun plan(book: Book): List<Sheet> {
        val style = style(book)
        val page = size(book)
        val width = page.textW
        val sheets = mutableListOf<Sheet>()

        val title = layout(book.title, paint(28f, true, style.family), width, true)
        val author = layout(book.author, paint(14f, family = style.family), width, true)
        sheets += Sheet(false).also {
            it.ops.add { x ->
                draw(title, x, page.h * 0.3f)
                draw(author, x, page.h * 0.3f + 30f + title.height)
            }
        }

        val imprint = listOf(
            book.publisher,
            book.year,
            if (book.rights.isBlank()) "" else "\u00a9 ${book.rights}"
        ).filter { it.isNotBlank() }.joinToString("\n")
        // The dedication must start on a right-hand page.
        if (imprint.isNotEmpty() || book.dedication.isNotBlank()) {
            val l = layout(imprint, paint(9.5f, family = style.family), width)
            sheets += Sheet(false).also {
                if (imprint.isNotEmpty()) it.ops.add { x -> draw(l, x, page.h - page.bottom - l.height) }
            }
        }
        if (book.dedication.isNotBlank()) {
            val italic = paint(style.size, family = style.family).apply {
                typeface = Typeface.create(style.family, Typeface.ITALIC)
            }
            val l = layout(book.dedication, italic, width, true)
            sheets += Sheet(false).also { it.ops.add { x -> draw(l, x, page.h * 0.3f) } }
        }

        val chapters = book.chapters.indices.map { chapterPages(book, it) }
        val rows = maxOf(1, ((page.h - page.top - page.bottom - 70f) / 22f).toInt())
        val tocPages = if (book.toc) (chapters.size + rows - 1) / rows else 0
        var start = sheets.size + tocPages + 1
        val starts = chapters.map { list -> start.also { start += list.size } }

        if (tocPages > 0) {
            val row = paint(11.5f, family = style.family)
            book.chapters.indices.chunked(rows).forEach { chunk ->
                val head = heading("Mazmuny", style, width)
                sheets += Sheet().also {
                    it.ops.add { x ->
                        draw(head, x, page.top)
                        var y = page.top + 70f
                        chunk.forEach { i ->
                            val num = starts[i].toString()
                            val name = book.chapters[i].title.ifBlank { "Atsyz bap" }
                            val short = TextUtils.ellipsize(name, row, width - 40f, TextUtils.TruncateAt.END)
                            drawText(short.toString(), x, y, row)
                            drawText(num, x + width - row.measureText(num), y, row)
                            y += 22f
                        }
                    }
                }
            }
        }
        chapters.forEach { sheets += it }
        return sheets
    }

    /** Booklet printing needs a multiple of 4. */
    private fun rounded(pages: Int) = (pages + 3) / 4 * 4

    fun export(book: Book, out: OutputStream) {
        val page = size(book)
        val sheets = plan(book)
        val number = paint(9f, family = style(book).family)
        val doc = PdfDocument()
        try {
            for (i in 0 until rounded(sheets.size)) {
                val p = doc.startPage(PdfDocument.PageInfo.Builder(page.w, page.h, i + 1).create())
                val x = if (i % 2 == 0) page.inner else page.outer
                val sheet = sheets.getOrNull(i)
                sheet?.ops?.forEach { op -> p.canvas.op(x) }
                if (sheet?.number == true) {
                    val s = (i + 1).toString()
                    p.canvas.drawText(s, x + (page.textW - number.measureText(s)) / 2, page.h - page.bottom / 2, number)
                }
                doc.finishPage(p)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private fun spineMm(pages: Int) = ceil(pages / 2f) * SHEET_MM

    /** Full wrap: back + spine + front, with 3 mm bleed. */
    fun exportCover(book: Book, out: OutputStream) {
        val style = style(book)
        val page = size(book)
        val spine = (spineMm(rounded(plan(book).size)) * PT_PER_MM).roundToInt().coerceAtLeast(1)
        val width = page.w * 2 + spine + BLEED * 2
        val height = page.h + BLEED * 2
        val front = (BLEED + page.w + spine).toFloat()
        val doc = PdfDocument()
        try {
            val p = doc.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
            val c = p.canvas
            c.drawColor(Covers[book.cover.coerceIn(Covers.indices)].toArgb())

            fun white(size: Float, bold: Boolean = false) =
                paint(size, bold, style.family).apply { color = android.graphics.Color.WHITE }

            val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                this.style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            c.drawRect(front + 24, BLEED + 24f, front + page.w - 24, BLEED + page.h - 24f, frame)

            val inner = page.w - 88
            val scale = page.w / 420f
            var titleSize = 34f * scale
            var title = layout(book.title, white(titleSize, true), inner, true)
            while (title.height > page.h * 0.55f && titleSize > 8f) {
                titleSize -= 1f
                title = layout(book.title, white(titleSize, true), inner, true)
            }
            val author = layout(book.author, white(16f * scale), inner, true)
            val titleY = BLEED + page.h * 0.12f
            val authorY = BLEED + page.h * 0.84f
            c.draw(title, front + 44, titleY)
            c.draw(author, front + 44, authorY)
            c.draw(layout(book.title, white(12f, true), inner, true), BLEED + 44f, authorY)

            Images.file(book.coverImage)?.let { file ->
                val (w, h) = Images.size(file)
                val top = titleY + title.height + 20
                val room = authorY - 20 - top
                if (room > 0) {
                    val fit = minOf(inner.toFloat() / w, room / h)
                    val left = front + (page.w - w * fit) / 2
                    val y = top + (room - h * fit) / 2
                    c.image(file, RectF(left, y, left + w * fit, y + h * fit))
                }
            }

            // Spine text only when it is wide enough to survive trimming and folding.
            if (spine >= 17) {
                val text = white(9f, true)
                val label = TextUtils.ellipsize(
                    "${book.title}  ${book.author}", text, page.h - 60f, TextUtils.TruncateAt.END
                ).toString()
                val middle = BLEED + page.w + spine / 2f
                c.save()
                c.rotate(90f, middle, height / 2f)
                c.drawText(label, middle - text.measureText(label) / 2, height / 2f + 3f, text)
                c.restore()
            }
            doc.finishPage(p)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    fun check(book: Book): Report {
        val used = plan(book).size
        val total = rounded(used)
        val issues = mutableListOf<String>()
        if (book.title.isBlank()) issues += "Kitaby\u0148 ady \u00fdok"
        if (book.author.isBlank()) issues += "Awtor \u00fdazylmady"
        if (book.chapters.isEmpty()) issues += "Kitapda bap \u00fdok"
        book.chapters.forEachIndexed { i, c ->
            val n = "Bap ${i + 1}"
            if (c.title.isBlank()) issues += "$n: ady \u00fdok"
            if (c.text.isBlank()) issues += "$n: teksti bo\u015f"
            if ("  " in c.text.trim()) issues += "$n: go\u015fa bo\u015fluk bar"
            if (Regex(" [,.!?;:]").containsMatchIn(c.text)) issues += "$n: dyngy belgisinden \u00f6\u0148 bo\u015fluk bar"
            val lost = c.text.lines().mapNotNull { Images.marker.find(it.trim()) }
                .any { Images.file(it.groupValues[1]) == null }
            if (lost) issues += "$n: surat tapylmady"
        }
        book.chapters.map { it.title.trim() }.filter { it.isNotEmpty() }
            .groupBy { it }.filter { it.value.size > 1 }
            .forEach { issues += "Ga\u00fdtalanan bap ady: ${it.key}" }
        return Report(size(book).name, total, total - used, spineMm(total), issues)
    }
}

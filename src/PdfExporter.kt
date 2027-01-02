package com.partsez.kitapchy.engine

import android.graphics.Bitmap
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
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.text.style.StyleSpan
import androidx.compose.ui.graphics.toArgb
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.Fonts
import com.partsez.kitapchy.data.Frame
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

private class Sheet(val number: Boolean = true, val chapter: String = "", val running: Boolean = false) {
    val ops = mutableListOf<Op>()
    // Footnotes of each column, and the height they take.
    val notes = mutableMapOf<Int, MutableList<StaticLayout>>()
}

private class Rich(val text: SpannableStringBuilder, val notes: List<Pair<Int, StaticLayout>>)

object PdfExporter {
    private val inline = Regex("(\\*\\*\\*|\\*\\*|\\*)(?=\\S)(.+?)(?<=\\S)\\1")

    private fun paint(size: Float, bold: Boolean = false, family: Typeface = Typeface.SERIF) =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun layout(
        text: CharSequence, paint: TextPaint, width: Int, center: Boolean = false,
        spacing: Float = 3f, justify: Boolean = false, hyphens: Boolean = false,
        left: IntArray? = null, right: IntArray? = null
    ) = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(spacing, 1f)
        .setHyphenationFrequency(
            if (hyphens) Layout.HYPHENATION_FREQUENCY_NORMAL else Layout.HYPHENATION_FREQUENCY_NONE
        )
        .setJustificationMode(
            if (justify) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE
        )
        .setIndents(left, right)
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

    private fun style(book: Book): BookStyle {
        val base = Styles[book.style.coerceIn(Styles.indices)]
        val d = book.design
        val font = Fonts.file(d.font)?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }
        return base.copy(
            family = font ?: base.family,
            size = if (d.fontSize > 0) d.fontSize.coerceIn(6, 32).toFloat() else base.size,
            spacing = if (d.spacing > 0) d.spacing.coerceAtMost(24).toFloat() else base.spacing,
            justify = when (d.align) { 1 -> false; 2 -> true; else -> base.justify }
        )
    }

    private fun size(book: Book): PageSize {
        val base = PageSizes[book.size.coerceIn(PageSizes.indices)]
        val d = book.design
        val custom = d.width > 0 && d.height > 0
        val w = if (custom) (d.width.coerceIn(70, 420) * PT_PER_MM).roundToInt() else base.w
        val h = if (custom) (d.height.coerceIn(100, 600) * PT_PER_MM).roundToInt() else base.h
        // Margins are limited so that some room for text always remains.
        fun margin(mm: Int, normal: Float, side: Int) =
            (if (mm > 0) mm * PT_PER_MM else normal).coerceAtMost(side * 0.25f)
        return PageSize(
            if (custom) "${d.width}×${d.height} mm" else base.name, w, h,
            margin(d.inner, base.inner, w), margin(d.outer, base.outer, w),
            margin(d.top, base.top, h), margin(d.bottom, base.bottom, h)
        )
    }

    private fun heading(title: String, book: Book, width: Int) =
        layout(title, paint(book.design.headingSize.coerceIn(10, 40).toFloat(), true, style(book).family), width, true)

    private const val VOWELS = "aeäioöuüy"

    /** Soft hyphens between Turkmen syllables. */
    private fun syllables(text: String): String {
        val out = StringBuilder()
        var start = 0
        var vowel = false
        for (i in text.indices) {
            val c = text[i].lowercaseChar()
            if (!c.isLetter()) { start = i + 1; vowel = false }
            else if (c in VOWELS) vowel = true
            else if (vowel && i - start >= 2 && i + 1 < text.length && text[i + 1].lowercaseChar() in VOWELS) {
                out.append('\u00AD')
            }
            out.append(text[i])
        }
        return out.toString()
    }

    /** Fills {kitap}, {awtor} and {bap} in a running head or footer. */
    private fun fill(template: String, book: Book, chapter: String) =
        template.replace("{kitap}", book.title).replace("{awtor}", book.author).replace("{bap}", chapter)

    private fun chapterPages(book: Book, index: Int): List<Sheet> {
        val style = style(book)
        val page = size(book)
        val chapter = book.chapters[index]
        val bottom = page.h - page.bottom
        val body = paint(style.size, family = style.family)
        val columns = if (book.design.columns == 2) 2 else 1
        val gap = 14f
        val width = ((page.textW - gap * (columns - 1)) / columns).toInt()
        val sheets = mutableListOf(Sheet(chapter = chapter.title))
        var column = 0
        var columnTop = page.top
        var y = page.top
        var used = false

        fun shift() = column * (width + gap)

        // A picture that text flows around, in the current column.
        var floatBottom = 0f
        var floatWidth = 0
        var floatLeft = true

        /** Moves to the next column, or to a new page after the last one. */
        fun next() {
            if (column < columns - 1) column++
            else {
                sheets += Sheet(chapter = chapter.title, running = true)
                column = 0
                columnTop = page.top
            }
            y = columnTop
            used = false
            floatBottom = 0f
        }

        /** Goes below the floating picture. */
        fun clear() {
            if (y < floatBottom) y = floatBottom
            floatBottom = 0f
        }

        fun noteHeight(l: StaticLayout) = l.height + 2f
        fun reserved() = sheets.last().notes[column]?.let { list ->
            list.sumOf { noteHeight(it).toDouble() }.toFloat() + 8f
        } ?: 0f

        var noteNumber = 0
        val small = paint(maxOf(7f, style.size * 0.75f), family = style.family)

        /** Bold, italic and footnote numbers. */
        fun prepare(raw: String): Rich {
            val found = mutableListOf<String>()
            val marked = Marks.note.replace(raw) { found += it.groupValues[1]; "\uE000" }
            val out = rich(if (book.design.hyphens) syllables(marked) else marked)
            val notes = found.mapNotNull { body ->
                val at = out.indexOf("\uE000")
                if (at < 0) return@mapNotNull null
                val number = (++noteNumber).toString()
                out.replace(at, at + 1, number)
                out.setSpan(SuperscriptSpan(), at, at + number.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(RelativeSizeSpan(0.7f), at, at + number.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                at to layout("$number. $body", small, width, spacing = 1f)
            }
            return Rich(out, notes)
        }

        fun text(
            l: StaticLayout, indent: Float, keep: Boolean,
            notes: List<Pair<Int, StaticLayout>> = emptyList(), beside: Boolean = false
        ) {
            if (keep && used && y + l.height + 3 * style.size > bottom - reserved()) next()
            var line = 0
            fun inLines(from: Int, to: Int) = notes.filter { l.getLineForOffset(it.first) in from until to }.map { it.second }
            while (line < l.lineCount) {
                val start = l.getLineTop(line)
                var end = line
                while (end < l.lineCount) {
                    val own = inLines(line, end + 1)
                    var need = own.sumOf { noteHeight(it).toDouble() }.toFloat()
                    if (own.isNotEmpty() && reserved() == 0f) need += 8f
                    if (l.getLineBottom(end) - start + need > bottom - reserved() - y) break
                    end++
                }
                if (end == line) {
                    if (used) { next(); continue }
                    end = line + 1
                }
                // No single first or last line of a paragraph on its own.
                if (book.design.widows && !beside && end < l.lineCount) {
                    if (line == 0 && end == 1 && used) { next(); continue }
                    if (l.lineCount - end == 1) {
                        if (end - line > 2) end--
                        else if (used) { next(); continue }
                    }
                }
                val height = l.getLineBottom(end - 1) - start
                val at = y
                val left = shift() + indent
                sheets.last().ops.add { x ->
                    save()
                    translate(x + left, at - start)
                    clipRect(0, start, l.width, start + height)
                    l.draw(this)
                    restore()
                }
                val own = inLines(line, end)
                if (own.isNotEmpty()) sheets.last().notes.getOrPut(column) { mutableListOf() }.addAll(own)
                y += height
                used = true
                line = end
                if (line < l.lineCount) next()
            }
        }

        val head = heading(chapter.title, book, page.textW)
        sheets.last().ops.add { x -> draw(head, x, page.top + 24f) }
        columnTop = page.top + head.height + 60f
        y = columnTop

        val border = Paint().apply { this.style = Paint.Style.STROKE; strokeWidth = 0.6f }
        var inTable = false

        chapter.text.trim().lines().forEach { raw ->
            val line = raw.trimEnd()
            val pic = Images.parse(line)
            val picture = pic?.let { Images.file(it.name) }
            val cells = Marks.cells(line)
            val firstRow = cells != null && !inTable
            inTable = cells != null
            when {
                pic != null && picture != null -> {
                    clear()
                    val (w, h) = Images.size(picture)
                    val scale = minOf(width * pic.width / 100f / w, (bottom - page.top - 40f) / h)
                    val wide = w * scale
                    val height = h * scale
                    val caption = if (pic.caption.isBlank()) null else {
                        val italic = paint(small.textSize, family = style.family).apply {
                            typeface = Typeface.create(style.family, Typeface.ITALIC)
                        }
                        layout(pic.caption, italic, maxOf(1, wide.toInt()), true, spacing = 1f)
                    }
                    val total = height + (caption?.let { it.height + 4f } ?: 0f)
                    if ((used || y > page.top) && y + total + 8 > bottom - reserved()) next()
                    val at = y + 4
                    val column0 = shift()
                    sheets.last().ops.add { x ->
                        val left = x + column0 + when (pic.align) {
                            "l" -> 0f
                            "r" -> width - wide
                            else -> (width - wide) / 2
                        }
                        image(picture, RectF(left, at, left + wide, at + height))
                        caption?.let { draw(it, left, at + height + 4f) }
                    }
                    if (pic.floats) {
                        floatBottom = y + total + 8
                        floatWidth = ceil(wide).toInt() + 8
                        floatLeft = pic.align == "l"
                    } else y += total + 8
                    used = true
                }
                cells != null -> {
                    clear()
                    val cell = width.toFloat() / cells.size
                    val font = paint(maxOf(7f, style.size - 1.5f), firstRow, style.family)
                    val parts = cells.map { prepare(it) }
                    val layouts = parts.map { layout(it.text, font, maxOf(1, (cell - 8).toInt()), spacing = 1f) }
                    val height = layouts.maxOf { it.height } + 6f
                    val notes = parts.flatMap { p -> p.notes.map { it.second } }
                    val need = notes.sumOf { noteHeight(it).toDouble() }.toFloat() + if (notes.isEmpty()) 0f else 8f
                    if (used && y + height + need > bottom - reserved()) next()
                    val at = y
                    val column0 = shift()
                    sheets.last().ops.add { x ->
                        layouts.forEachIndexed { i, l ->
                            val left = x + column0 + i * cell
                            drawRect(left, at, left + cell, at + height, border)
                            draw(l, left + 4, at + 3)
                        }
                    }
                    if (notes.isNotEmpty()) sheets.last().notes.getOrPut(column) { mutableListOf() }.addAll(notes)
                    y += height
                    used = true
                }
                line.isBlank() || line.trim() == ">" -> if (used) y += style.size + style.spacing
                line.startsWith("## ") -> {
                    clear()
                    if (used) y += 8f
                    val sub = paint(style.size + 2.5f, true, style.family)
                    val part = prepare(line.drop(3))
                    text(layout(part.text, sub, width), 0f, true, part.notes)
                    y += 4f
                }
                line.startsWith(">") -> {
                    clear()
                    val indent = width / 8
                    val part = prepare(line.drop(1).removePrefix(" "))
                    text(layout(part.text, body, width - indent, spacing = style.spacing), indent.toFloat(), false, part.notes)
                }
                else -> {
                    val part = prepare(line)
                    val first = (book.design.indent.coerceIn(0, 20) * PT_PER_MM).roundToInt()
                    if (first > 0) part.text.setSpan(
                        LeadingMarginSpan.Standard(first, 0), 0, part.text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE
                    )
                    // Lines that stand beside a floating picture are narrower.
                    var narrow = 0
                    if (y < floatBottom) {
                        val metrics = body.fontMetrics
                        val lineHeight = metrics.descent - metrics.ascent + style.spacing
                        narrow = ceil((floatBottom - y) / lineHeight).toInt()
                        narrow = minOf(narrow, ((bottom - reserved() - y) / lineHeight).toInt()).coerceAtLeast(0)
                    }
                    val indents = if (narrow > 0) IntArray(narrow + 1) { if (it < narrow) floatWidth else 0 } else null
                    text(
                        layout(part.text, body, width, spacing = style.spacing, justify = style.justify,
                            hyphens = book.design.hyphens,
                            left = if (floatLeft) indents else null, right = if (floatLeft) null else indents),
                        0f, false, part.notes, narrow > 0
                    )
                }
            }
        }

        // Footnotes stand at the bottom of their column, under a short rule.
        sheets.forEach { sheet ->
            sheet.notes.forEach { (col, list) ->
                val left = col * (width + gap)
                val total = list.sumOf { noteHeight(it).toDouble() }.toFloat()
                sheet.ops.add { x ->
                    var at = bottom - total
                    drawLine(x + left, at - 4f, x + left + width / 3f, at - 4f, border)
                    list.forEach { draw(it, x + left, at); at += noteHeight(it) }
                }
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
                val head = heading("Mazmuny", book, width)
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

    /** Zero-based page where the first chapter starts; used by the style preview. */
    fun firstChapterPage(book: Book): Int =
        if (book.chapters.isEmpty()) 0
        else plan(book).size - book.chapters.indices.sumOf { chapterPages(book, it).size }

    fun pageSize(book: Book): Pair<Int, Int> = size(book).let { it.w to it.h }

    /** Draws one free frame in page points; the editor uses the same code as the PDF. */
    fun drawFrame(c: Canvas, book: Book, f: Frame, picture: (String) -> Bitmap?) {
        val page = size(book)
        val area = RectF(f.x * page.w, f.y * page.h, (f.x + f.w) * page.w, (f.y + f.h) * page.h)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = f.color
            this.style = if (f.filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = 2f
        }
        when (f.type) {
            "rect" -> c.drawRect(area, fill)
            "oval" -> c.drawOval(area, fill)
            "line" -> {
                fill.style = Paint.Style.STROKE
                if (area.width() >= area.height()) c.drawLine(area.left, area.centerY(), area.right, area.centerY(), fill)
                else c.drawLine(area.centerX(), area.top, area.centerX(), area.bottom, fill)
            }
            "image" -> picture(f.image)?.let {
                // Keeps the picture's own proportions inside the frame.
                val k = minOf(area.width() / it.width, area.height() / it.height)
                val w = it.width * k
                val h = it.height * k
                val left = area.centerX() - w / 2
                val top = area.centerY() - h / 2
                c.drawBitmap(it, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            "text" -> {
                val p = paint(f.textSize.toFloat(), family = style(book).family).apply { color = f.color }
                val l = layout(f.text, p, maxOf(1, area.width().toInt()), spacing = 2f)
                c.save()
                c.clipRect(area)
                c.draw(l, area.left, area.top)
                c.restore()
            }
        }
    }

    /** Pages of the finished book, including pages that only hold frames. */
    private fun total(book: Book, sheets: Int) =
        rounded(maxOf(sheets, (book.frames.filter { !it.all }.maxOfOrNull { it.page } ?: -1) + 1))

    /** Booklet printing needs a multiple of 4. */
    private fun rounded(pages: Int) = (pages + 3) / 4 * 4

    fun export(book: Book, out: OutputStream) {
        val page = size(book)
        val sheets = plan(book)
        val number = paint(9f, family = style(book).family)
        val doc = PdfDocument()
        // One Bitmap object for every page, so a repeated ornament is not stored again and again.
        val loaded = mutableMapOf<String, Bitmap?>()
        val picture = { n: String ->
            loaded.getOrPut(n) { Images.file(n)?.let { BitmapFactory.decodeFile(it.path) } }
        }
        try {
            for (i in 0 until total(book, sheets.size)) {
                val p = doc.startPage(PdfDocument.PageInfo.Builder(page.w, page.h, i + 1).create())
                val x = if (i % 2 == 0) page.inner else page.outer
                val sheet = sheets.getOrNull(i)
                val frames = book.frames.filter { it.on(i) }
                frames.filter { it.behind }.forEach { drawFrame(p.canvas, book, it, picture) }
                sheet?.ops?.forEach { op -> p.canvas.op(x) }
                fun line(text: String, at: Float) {
                    val short = TextUtils.ellipsize(text, number, page.textW.toFloat(), TextUtils.TruncateAt.END).toString()
                    p.canvas.drawText(short, x + (page.textW - number.measureText(short)) / 2, at, number)
                }
                if (sheet?.running == true && book.header) {
                    // Page 1, 3, 5 … are right-hand pages.
                    val own = if (i % 2 == 0) book.design.headerRight else book.design.headerLeft
                    line(fill(own.ifBlank { "{kitap}" }, book, sheet.chapter), page.top - 20f)
                }
                if (sheet?.number == true && book.design.footer.isNotBlank()) {
                    line(fill(book.design.footer, book, sheet.chapter), page.h - page.bottom / 2 + 12f)
                }
                if (sheet?.number == true) {
                    val s = (i + 1).toString()
                    p.canvas.drawText(s, x + (page.textW - number.measureText(s)) / 2, page.h - page.bottom / 2, number)
                }
                frames.filter { !it.behind }.forEach { drawFrame(p.canvas, book, it, picture) }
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
        val spine = (spineMm(total(book, plan(book).size)) * PT_PER_MM).roundToInt().coerceAtLeast(1)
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
        val total = total(book, used)
        val issues = mutableListOf<String>()
        if (book.title.isBlank()) issues += "Kitaby\u0148 ady \u00fdok"
        if (book.author.isBlank()) issues += "Awtor \u00fdazylmady"
        if (book.chapters.isEmpty()) issues += "Kitapda bap \u00fdok"
        book.chapters.forEachIndexed { i, c ->
            val n = "Bap ${i + 1}"
            if (c.title.isBlank()) issues += "$n: ady \u00fdok"
            if (c.text.isBlank()) issues += "$n: teksti bo\u015f"
            val prose = c.text.trim().lines().filter { Marks.cells(it) == null }.joinToString("\n")
            if ("  " in prose) issues += "$n: go\u015fa bo\u015fluk bar"
            if (Regex(" [,.!?;:]").containsMatchIn(prose)) issues += "$n: dyngy belgisinden \u00f6\u0148 bo\u015fluk bar"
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

package com.partsez.kitapchy.engine

import android.util.Xml
import com.partsez.kitapchy.data.Chapter
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser

object Import {
    fun read(bytes: ByteArray, name: String): List<Chapter> {
        val text = if (bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
            docx(bytes) else plain(bytes)
        val result = mutableListOf<Chapter>()
        var title = name.substringBeforeLast('.')
        val body = StringBuilder()
        var heading = false
        fun flush() {
            if (heading || body.isNotBlank()) result += Chapter(title, body.toString().trim())
            body.clear()
        }
        text.lines().forEach {
            if (it.startsWith("# ")) { flush(); heading = true; title = it.drop(2).trim() } else body.appendLine(it)
        }
        flush()
        require(result.isNotEmpty())
        return result
    }

    private fun plain(b: ByteArray): String {
        val utf16 = b.size > 1 && ((b[0] == (-1).toByte() && b[1] == (-2).toByte()) || (b[0] == (-2).toByte() && b[1] == (-1).toByte()))
        val s = if (utf16) String(b, Charsets.UTF_16) else runCatching {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
        }.getOrElse { String(b, charset("windows-1250")) }
        require('\u0000' !in s)
        // A look-alike asterisk is not read as italic or bold.
        return s.removePrefix("\uFEFF").replace('*', '\u2217')
    }

    private fun docx(bytes: ByteArray): String {
        val parts = mutableMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == "word/document.xml" || e.name == "word/styles.xml") parts[e.name] = zip.readBytes()
            }
        }
        fun parser(b: ByteArray) = Xml.newPullParser().apply { setInput(b.inputStream(), "UTF-8") }
        // Localized Word uses its own style ids, but the style names stay English.
        val names = mutableMapOf<String, String>()
        parts["word/styles.xml"]?.let { xml ->
            val s = parser(xml)
            var id = ""
            while (s.next() != XmlPullParser.END_DOCUMENT) if (s.eventType == XmlPullParser.START_TAG) {
                if (s.name == "w:style") id = s.getAttributeValue(null, "w:styleId") ?: ""
                if (s.name == "w:name") names[id] = (s.getAttributeValue(null, "w:val") ?: "").lowercase()
            }
        }
            val p = parser(parts["word/document.xml"] ?: error("document.xml"))
            val out = StringBuilder()
            val para = StringBuilder()
            val run = StringBuilder()
            var bold = false
            var italic = false
            var style = ""
            var mark = ""
            fun flush() {
                val core = run.toString().trim()
                para.append(if (core.isEmpty() || mark.isEmpty()) run.toString()
                    else run.toString().replaceFirst(core, mark + core + mark))
                run.clear()
            }
            fun on() = p.getAttributeValue(null, "w:val") !in listOf("0", "false", "none")
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                    "w:r" -> { bold = false; italic = false }
                    "w:b" -> bold = on()
                    "w:i" -> italic = on()
                    "w:pStyle" -> style = p.getAttributeValue(null, "w:val") ?: ""
                    "w:t" -> {
                        val next = (if (bold) "**" else "") + (if (italic) "*" else "")
                        if (next != mark) { flush(); mark = next }
                        run.append(p.nextText().replace('*', '\u2217'))
                    }
                    "w:tab" -> run.append(' ')
                    "w:br" -> { flush(); para.append('\n') }
                } else if (p.eventType == XmlPullParser.END_TAG && p.name == "w:p") {
                    flush()
                    val kind = names[style] ?: style.lowercase()
                    val head = when {
                        para.isBlank() -> ""
                        kind == "heading 1" || kind == "heading1" || kind == "title" -> "# "
                        kind.startsWith("heading") -> "## "
                        else -> ""
                    }
                    val line = para.toString()
                    out.appendLine(if (head.isEmpty()) line else head + line.replace("*", ""))
                    para.clear(); style = ""; mark = ""
                }
            }
        return out.toString()
    }
}

package com.partsez.kitapchy.ui.yazmak

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import kotlin.math.roundToInt
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.engine.PageSizes
import com.partsez.kitapchy.engine.PdfExporter
import com.partsez.kitapchy.engine.Styles
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.data.Design
import com.partsez.kitapchy.data.Fonts
import com.partsez.kitapchy.ui.theme.BusyDialog
import com.partsez.kitapchy.ui.theme.rememberBusy

@Composable
fun NumberField(label: String, value: Int, modifier: Modifier, range: IntRange, usual: String, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(if (value == 0) "" else value.toString()) }
    val wrong = text.isNotEmpty() && value != 0 && value !in range
    OutlinedTextField(text, { new ->
        text = new.filter { it.isDigit() }.take(3)
        onChange(text.toIntOrNull() ?: 0)
    }, modifier, label = { Text(label) }, singleLine = true, isError = wrong,
        supportingText = if (wrong) ({ Text("${range.first}–${range.last} aralygy; ${value.coerceIn(range)} ulanylýar") }) else ({ Text("Adaty: $usual") }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
fun Pair2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        a(Modifier.weight(1f))
        b(Modifier.weight(1f))
    }

@Composable
fun FontSettings(book: Book, onChange: (Design) -> Unit) {
    val d = book.design
    val usual = Styles[book.style.coerceIn(Styles.indices)]
    val context = LocalContext.current.applicationContext
    val busy = rememberBusy()
    val current by rememberUpdatedState(d)
    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) busy.run({ Fonts.import(context, uri) }) { result ->
            result.onSuccess { onChange(current.copy(font = it)) }
                .onFailure { Toast.makeText(context, "Şrift okalmady", Toast.LENGTH_LONG).show() }
        }
    }
    BusyDialog(busy)
    OutlinedButton({ pickFont.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
        Text(if (d.font.isEmpty()) "Öz şriftiňi goş (TTF / OTF)" else "Başga şrift saýla")
    }
    if (d.font.isNotEmpty()) TextButton({ onChange(d.copy(font = "")) }) { Text("Adaty şrifte dolan") }
    Pair2({ m -> NumberField("Harp ölçegi", d.fontSize, m, 6..32, "${usual.size}") { onChange(current.copy(fontSize = it)) } },
        { m -> NumberField("Sözbaşy ölçegi", d.headingSize, m, 10..40, "18") { onChange(current.copy(headingSize = if (it == 0) 18 else it)) } })
    Pair2({ m -> NumberField("Setir arasy", d.spacing, m, 1..24, "${usual.spacing.toInt()}") { onChange(current.copy(spacing = it)) } },
        { m -> NumberField("Abzas boşlugy, mm", d.indent, m, 0..20, "0") { onChange(current.copy(indent = it)) } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Stil boýunça", "Çepe", "Iki gyra").forEachIndexed { i, name ->
            FilterChip(d.align == i, { onChange(d.copy(align = i)) }, { Text(name) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Bogun boýunça geçirmek", Modifier.weight(1f))
        Switch(d.hyphens, { onChange(d.copy(hyphens = it)) })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Ýeke galan setirleriň öňüni almak", Modifier.weight(1f))
        Switch(d.widows, { onChange(d.copy(widows = it)) })
    }
}

@Composable
fun MarginSettings(book: Book, onChange: (Design) -> Unit) {
    val d = book.design
    val current by rememberUpdatedState(d)
    val page = PageSizes[book.size.coerceIn(PageSizes.indices)]
    val (pw, ph) = PdfExporter.pageSize(book)
    // Margins may take at most a quarter of the page side.
    val side = (pw * 0.25f * 25.4f / 72f).toInt()
    val end = (ph * 0.25f * 25.4f / 72f).toInt()
    fun mm(points: Float) = "${(points * 25.4f / 72f).roundToInt()} mm"
    Pair2({ m -> NumberField("Içki gyra", d.inner, m, 1..side, mm(page.inner)) { onChange(current.copy(inner = it)) } },
        { m -> NumberField("Daşky gyra", d.outer, m, 1..side, mm(page.outer)) { onChange(current.copy(outer = it)) } })
    Pair2({ m -> NumberField("Ýokarky gyra", d.top, m, 1..end, mm(page.top)) { onChange(current.copy(top = it)) } },
        { m -> NumberField("Aşaky gyra", d.bottom, m, 1..end, mm(page.bottom)) { onChange(current.copy(bottom = it)) } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 2).forEach { n -> FilterChip(d.columns == n, { onChange(d.copy(columns = n)) }, { Text("$n sütün") }) }
    }
}

private val Tokens = listOf("{kitap}" to "Kitap ady", "{bap}" to "Bap ady", "{awtor}" to "Awtor")

/** The stored marks are shown as readable names. */
private val Readable = VisualTransformation { source ->
    val text = source.text
    val out = StringBuilder()
    val shown = IntArray(text.length + 1)
    val back = mutableListOf<Int>()
    var i = 0
    while (i < text.length) {
        val token = Tokens.firstOrNull { text.startsWith(it.first, i) }
        val from = out.length
        val step = token?.first?.length ?: 1
        val part = token?.let { "[${it.second}]" } ?: text[i].toString()
        for (k in i until i + step) shown[k] = from
        for (k in part.indices) back.add(if (k == 0) i else i + step)
        out.append(part)
        i += step
    }
    shown[text.length] = out.length
    back.add(text.length)
    TransformedText(AnnotatedString(out.toString()), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = shown[offset.coerceIn(0, text.length)]
        override fun transformedToOriginal(offset: Int) = back[offset.coerceIn(0, back.lastIndex)]
    })
}

/** Deleting one character of a name removes the whole name. */
private fun whole(old: String, new: String): String {
    if (new.length != old.length - 1) return new
    val at = old.indices.firstOrNull { it >= new.length || old[it] != new[it] } ?: return new
    Tokens.forEach { (mark, _) ->
        var start = old.indexOf(mark)
        while (start >= 0) {
            if (at >= start && at < start + mark.length) return old.substring(0, start) + old.substring(start + mark.length)
            start = old.indexOf(mark, start + 1)
        }
    }
    return new
}

@Composable
private fun HeadField(label: String, value: String, usual: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(whole(value, it)) }, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, visualTransformation = Readable, supportingText = { Text("Adaty: $usual") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tokens.forEach { (mark, name) -> AssistChip({ onChange(value + mark) }, { Text(name) }) }
    }
}

@Composable
fun HeadSettings(d: Design, onChange: (Design) -> Unit) {
    HeadField("Çep sahypanyň depesi", d.headerLeft, "Kitap ady") { onChange(d.copy(headerLeft = it)) }
    HeadField("Sag sahypanyň depesi", d.headerRight, "Kitap ady") { onChange(d.copy(headerRight = it)) }
    HeadField("Sahypanyň aşagy", d.footer, "boş") { onChange(d.copy(footer = it)) }
}

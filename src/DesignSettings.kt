package com.partsez.kitapchy.ui.yazmak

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
private fun NumberField(label: String, value: Int, modifier: Modifier, range: IntRange, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(if (value == 0) "" else value.toString()) }
    val wrong = text.isNotEmpty() && value != 0 && value !in range
    OutlinedTextField(text, { new ->
        text = new.filter { it.isDigit() }.take(3)
        onChange(text.toIntOrNull() ?: 0)
    }, modifier, label = { Text(label) }, singleLine = true, isError = wrong,
        supportingText = if (wrong) ({ Text("${range.first}–${range.last} aralygy; ${value.coerceIn(range)} ulanylýar") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun Pair2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        a(Modifier.weight(1f))
        b(Modifier.weight(1f))
    }

/** Font, paragraph, page, column and running head settings. Empty fields mean "as usual". */
@Composable
fun DesignSettings(d: Design, maxSide: Int, maxEnd: Int, onChange: (Design) -> Unit) {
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

    HorizontalDivider()
    Text("Harp we abzas", style = MaterialTheme.typography.titleMedium)
    OutlinedButton({ pickFont.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
        Text(if (d.font.isEmpty()) "Öz şriftiňi goş (TTF / OTF)" else "Başga şrift saýla")
    }
    if (d.font.isNotEmpty()) TextButton({ onChange(d.copy(font = "")) }) { Text("Adaty şrifte dolan") }
    Pair2({ m -> NumberField("Harp ölçegi", d.fontSize, m, 6..32) { onChange(current.copy(fontSize = it)) } },
        { m -> NumberField("Sözbaşy ölçegi", d.headingSize, m, 10..40) { onChange(current.copy(headingSize = if (it == 0) 18 else it)) } })
    Pair2({ m -> NumberField("Setir arasy", d.spacing, m, 1..24) { onChange(current.copy(spacing = it)) } },
        { m -> NumberField("Abzas boşlugy, mm", d.indent, m, 0..20) { onChange(current.copy(indent = it)) } })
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

    HorizontalDivider()
    Text("Gyralar we sütünler (mm)", style = MaterialTheme.typography.titleMedium)
    Pair2({ m -> NumberField("Içki gyra", d.inner, m, 1..maxSide) { onChange(current.copy(inner = it)) } },
        { m -> NumberField("Daşky gyra", d.outer, m, 1..maxSide) { onChange(current.copy(outer = it)) } })
    Pair2({ m -> NumberField("Ýokarky gyra", d.top, m, 1..maxEnd) { onChange(current.copy(top = it)) } },
        { m -> NumberField("Aşaky gyra", d.bottom, m, 1..maxEnd) { onChange(current.copy(bottom = it)) } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 2).forEach { n -> FilterChip(d.columns == n, { onChange(d.copy(columns = n)) }, { Text("$n sütün") }) }
    }

    HorizontalDivider()
    Text("Kolontitullar", style = MaterialTheme.typography.titleMedium)
    Text("{kitap}, {awtor}, {bap} ýazsaňyz, ornuna ady goýlar.")
    OutlinedTextField(d.headerLeft, { onChange(d.copy(headerLeft = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Çep sahypanyň depesi") }, singleLine = true)
    OutlinedTextField(d.headerRight, { onChange(d.copy(headerRight = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Sag sahypanyň depesi") }, singleLine = true)
    OutlinedTextField(d.footer, { onChange(d.copy(footer = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Sahypanyň aşagy") }, singleLine = true)
}

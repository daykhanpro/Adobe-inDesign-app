@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.partsez.kitapchy.ui.theme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun icon(d: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

object Ic {
    val back = icon("M15 5L8 12L15 19")
    val undo = icon("M9 7L4 12L9 17M4 12H15C22 12 22 20 15 20")
    val redo = icon("M15 7L20 12L15 17M20 12H9C2 12 2 20 9 20")
    val search = icon("M4 10A6 6 0 1 0 16 10A6 6 0 1 0 4 10M15 15L20 20")
    val eye = icon("M2 12C7 4 17 4 22 12C17 20 7 20 2 12M9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12")
    val info = icon("M3 12A9 9 0 1 0 21 12A9 9 0 1 0 3 12M12 11V16M12 8V8.1")
    val plus = icon("M12 5V19M5 12H19")
    val brush = icon("M20 4L11 13M9 14C5 14 6 19 3 20C8 22 12 20 11 16Z")
    val check = icon("M4 13L9 18L20 6")
    val share = icon("M12 15V3M7 8L12 3L17 8M5 13V21H19V13")
    val open = icon("M12 3V15M7 10L12 15L17 10M5 16V21H19V16")
    val stats = icon("M5 20V12M12 20V4M19 20V9")
    val save = icon("M4 4H16L20 8V20H4ZM8 4V9H15M8 20V14H16V20")
    val up = icon("M6 15L12 9L18 15")
    val down = icon("M6 9L12 15L18 9")
    val trash = icon("M4 7H20M9 7V4H15V7M6 7L7 21H17L18 7")
    val photo = icon("M3 5H21V19H3ZM3 17L9 11L14 16L17 13L21 17M16 9V9.1")
    val moon = icon("M20 15C12 18 6 12 9 4C1 7 3 21 13 21C16 21 19 19 20 15Z")
    val bold = icon("M7 4H13C18 4 18 12 13 12H7ZM7 12H14C20 12 20 20 14 20H7Z")
    val italic = icon("M10 4H18M6 20H14M14 4L10 20")
    val heading = icon("M6 4V20M18 4V20M6 12H18")
    val poem = icon("M4 6H14M8 11H20M4 16H14M8 21H18")
}

@Composable
fun Act(image: ImageVector, name: String, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled) { Icon(image, name) }

/** Toolbar button: icon with a short caption. */
@Composable
fun RowScope.Tool(image: ImageVector, name: String, enabled: Boolean = true, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f)
    Column(Modifier.weight(1f).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(image, null, tint = color)
        Text(name, fontSize = 11.sp, color = color, maxLines = 1)
    }
}

class Choice(val image: ImageVector, val title: String, val hint: String, val action: () -> Unit)

@Composable
fun Menu(choices: List<Choice>, onDismiss: () -> Unit) = ModalBottomSheet(onDismiss) {
    choices.forEach { c ->
        ListItem(headlineContent = { Text(c.title) }, supportingContent = { Text(c.hint) },
            leadingContent = { Icon(c.image, null) },
            modifier = Modifier.clickable { onDismiss(); c.action() })
    }
}

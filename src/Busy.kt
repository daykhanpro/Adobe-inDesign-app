package com.partsez.kitapchy.ui.theme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs slow work off the main thread and blocks input until it ends. */
class Busy(private val scope: CoroutineScope) {
    var active by mutableStateOf(false)
        private set

    fun <T> run(work: () -> T, done: (Result<T>) -> Unit) {
        active = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(work) }
            active = false
            done(result)
        }
    }
}

@Composable
fun rememberBusy(): Busy {
    val scope = rememberCoroutineScope()
    return remember { Busy(scope) }
}

@Composable
fun BusyDialog(busy: Busy) {
    if (busy.active) AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(16.dp))
                Text("Gara\u015fy\u0148\u2026")
            }
        }
    )
}

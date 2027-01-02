package com.partsez.kitapchy.ui.yazmak

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.OutputStream
import kotlin.concurrent.thread

@Composable
fun fileSaver(mime: String, write: (OutputStream) -> Unit): ManagedActivityResultLauncher<String, Uri?> {
    val context = LocalContext.current.applicationContext
    val current by rememberUpdatedState(write)
    return rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) {
            val job = current
            thread {
                val result = runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use(job)
                }
                Handler(Looper.getMainLooper()).post {
                    val message = if (result.isSuccess) "Fa\u00fdl sakland\u00fd" else "Fa\u00fdl saklanmady"
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

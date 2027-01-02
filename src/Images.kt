package com.partsez.kitapchy.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.util.UUID

/** A picture line: file, width in percent and alignment (l, c or r). */
data class Pic(
    val name: String, val width: Int = 100, val align: String = "c",
    val wrap: Boolean = false, val caption: String = ""
) {
    val line get() = "[surat:$name|$width|$align" + (if (wrap) "|w" else "") +
        (if (caption.isEmpty()) "" else "|t=$caption") + "]"

    /** Text can flow beside a narrow picture on the left or right. */
    val floats get() = wrap && align != "c" && width <= 50
}

/** Fonts the user added. */
object Fonts {
    lateinit var dir: File
    val name = Regex("[a-f0-9-]+\\.font")

    fun file(n: String): File? = if (name.matches(n)) File(dir, n).takeIf { it.isFile } else null

    fun import(context: Context, uri: Uri): String {
        val result = "${UUID.randomUUID()}.font"
        val file = File(dir, result)
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        if (runCatching { android.graphics.Typeface.Builder(file).build() }.getOrNull() == null) {
            file.delete()
            error("not a font")
        }
        return result
    }
}

object Images {
    fun parse(line: String): Pic? = marker.find(line.trim())?.let {
        Pic(it.groupValues[1], it.groupValues[2].toIntOrNull() ?: 100, it.groupValues[3].ifEmpty { "c" },
            it.groupValues[4] == "w", it.groupValues[5])
    }

    lateinit var dir: File
    val name = Regex("[a-f0-9-]+\\.jpg")
    val marker = Regex("^\\[surat:([a-f0-9-]+\\.jpg)(?:\\|(25|50|75|100))?(?:\\|([lcr]))?(?:\\|(w))?(?:\\|t=(.*))?]$")

    fun init(context: Context) {
        dir = File(context.filesDir, "images").apply { mkdirs() }
        Fonts.dir = File(context.filesDir, "fonts").apply { mkdirs() }
    }

    fun file(n: String): File? = if (name.matches(n)) File(dir, n).takeIf { it.isFile } else null

    /** Copies a picked picture into the app, at most 1600 px on the long side. */
    fun import(context: Context, uri: Uri): String {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1600f / maxOf(w, h))
            decoder.setTargetSize(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()))
        }
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
        val result = "${UUID.randomUUID()}.jpg"
        File(dir, result).outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return result
    }

    fun size(file: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return maxOf(1, o.outWidth) to maxOf(1, o.outHeight)
    }
}

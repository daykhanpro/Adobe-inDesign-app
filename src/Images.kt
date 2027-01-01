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

object Images {
    lateinit var dir: File
    val name = Regex("[a-f0-9-]+\\.jpg")
    val marker = Regex("^\\[surat:([a-f0-9-]+\\.jpg)]$")

    fun init(context: Context) {
        dir = File(context.filesDir, "images").apply { mkdirs() }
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

package app.oyster.terminal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The terminal's background picture. A chosen photo is copied into the app, scaled down to
 * about the screen's size, so it loads fast and keeps working if the original is deleted.
 */
object BackgroundImage {
    private const val MAX_SIDE = 2048

    /** Copies the picture at [uri] to [dest]. Returns false if it could not be read. */
    suspend fun import(context: Context, uri: Uri, dest: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val bitmap = decode(context, uri) ?: return@withContext false
            val temp = File(dest.path + ".tmp")
            temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
            temp.renameTo(dest)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun load(file: File): Bitmap? = withContext(Dispatchers.IO) {
        try { if (file.exists()) BitmapFactory.decodeFile(file.path) else null } catch (_: Throwable) { null }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder also turns camera photos the right way up.
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val scale = MAX_SIDE.toFloat() / max(info.size.width, info.size.height)
                if (scale < 1f) {
                    decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}

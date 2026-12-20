package com.kmpgaraj.xprinter_label

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import java.io.File
import kotlin.math.max

/**
 * The logo printed at the top of Address labels. The app ships with one (black on white,
 * so it prints cleanly); the user can replace it with a picture of their own, which is
 * shrunk, flattened onto white (a transparent background would print as black) and copied
 * into the app's private storage, so it stays after the original is gone.
 */
class LogoStore(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)

    /** The logo to print: the one the user chose, or else the built-in one. */
    fun load(): Bitmap? = loadCustom() ?: loadDefault()

    /** Whether the user has replaced the built-in logo with their own. */
    fun isCustom(): Boolean = loadCustom() != null

    /**
     * Saves the picture at [uri] as the logo and returns it, or returns null (keeping the
     * current logo) when it cannot be read as an image.
     */
    fun save(uri: Uri): Bitmap? {
        val bytes = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Decode at a size near MAX_SIDE_PX: more would only slow printing down.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE_PX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val flat = createBitmap(decoded.width, decoded.height)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(decoded, 0f, 0f, null)
        }
        file.outputStream().use { flat.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return flat
    }

    /** Goes back to the built-in logo, forgetting the user's own, and returns it. */
    fun reset(): Bitmap? {
        file.delete()
        return loadDefault()
    }

    private fun loadCustom(): Bitmap? = if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    private fun loadDefault(): Bitmap? = BitmapFactory.decodeResource(appContext.resources, R.drawable.default_logo)

    private companion object {
        const val FILE_NAME = "logo.png"
        const val MAX_SIDE_PX = 600
    }
}

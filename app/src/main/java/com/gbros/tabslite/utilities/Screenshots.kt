package com.gbros.tabslite.utilities

import android.graphics.Bitmap
import android.view.View
import androidx.core.view.drawToBitmap
import java.io.ByteArrayOutputStream

/**
 * A screenshot of the window [view] is in, or null if it can't be drawn (not laid out yet). Dialogs,
 * menus and bottom sheets are windows of their own, so they aren't in it.
 */
fun captureScreenshot(view: View): Bitmap? = try {
    view.rootView.drawToBitmap()
} catch (ex: IllegalStateException) {
    null
}

/**
 * A screenshot the feedback form took, compressed to JPEG only when it's sent
 */
class BitmapScreenshot(private val bitmap: Bitmap) : Screenshot {
    override fun jpeg(): ByteArray = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()

    private companion object {
        /** Sharp enough to read a tab's chords, at a fraction of a PNG's size */
        const val JPEG_QUALITY = 85
    }
}

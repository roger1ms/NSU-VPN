package com.example.nsu_vpn.ui.profile

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import java.io.IOException

internal fun saveProfileAvatar(resolver: ContentResolver, uri: Uri, file: AtomicFile): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outMimeType != "image/png" || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IOException("Invalid PNG")
    }

    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 512) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IOException("Could not read PNG")

    val output = file.startWrite()
    try {
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
            throw IOException("Could not save PNG")
        }
        file.finishWrite(output)
    } catch (e: Exception) {
        file.failWrite(output)
        throw e
    }
    return bitmap
}

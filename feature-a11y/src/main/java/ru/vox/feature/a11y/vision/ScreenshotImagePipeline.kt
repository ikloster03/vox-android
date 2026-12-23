package ru.vox.feature.a11y.vision

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * In-memory screenshot helpers: aspect-preserving downscale math plus JPEG/Base64
 * encode. Never writes to disk.
 */
object ScreenshotImagePipeline {
    const val MAX_SIDE_PX = 1024
    const val JPEG_QUALITY = 72

    data class EncodedScreenshot(
        val base64Jpeg: String,
        val width: Int,
        val height: Int,
        val jpegBytes: Int,
    )

    /**
     * Returns (targetWidth, targetHeight) preserving aspect; longest side ≤ [maxSide].
     * Non-positive inputs yield (0, 0). Images already within the limit are unchanged.
     */
    fun targetDimensions(
        width: Int,
        height: Int,
        maxSide: Int = MAX_SIDE_PX,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxSide <= 0) return 0 to 0
        val longest = max(width, height)
        if (longest <= maxSide) return width to height
        val scale = maxSide.toDouble() / longest.toDouble()
        val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
        val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
        // Keep the longest side exactly at maxSide after rounding.
        return if (width >= height) {
            maxSide to targetHeight.coerceAtMost(maxSide)
        } else {
            targetWidth.coerceAtMost(maxSide) to maxSide
        }
    }

    /**
     * Returns [source] when already within [maxSide]; otherwise a new scaled
     * ARGB_8888 bitmap. Caller recycles a returned bitmap that is not [source].
     */
    fun downscaleIfNeeded(source: Bitmap, maxSide: Int = MAX_SIDE_PX): Bitmap {
        val (targetWidth, targetHeight) = targetDimensions(source.width, source.height, maxSide)
        if (targetWidth <= 0 || targetHeight <= 0) return source
        if (targetWidth == source.width && targetHeight == source.height) {
            if (source.config == Bitmap.Config.ARGB_8888) return source
            return source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        }
        val scaled = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        if (scaled.config == Bitmap.Config.ARGB_8888) return scaled
        val copy = scaled.copy(Bitmap.Config.ARGB_8888, false)
        if (copy != null && copy !== scaled) {
            if (scaled !== source) scaled.recycle()
            return copy
        }
        return scaled
    }

    /**
     * Encode [softwareBitmap] (ARGB_8888) to JPEG bytes in memory then Base64.
     * Recycles [softwareBitmap] in finally if [recycleInput] is true.
     * Never writes to disk.
     */
    fun encodeJpegBase64(
        softwareBitmap: Bitmap,
        recycleInput: Boolean = true,
        quality: Int = JPEG_QUALITY,
    ): EncodedScreenshot {
        val stream = ByteArrayOutputStream()
        try {
            val compressed = softwareBitmap.compress(
                Bitmap.CompressFormat.JPEG,
                quality.coerceIn(1, 100),
                stream,
            )
            if (!compressed) {
                throw IllegalStateException("JPEG compress failed")
            }
            val jpeg = stream.toByteArray()
            val base64 = Base64.getEncoder().encodeToString(jpeg)
            return EncodedScreenshot(
                base64Jpeg = base64,
                width = softwareBitmap.width,
                height = softwareBitmap.height,
                jpegBytes = jpeg.size,
            )
        } finally {
            stream.reset()
            if (recycleInput && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
        }
    }
}

package ru.vox.feature.a11y.vision

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.Display
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.vox.core.debug.VoxDebugLog

/**
 * RAM-only screenshot capture via [AccessibilityService.takeScreenshot].
 * Runs [VisionSecurityGuard] first; never writes image bytes or Base64 to disk/logs.
 */
class SecureScreenshotCapturer {

    data class CaptureSuccess(
        val base64Jpeg: String,
        val width: Int,
        val height: Int,
        val jpegByteSize: Int,
        val elapsedMs: Long,
    )

    sealed class CaptureResult {
        data class Ok(val success: CaptureSuccess) : CaptureResult()
        data class Err(val block: VisionSecurityGuard.Decision.Block) : CaptureResult()
    }

    suspend fun capture(
        service: AccessibilityService,
        enabled: Boolean,
        callsThisTurn: Int,
        nodes: List<VisionSecurityGuard.NodeProbe>,
        windowPackages: List<String>,
        localeIsRu: Boolean,
    ): CaptureResult {
        val decision = VisionSecurityGuard.evaluate(
            enabled = enabled,
            callsThisTurn = callsThisTurn,
            nodes = nodes,
            windowPackages = windowPackages,
            localeIsRu = localeIsRu,
        )
        if (decision is VisionSecurityGuard.Decision.Block) {
            VoxDebugLog.i(TAG, "blocked code=${decision.code}")
            return CaptureResult.Err(decision)
        }

        val started = SystemClock.elapsedRealtime()
        return suspendCancellableCoroutine { cont ->
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    service.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val result = processScreenshot(screenshot, started, localeIsRu)
                            if (cont.isActive) cont.resume(result)
                        }

                        override fun onFailure(errorCode: Int) {
                            val block = VisionSecurityGuard.mapScreenshotError(errorCode, localeIsRu)
                            VoxDebugLog.w(TAG, "screenshot failed code=${block.code} os=$errorCode")
                            if (cont.isActive) cont.resume(CaptureResult.Err(block))
                        }
                    },
                )
            } catch (t: Throwable) {
                val block = failedBlock(localeIsRu)
                VoxDebugLog.e(TAG, "takeScreenshot threw ${t.javaClass.simpleName}")
                if (cont.isActive) cont.resume(CaptureResult.Err(block))
            }
        }
    }

    private fun processScreenshot(
        screenshot: AccessibilityService.ScreenshotResult,
        startedElapsedMs: Long,
        localeIsRu: Boolean,
    ): CaptureResult {
        val hardwareBuffer = screenshot.hardwareBuffer
        var hardwareBitmap: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        try {
            hardwareBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
            if (hardwareBitmap == null) {
                return CaptureResult.Err(failedBlock(localeIsRu))
            }
            softwareBitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
            if (softwareBitmap == null) {
                return CaptureResult.Err(failedBlock(localeIsRu))
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "screenshot convert failed ${t.javaClass.simpleName}")
            return CaptureResult.Err(failedBlock(localeIsRu))
        } finally {
            hardwareBitmap?.recycle()
            hardwareBuffer.close()
        }

        val software = softwareBitmap ?: return CaptureResult.Err(failedBlock(localeIsRu))
        return try {
            val scaled = ScreenshotImagePipeline.downscaleIfNeeded(software)
            scaledBitmap = scaled
            val encoded = ScreenshotImagePipeline.encodeJpegBase64(scaled, recycleInput = true)
            scaledBitmap = null
            if (software !== scaled && !software.isRecycled) {
                software.recycle()
            }
            softwareBitmap = null
            val elapsed = (SystemClock.elapsedRealtime() - startedElapsedMs).coerceAtLeast(0L)
            VoxDebugLog.i(
                TAG,
                "captured w=${encoded.width} h=${encoded.height} " +
                    "jpegBytes=${encoded.jpegBytes} elapsedMs=$elapsed",
            )
            CaptureResult.Ok(
                CaptureSuccess(
                    base64Jpeg = encoded.base64Jpeg,
                    width = encoded.width,
                    height = encoded.height,
                    jpegByteSize = encoded.jpegBytes,
                    elapsedMs = elapsed,
                ),
            )
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "screenshot encode failed ${t.javaClass.simpleName}")
            CaptureResult.Err(failedBlock(localeIsRu))
        } finally {
            scaledBitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            softwareBitmap?.let { bmp ->
                if (!bmp.isRecycled && bmp !== scaledBitmap) bmp.recycle()
            }
        }
    }

    private fun failedBlock(localeIsRu: Boolean): VisionSecurityGuard.Decision.Block =
        VisionSecurityGuard.mapScreenshotError(
            VisionSecurityGuard.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
            localeIsRu,
        )

    companion object {
        private const val TAG = "Vision"
    }
}

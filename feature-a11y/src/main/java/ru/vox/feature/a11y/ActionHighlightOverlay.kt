package ru.vox.feature.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import ru.vox.core.debug.VoxDebugLog

data class OverlayHighlightState(
    val visible: Boolean = false,
    val paused: Boolean = false,
    val label: String? = null,
    val left: Int? = null,
    val top: Int? = null,
    val right: Int? = null,
    val bottom: Int? = null,
)

/**
 * Non-interactive accessibility overlay: perimeter glow, target highlight, status chip.
 * TalkBack-invisible — must never steal focus from the underlying app.
 *
 * IMPORTANT: [hostContext] MUST be the connected [AccessibilityService]. Using
 * [Context.getApplicationContext] breaks `TYPE_ACCESSIBILITY_OVERLAY` on many OEMs
 * (BadToken / invisible window), including HyperOS / Android 16.
 */
class ActionHighlightOverlay(
    private val hostContext: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager =
        hostContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var attached = false
    private var view: HighlightView? = null
    private var hideRunnable: Runnable? = null

    fun attach() {
        runOnMain {
            if (attached) {
                VoxDebugLog.d(TAG, "attach skipped — already attached")
                return@runOnMain
            }
            val isService = hostContext is AccessibilityService
            val isAppCtx = hostContext.applicationContext === hostContext
            if (!ActionOverlayWindowPolicy.isValidOverlayHostContext(isService, isAppCtx)) {
                VoxDebugLog.e(
                    TAG,
                    "skip attach — invalid host " +
                        ActionOverlayWindowPolicy.describeHostContext(
                            hostContext.javaClass.name,
                            isService,
                            isAppCtx,
                        ),
                )
                return@runOnMain
            }

            val highlight = HighlightView(hostContext)
            highlight.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            highlight.isFocusable = false
            highlight.isClickable = false
            highlight.isFocusableInTouchMode = false
            highlight.isEnabled = false
            if (Build.VERSION.SDK_INT >= 26) {
                highlight.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }

            val flags = ActionOverlayWindowPolicy.combineWindowFlags(
                flagNotTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                flagNotFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                flagNotTouchModal = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                flagLayoutInScreen = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                flagLayoutNoLimits = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                title = "VoxActionHighlight"
                packageName = hostContext.packageName
                if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    fitInsetsTypes = 0
                }
            }

            runCatching {
                windowManager.addView(highlight, params)
                view = highlight
                attached = true
                highlight.visibility = View.VISIBLE
                highlight.invalidate()
                VoxDebugLog.i(
                    TAG,
                    "attach ok type=TYPE_ACCESSIBILITY_OVERLAY " +
                        ActionOverlayWindowPolicy.describeHostContext(
                            hostContext.javaClass.name,
                            isService,
                            isAppCtx,
                        ),
                )
            }.onFailure {
                attached = false
                view = null
                VoxDebugLog.e(
                    TAG,
                    "attach failed: ${it.javaClass.simpleName}: ${it.message}",
                )
            }
        }
    }

    fun detach() {
        runOnMain { detachLocked() }
    }

    private fun detachLocked() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null
        val current = view
        view = null
        val wasAttached = attached
        attached = false
        if (current != null) {
            runCatching { windowManager.removeView(current) }
                .onFailure {
                    VoxDebugLog.e(TAG, "detach removeView failed: ${it.message}")
                }
            VoxDebugLog.i(TAG, "detach ok wasAttached=$wasAttached")
        } else if (wasAttached) {
            VoxDebugLog.w(TAG, "detach — attached flag set but view null")
        }
    }

    fun render(state: OverlayHighlightState) {
        mainHandler.post {
            if (!state.visible) {
                VoxDebugLog.i(TAG, "hide requested — detach immediate")
                hideImmediateLocked()
                return@post
            }
            cancelHide()
            if (!attached) attach()
            val current = view
            if (current == null) {
                VoxDebugLog.e(TAG, "show skipped — view not attached")
                return@post
            }
            current.applyState(state)
            current.visibility = View.VISIBLE
            current.invalidate()
            VoxDebugLog.i(
                TAG,
                "show paused=${state.paused} label=${state.label} " +
                    "bounds=[${state.left},${state.top},${state.right},${state.bottom}]",
            )
        }
    }

    fun hideSoon(delayMs: Long = HIDE_DELAY_MS) {
        mainHandler.post { scheduleHide(delayMs) }
    }

    /** Fully remove the overlay View from WindowManager (no INVISIBLE linger). */
    fun hideImmediate() {
        runOnMain { hideImmediateLocked() }
    }

    private fun hideImmediateLocked() {
        cancelHide()
        view?.clearVisual()
        detachLocked()
    }

    /** Brief on-device smoke check without an agent turn. */
    fun showProbe(label: String = PROBE_LABEL, durationMs: Long = PROBE_DURATION_MS) {
        VoxDebugLog.i(TAG, "probe start durationMs=$durationMs")
        render(
            OverlayHighlightState(
                visible = true,
                paused = false,
                label = label,
                left = PROBE_LEFT,
                top = PROBE_TOP,
                right = PROBE_RIGHT,
                bottom = PROBE_BOTTOM,
            ),
        )
        hideSoon(durationMs)
    }

    private fun scheduleHide(delayMs: Long = HIDE_DELAY_MS) {
        cancelHide()
        if (delayMs <= 0L) {
            hideImmediateLocked()
            return
        }
        val runnable = Runnable {
            view?.clearVisual()
            VoxDebugLog.i(TAG, "hide after ${delayMs}ms")
            detachLocked()
        }
        hideRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelHide() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private class HighlightView(context: Context) : View(context) {
        private val perimeterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = COLOR_RUNNING
        }
        private val perimeterGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 36f
            color = COLOR_RUNNING_GLOW
        }
        private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_TARGET_FILL
        }
        private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            color = COLOR_TARGET_STROKE
        }
        private val chipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_CHIP_BG
        }
        private val chipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CHIP_TEXT
            textSize = 42f
            isFakeBoldText = true
        }

        private var label: String? = null
        private var target: RectF? = null
        private var paused = false
        private val tmpRect = RectF()

        fun applyState(state: OverlayHighlightState) {
            paused = state.paused
            label = state.label
            target = if (
                state.left != null && state.top != null &&
                state.right != null && state.bottom != null &&
                state.right > state.left && state.bottom > state.top
            ) {
                RectF(
                    state.left.toFloat(),
                    state.top.toFloat(),
                    state.right.toFloat(),
                    state.bottom.toFloat(),
                )
            } else {
                null
            }
            val accent = if (paused) COLOR_PAUSED else COLOR_RUNNING
            val glow = if (paused) COLOR_PAUSED_GLOW else COLOR_RUNNING_GLOW
            perimeterPaint.color = accent
            perimeterGlowPaint.color = glow
            targetStrokePaint.color = if (paused) COLOR_PAUSED else COLOR_TARGET_STROKE
            invalidate()
        }

        fun clearVisual() {
            label = null
            target = null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val inset = 10f
            tmpRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(tmpRect, 28f, 28f, perimeterGlowPaint)
            canvas.drawRoundRect(tmpRect, 28f, 28f, perimeterPaint)

            val bounds = target
            if (bounds != null && !paused) {
                canvas.drawRoundRect(bounds, 18f, 18f, targetFillPaint)
                canvas.drawRoundRect(bounds, 18f, 18f, targetStrokePaint)
            }

            val text = label?.takeIf { it.isNotBlank() } ?: return
            val padX = 32f
            val padY = 20f
            val textWidth = chipTextPaint.measureText(text)
            val chipTop = statusBarInset() + 16f
            val chipLeft = ((w - textWidth) / 2f - padX).coerceAtLeast(24f)
            val chipRight = (chipLeft + textWidth + padX * 2f).coerceAtMost(w - 24f)
            val chipBottom = chipTop + chipTextPaint.textSize + padY * 2f
            tmpRect.set(chipLeft, chipTop, chipRight, chipBottom)
            canvas.drawRoundRect(tmpRect, 24f, 24f, chipBgPaint)
            val textX = chipLeft + padX
            val textY = chipTop + padY + chipTextPaint.textSize * 0.8f
            canvas.drawText(text, textX, textY, chipTextPaint)
        }

        private fun statusBarInset(): Float {
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            val px = if (resId > 0) resources.getDimensionPixelSize(resId) else 48
            return px.toFloat()
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.isVisibleToUser = false
            info.isImportantForAccessibility = false
        }
    }

    companion object {
        private const val TAG = "ActionOverlay"
        const val HIDE_DELAY_MS = 450L
        const val PROBE_DURATION_MS = 2500L
        const val PROBE_LABEL = "Проверка подсветки"
        private const val PROBE_LEFT = 80
        private const val PROBE_TOP = 320
        private const val PROBE_RIGHT = 640
        private const val PROBE_BOTTOM = 520

        private const val COLOR_RUNNING = 0xFF4EA4F6.toInt()
        private const val COLOR_RUNNING_GLOW = 0x994EA4F6.toInt()
        private const val COLOR_PAUSED = 0xFFF5A524.toInt()
        private const val COLOR_PAUSED_GLOW = 0x99F5A524.toInt()
        private const val COLOR_TARGET_FILL = 0x554EA4F6
        private const val COLOR_TARGET_STROKE = 0xEE4EA4F6.toInt()
        private const val COLOR_CHIP_BG = 0xF01E2C3A.toInt()
        private const val COLOR_CHIP_TEXT = 0xFFFFFFFF.toInt()
    }
}

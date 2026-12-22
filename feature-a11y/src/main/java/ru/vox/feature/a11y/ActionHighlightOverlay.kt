package ru.vox.feature.a11y

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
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
 */
class ActionHighlightOverlay(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var attached = false
    private var view: HighlightView? = null
    private var hideRunnable: Runnable? = null

    fun attach() {
        if (attached) return
        val highlight = HighlightView(appContext)
        highlight.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        highlight.isFocusable = false
        highlight.isClickable = false
        highlight.isFocusableInTouchMode = false
        if (Build.VERSION.SDK_INT >= 26) {
            highlight.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "VoxActionHighlight"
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
            VoxDebugLog.i(TAG, "overlay attached")
        }.onFailure {
            VoxDebugLog.e(TAG, "overlay attach failed: ${it.message}")
        }
    }

    fun detach() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null
        val current = view
        view = null
        attached = false
        if (current != null) {
            runCatching { windowManager.removeView(current) }
            VoxDebugLog.i(TAG, "overlay detached")
        }
    }

    fun render(state: OverlayHighlightState) {
        mainHandler.post {
            if (!state.visible) {
                scheduleHide()
                return@post
            }
            cancelHide()
            if (!attached) attach()
            view?.applyState(state)
            VoxDebugLog.d(
                TAG,
                "render paused=${state.paused} label=${state.label} " +
                    "bounds=[${state.left},${state.top},${state.right},${state.bottom}]",
            )
        }
    }

    fun hideSoon(delayMs: Long = HIDE_DELAY_MS) {
        mainHandler.post { scheduleHide(delayMs) }
    }

    private fun scheduleHide(delayMs: Long = HIDE_DELAY_MS) {
        cancelHide()
        val runnable = Runnable {
            view?.clearVisual()
            detach()
        }
        hideRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelHide() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null
    }

    private class HighlightView(context: Context) : View(context) {
        private val perimeterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 10f
            color = COLOR_RUNNING
        }
        private val perimeterGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 22f
            color = COLOR_RUNNING_GLOW
        }
        private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_TARGET_FILL
        }
        private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = COLOR_TARGET_STROKE
        }
        private val chipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_CHIP_BG
        }
        private val chipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_CHIP_TEXT
            textSize = 36f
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

            val inset = 8f
            tmpRect.set(inset, inset, w - inset, h - inset)
            canvas.drawRoundRect(tmpRect, 28f, 28f, perimeterGlowPaint)
            canvas.drawRoundRect(tmpRect, 28f, 28f, perimeterPaint)

            val bounds = target
            if (bounds != null && !paused) {
                canvas.drawRoundRect(bounds, 18f, 18f, targetFillPaint)
                canvas.drawRoundRect(bounds, 18f, 18f, targetStrokePaint)
            }

            val text = label?.takeIf { it.isNotBlank() } ?: return
            val padX = 28f
            val padY = 18f
            val textWidth = chipTextPaint.measureText(text)
            val chipTop = statusBarInset() + 12f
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

        private const val COLOR_RUNNING = 0xFF4EA4F6.toInt()
        private const val COLOR_RUNNING_GLOW = 0x664EA4F6
        private const val COLOR_PAUSED = 0xFFF5A524.toInt()
        private const val COLOR_PAUSED_GLOW = 0x66F5A524
        private const val COLOR_TARGET_FILL = 0x334EA4F6
        private const val COLOR_TARGET_STROKE = 0xCC4EA4F6.toInt()
        private const val COLOR_CHIP_BG = 0xE61E2C3A.toInt()
        private const val COLOR_CHIP_TEXT = 0xFFFFFFFF.toInt()
    }
}

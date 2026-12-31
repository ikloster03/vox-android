package ru.vox.feature.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import ru.vox.core.debug.VoxDebugLog

/**
 * Small touchable stop control shown together with [ActionHighlightOverlay].
 * Lives in its own `TYPE_ACCESSIBILITY_OVERLAY` so the highlight window can stay
 * non-touchable while this button remains tappable / TalkBack-reachable.
 */
class ActionStopOverlay(
    private val hostContext: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager =
        hostContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density: Float = run {
        val dm: DisplayMetrics = hostContext.resources.displayMetrics
        if (dm.density > 0f) dm.density else 2f
    }

    private var attached = false
    private var root: FrameLayout? = null
    private var button: StopButtonView? = null

    @Volatile
    private var sessionVisible = false

    @Volatile
    private var suppressed = false

    fun show() {
        runOnMain {
            sessionVisible = true
            if (suppressed) {
                applyVisibilityLocked()
                return@runOnMain
            }
            ensureAttachedLocked()
            applyVisibilityLocked()
        }
    }

    fun hide() {
        runOnMain { hideImmediateLocked() }
    }

    fun hideImmediate() {
        runOnMain { hideImmediateLocked() }
    }

    fun suppressForScreenshot(suppress: Boolean) {
        runOnMain {
            suppressed = suppress
            applyVisibilityLocked()
        }
    }

    fun isSessionVisible(): Boolean = sessionVisible

    fun isAttached(): Boolean = attached

    fun detach() {
        runOnMain { detachLocked() }
    }

    private fun hideImmediateLocked() {
        sessionVisible = false
        detachLocked()
    }

    private fun ensureAttachedLocked() {
        if (attached) return
        val isService = hostContext is AccessibilityService
        val isAppCtx = hostContext.applicationContext === hostContext
        if (!ActionStopOverlayPolicy.isValidOverlayHostContext(isService, isAppCtx)) {
            VoxDebugLog.e(
                TAG,
                "skip attach — invalid host " +
                    ActionOverlayWindowPolicy.describeHostContext(
                        hostContext.javaClass.name,
                        isService,
                        isAppCtx,
                    ),
            )
            return
        }

        val themed = runCatching {
            ContextThemeWrapper(hostContext, android.R.style.Theme_DeviceDefault_NoActionBar)
        }.getOrDefault(hostContext)

        val container = runCatching { FrameLayout(themed) }.getOrElse {
            VoxDebugLog.e(TAG, "FrameLayout create failed: ${it.javaClass.simpleName}: ${it.message}")
            return
        }
        val stop = runCatching { StopButtonView(themed) }.getOrElse {
            VoxDebugLog.e(TAG, "StopButtonView create failed: ${it.javaClass.simpleName}: ${it.message}")
            return
        }

        val label = ActionStopOverlayPolicy.talkBackLabel(localeIsRu())
        stop.contentDescription = label
        stop.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        stop.isClickable = true
        stop.isFocusable = true
        stop.isEnabled = true
        stop.setOnClickListener {
            VoxDebugLog.i(TAG, "stop clicked")
            // Mark own action so the click event cannot race into auto-pause.
            VoxActionMarker.markVoxAction()
            ActionAutomationHooks.onStopRequested()
        }

        val sizePx = (ActionStopOverlayPolicy.BUTTON_SIZE_DP * density)
            .toInt()
            .coerceAtLeast((ActionStopOverlayPolicy.MIN_TOUCH_DP * density).toInt())
        val lp = FrameLayout.LayoutParams(sizePx, sizePx)
        container.addView(stop, lp)

        val flags = ActionStopOverlayPolicy.combineWindowFlags(
            flagNotFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            flagNotTouchModal = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            flagLayoutInScreen = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        )
        val margin = (ActionStopOverlayPolicy.EDGE_MARGIN_DP * density).toInt().coerceAtLeast(0)
        val navGap = (ActionStopOverlayPolicy.NAV_GAP_DP * density).toInt().coerceAtLeast(0)
        val params = runCatching {
            WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                x = margin
                y = margin + navGap
                title = ActionStopOverlayPolicy.WINDOW_TITLE
                packageName = hostContext.packageName
                windowAnimations = ActionStopOverlayPolicy.WINDOW_ANIMATIONS
                if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode =
                        ActionStopOverlayPolicy.layoutInDisplayCutoutMode(Build.VERSION.SDK_INT)
                }
                if (ActionStopOverlayPolicy.shouldClearFitInsetsTypes(Build.VERSION.SDK_INT)) {
                    fitInsetsTypes = 0
                }
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "LayoutParams failed: ${it.javaClass.simpleName}: ${it.message}")
            return
        }

        runCatching {
            windowManager.addView(container, params)
            root = container
            button = stop
            attached = true
            refineInsetsLocked(container, params, sizePx)
            VoxDebugLog.i(TAG, "attach ok title=${ActionStopOverlayPolicy.WINDOW_TITLE}")
        }.onFailure {
            attached = false
            root = null
            button = null
            VoxDebugLog.e(TAG, "attach failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun refineInsetsLocked(
        container: FrameLayout,
        params: WindowManager.LayoutParams,
        sizePx: Int,
    ) {
        container.setOnApplyWindowInsetsListener { v, insets ->
            val bottom = insetBottomPx(insets)
            val end = insetEndPx(insets)
            val dm = hostContext.resources.displayMetrics
            val layout = ActionStopOverlayPolicy.layoutBottomEnd(
                screenW = dm.widthPixels.toFloat(),
                screenH = dm.heightPixels.toFloat(),
                density = density,
                insetBottom = bottom.toFloat(),
                insetEnd = end.toFloat(),
            )
            params.width = layout.size.toInt().coerceAtLeast(1)
            params.height = layout.size.toInt().coerceAtLeast(1)
            params.x = layout.marginEnd.toInt().coerceAtLeast(0)
            params.y = layout.marginBottom.toInt().coerceAtLeast(0)
            runCatching { windowManager.updateViewLayout(v, params) }
                .onFailure { VoxDebugLog.w(TAG, "updateViewLayout failed: ${it.message}") }
            insets
        }
        container.requestApplyInsets()
        // Apply a first-pass layout even before insets arrive (tiny-screen safe).
        val dm = hostContext.resources.displayMetrics
        val layout = ActionStopOverlayPolicy.layoutBottomEnd(
            screenW = dm.widthPixels.toFloat().coerceAtLeast(sizePx.toFloat()),
            screenH = dm.heightPixels.toFloat().coerceAtLeast(sizePx.toFloat()),
            density = density,
            insetBottom = 0f,
            insetEnd = 0f,
        )
        params.x = layout.marginEnd.toInt().coerceAtLeast(0)
        params.y = layout.marginBottom.toInt().coerceAtLeast(0)
    }

    private fun insetBottomPx(insets: WindowInsets): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            return try {
                insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout(),
                ).bottom
            } catch (_: Throwable) {
                0
            }
        }
        @Suppress("DEPRECATION")
        return insets.systemWindowInsetBottom
    }

    private fun insetEndPx(insets: WindowInsets): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            return try {
                insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                ).right
            } catch (_: Throwable) {
                0
            }
        }
        @Suppress("DEPRECATION")
        return insets.systemWindowInsetRight
    }

    private fun applyVisibilityLocked() {
        val show = ActionStopOverlayPolicy.shouldShowStop(sessionVisible, suppressed)
        if (show) {
            if (!attached) ensureAttachedLocked()
            root?.visibility = View.VISIBLE
            button?.visibility = View.VISIBLE
        } else if (attached) {
            // Fully detach when not wanted — matches highlight instant-hide contract.
            detachLocked()
        }
    }

    private fun detachLocked() {
        val current = root
        root = null
        button = null
        val wasAttached = attached
        attached = false
        if (current != null) {
            runCatching { windowManager.removeViewImmediate(current) }
                .recoverCatching { windowManager.removeView(current) }
                .onFailure {
                    VoxDebugLog.e(TAG, "detach removeView failed: ${it.message}")
                }
            VoxDebugLog.i(TAG, "detach ok wasAttached=$wasAttached")
        }
    }

    private fun localeIsRu(): Boolean {
        val lang = try {
            hostContext.resources.configuration.locales[0]?.language
        } catch (_: Throwable) {
            Locale.getDefault().language
        } ?: Locale.getDefault().language
        return lang.startsWith("ru", ignoreCase = true)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private class StopButtonView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = withAlpha(
                ActionStopOverlayPolicy.COLOR_FOREST,
                ActionStopOverlayPolicy.FILL_ALPHA,
            )
        }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density * 1.5f
            color = withAlpha(ActionStopOverlayPolicy.COLOR_LEAF, 0.55f)
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = withAlpha(
                ActionStopOverlayPolicy.COLOR_ICON,
                ActionStopOverlayPolicy.ICON_ALPHA,
            )
        }
        private val iconRect = RectF()

        override fun onDraw(canvas: Canvas) {
            try {
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val cx = w / 2f
                val cy = h / 2f
                val r = min(w, h) / 2f
                canvas.drawCircle(cx, cy, r - rimPaint.strokeWidth, fillPaint)
                canvas.drawCircle(cx, cy, r - rimPaint.strokeWidth / 2f, rimPaint)
                val icon = r * 0.42f
                iconRect.set(cx - icon / 2f, cy - icon / 2f, cx + icon / 2f, cy + icon / 2f)
                val corner = max(2f, icon * 0.18f)
                canvas.drawRoundRect(iconRect, corner, corner, iconPaint)
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "onDraw failed: ${t.javaClass.simpleName}: ${t.message}")
            }
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.isClickable = true
            info.isEnabled = true
            info.className = android.widget.Button::class.java.name
            if (contentDescription.isNullOrBlank()) {
                info.contentDescription = try {
                    context.getString(R.string.action_overlay_stop_a11y)
                } catch (_: Resources.NotFoundException) {
                    ActionStopOverlayPolicy.TALKBACK_LABEL_RU
                }
            }
            if (Build.VERSION.SDK_INT >= 21) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
            }
        }
    }

    companion object {
        private const val TAG = "ActionOverlay"

        private fun withAlpha(color: Int, alpha: Float): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            return (color and 0x00FFFFFF) or (a shl 24)
        }
    }
}

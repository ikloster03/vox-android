package ru.vox.feature.a11y

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.DisplayCutout
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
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
 * Non-interactive accessibility overlay: animated emerald perimeter glow,
 * optional target highlight, bottom status pill (DroidPod-style, Vox palette).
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
    private val density: Float = run {
        val dm: DisplayMetrics = hostContext.resources.displayMetrics
        if (dm.density > 0f) dm.density else 2f
    }

    private var attached = false
    private var view: HighlightView? = null
    private var hideRunnable: Runnable? = null

    /** Session wants the chrome visible (independent of screenshot suppress). */
    @Volatile
    private var sessionVisible = false

    @Volatile
    private var suppressedHint = false
    private var suppressed = false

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

            // AccessibilityService context often has no theme; HyperOS/API 36 can
            // crash View construction / first layout without a DeviceDefault wrapper.
            val themedContext = runCatching {
                ContextThemeWrapper(hostContext, android.R.style.Theme_DeviceDefault_NoActionBar)
            }.getOrDefault(hostContext)

            val highlight = runCatching { HighlightView(themedContext) }.getOrElse {
                VoxDebugLog.e(
                    TAG,
                    "HighlightView create failed: ${it.javaClass.simpleName}: ${it.message}",
                )
                return@runOnMain
            }
            runCatching {
                highlight.importantForAccessibility =
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                highlight.isFocusable = false
                highlight.isClickable = false
                highlight.isFocusableInTouchMode = false
                highlight.isEnabled = false
                if (Build.VERSION.SDK_INT >= 26) {
                    highlight.importantForAutofill =
                        View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                }
            }.onFailure {
                VoxDebugLog.w(TAG, "HighlightView flags failed: ${it.message}")
            }

            val flags = ActionOverlayWindowPolicy.combineWindowFlags(
                flagNotTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                flagNotFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                flagNotTouchModal = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                flagLayoutInScreen = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                flagLayoutNoLimits = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            val params = runCatching {
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    flags,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    title = ActionOverlayWindowPolicy.WINDOW_TITLE
                    packageName = hostContext.packageName
                    windowAnimations = ActionOverlayWindowPolicy.WINDOW_ANIMATIONS
                    if (Build.VERSION.SDK_INT >= 28) {
                        layoutInDisplayCutoutMode =
                            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(Build.VERSION.SDK_INT)
                    }
                    if (ActionOverlayWindowPolicy.shouldClearFitInsetsTypes(Build.VERSION.SDK_INT)) {
                        fitInsetsTypes = 0
                    }
                }
            }.getOrElse {
                VoxDebugLog.e(
                    TAG,
                    "LayoutParams failed: ${it.javaClass.simpleName}: ${it.message}",
                )
                return@runOnMain
            }

            runCatching {
                windowManager.addView(highlight, params)
                view = highlight
                attached = true
                highlight.visibility =
                    if (ActionOverlaySuppressPolicy.effectiveVisible(sessionVisible, suppressed)) {
                        View.VISIBLE
                    } else {
                        View.INVISIBLE
                    }
                highlight.invalidate()
                VoxDebugLog.i(
                    TAG,
                    "attach ok type=TYPE_ACCESSIBILITY_OVERLAY canvasEdge=true " +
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
        sessionVisible = false
        val current = view
        if (current != null) {
            current.stopAnimation()
            current.clearVisual()
        }
        view = null
        val wasAttached = attached
        attached = false
        if (current != null) {
            runCatching { windowManager.removeViewImmediate(current) }
                .recoverCatching { windowManager.removeView(current) }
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
            runCatching {
                if (!state.visible || state.paused) {
                    VoxDebugLog.i(TAG, "hide requested — detach immediate")
                    hideImmediateLocked()
                    return@runCatching
                }
                cancelHide()
                sessionVisible = true
                if (!attached) attach()
                val current = view
                if (current == null) {
                    VoxDebugLog.e(TAG, "show skipped — view not attached")
                    return@runCatching
                }
                current.applyState(state)
                current.visibility =
                    if (ActionOverlaySuppressPolicy.effectiveVisible(sessionVisible, suppressed)) {
                        View.VISIBLE
                    } else {
                        View.INVISIBLE
                    }
                if (current.visibility == View.VISIBLE) {
                    current.pulseActionEnergy()
                    current.postInvalidateOnAnimation()
                }
                VoxDebugLog.i(
                    TAG,
                    "show paused=${state.paused} label=${state.label} " +
                        "bounds=[${state.left},${state.top},${state.right},${state.bottom}]",
                )
            }.onFailure {
                VoxDebugLog.e(
                    TAG,
                    "render failed: ${it.javaClass.simpleName}: ${it.message}",
                )
                runCatching { hideImmediateLocked() }
            }
        }
    }

    fun hideSoon(delayMs: Long = HIDE_DELAY_MS) {
        mainHandler.post { scheduleHide(delayMs) }
    }

    /** Fully remove the overlay View from WindowManager (no fade-out linger). */
    fun hideImmediate() {
        runOnMain { hideImmediateLocked() }
    }

    private fun hideImmediateLocked() {
        cancelHide()
        sessionVisible = false
        view?.stopAnimation()
        view?.clearVisual()
        detachLocked()
    }

    /**
     * Blanks the overlay while a vision screenshot captures so glow/pill never
     * pollute the JPEG. Restores visibility only if the session still wants chrome.
     */
    fun suppressForScreenshot(suppress: Boolean) {
        suppressedHint = suppress
        val wasAttached = booleanArrayOf(false)
        val apply = Runnable {
            suppressed = suppress
            wasAttached[0] = attached
            val current = view
            if (current != null && attached) {
                if (suppress) {
                    current.stopAnimation()
                    current.visibility = View.INVISIBLE
                } else if (ActionOverlaySuppressPolicy.effectiveVisible(sessionVisible, false)) {
                    current.visibility = View.VISIBLE
                    current.postInvalidateOnAnimation()
                } else {
                    current.visibility = View.INVISIBLE
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            apply.run()
            latch.countDown()
        }
        try {
            if (
                latch.await(300, TimeUnit.MILLISECONDS) &&
                suppress &&
                wasAttached[0]
            ) {
                Thread.sleep(ActionOverlaySuppressPolicy.POST_SUPPRESS_SETTLE_MS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    fun isSessionVisible(): Boolean = sessionVisible

    fun isSuppressed(): Boolean = suppressedHint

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
            view?.stopAnimation()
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

    private fun dp(v: Float): Float = v * density

    private inner class HighlightView(context: Context) : View(context) {
        private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val edgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_TARGET_FILL
        }
        private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2f)
            color = COLOR_TARGET_STROKE
        }
        private val labelFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val labelRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1f)
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PILL_TEXT
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = sp(12.5f)
        }

        private val edgePath = Path()
        private val segPath = Path()
        private val edgeMeasure = PathMeasure()
        private val radii = FloatArray(4)
        private val radii8 = FloatArray(8)
        private val insetScratch = IntArray(3)
        private val locOnScreen = IntArray(2)

        private var geometryDirty = true
        private var edgePathDirty = true
        private var labelDirty = true
        private var geoW = 0
        private var geoH = 0
        private var perimeterLayout =
            ActionOverlayGeometry.buildPerimeter(1f, 1f, FloatArray(4) { dp(16f) }, dp(18f))
        private var insetTop = 0f
        private var insetBottom = 0f
        private var idleFrameDelayMs = 0L

        private var labelText: String = ""
        private var labelBaselineShift = 0f
        // Placeholder until onSizeChanged / first draw — layoutPill must tolerate tiny sizes.
        private var pillLayout = ActionOverlayGeometry.layoutPill(
            screenW = 0f,
            screenH = 0f,
            pillWidth = 0f,
            density = density,
            insetTop = 0f,
            insetBottom = 0f,
        )
        private var labelMode = ActionOverlayGeometry.LABEL_BOTTOM
        private var labelLift = 0f
        private var labelFromMode = ActionOverlayGeometry.LABEL_BOTTOM
        private var labelFromLift = 0f
        private var labelMoveAt = 0L
        private var labelShownTop = Float.NaN
        private var enterAt = 0L

        private var target: RectF? = null
        private var animating = false
        private var shownAt = 0L
        private var lastFrameAt = 0L
        private var presence = 0f
        private var energy = 0f
        private var activeUntil = 0L
        private var inFlight = false

        private var edgeRuntime: Shader? = null
        private var edgeRuntimeFailed = false
        private var edgeUniformsDirty = true

        init {
            val fm = labelPaint.fontMetrics
            labelBaselineShift = -(fm.ascent + fm.descent) / 2f
        }

        fun applyState(state: OverlayHighlightState) {
            val nextLabel = state.label?.trim()?.takeIf { it.isNotEmpty() }
                ?: defaultControllingLabel()
            if (nextLabel != labelText) {
                labelText = nextLabel
                labelDirty = true
            }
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
            if (shownAt == 0L) {
                shownAt = SystemClock.uptimeMillis()
                enterAt = shownAt
                presence = 0f
            }
            animating = true
            invalidate()
        }

        fun pulseActionEnergy() {
            val now = SystemClock.uptimeMillis()
            inFlight = true
            activeUntil = max(activeUntil, now + ACTION_MIN_MS)
        }

        fun clearVisual() {
            labelText = ""
            target = null
            labelDirty = true
            presence = 0f
            energy = 0f
            shownAt = 0L
            enterAt = 0L
            invalidate()
        }

        fun stopAnimation() {
            animating = false
            inFlight = false
            // onDraw early-returns when !animating; pending invalidate posts become no-ops.
        }

        override fun onDetachedFromWindow() {
            stopAnimation()
            super.onDetachedFromWindow()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            geometryDirty = true
            edgePathDirty = true
            labelDirty = true
            edgeUniformsDirty = true
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            geometryDirty = true
            labelDirty = true
            edgeUniformsDirty = true
            return super.onApplyWindowInsets(insets)
        }

        override fun onDraw(canvas: Canvas) {
            // NEVER let overlay drawing kill the AccessibilityService process
            // (Xiaomi HyperOS / API 36: AGSL / RoundedCorner / theme crashes).
            try {
                drawFrame(canvas)
            } catch (t: Throwable) {
                edgeRuntimeFailed = true
                edgeRuntime = null
                edgePaint.shader = null
                VoxDebugLog.e(
                    TAG,
                    "onDraw failed — canvas fallback only: " +
                        "${t.javaClass.simpleName}: ${t.message}",
                )
                runCatching {
                    val w = width
                    val h = height
                    if (w > 0 && h > 0 && animating && !suppressed) {
                        drawEdgeFallback(canvas, w, h, 1f, 0f)
                    }
                }.onFailure {
                    animating = false
                    VoxDebugLog.e(TAG, "canvas fallback also failed: ${it.message}")
                }
            }
        }

        private fun drawFrame(canvas: Canvas) {
            if (!animating || suppressed) return
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            updateGeometry(w, h)
            layoutLabel(w, h)
            getLocationOnScreen(locOnScreen)

            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrameAt == 0L) {
                0.016f
            } else {
                min(0.1f, max(0f, (now - lastFrameAt) / 1000f))
            }
            lastFrameAt = now
            resolveLabelPosition()

            presence = min(1f, presence + dt * 1000f / FADE_IN_MS)
            val alpha = ActionOverlayGeometry.smooth(presence)

            if (now >= activeUntil) inFlight = false
            val acting = inFlight || now < activeUntil
            val targetE = if (acting) 1f else 0f
            val tau = if (targetE > energy) ENERGY_RISE_SEC else ENERGY_FALL_SEC
            energy += (targetE - energy) * (1f - exp((-dt / tau).toDouble()).toFloat())
            if (!acting && energy < 0.01f) energy = 0f

            val elapsed = if (shownAt == 0L) 0L else now - shownAt
            val head = ActionOverlayGeometry.shimmerHead(
                elapsedMs = elapsed,
                perimeter = perimeterLayout.perimeter,
                headOrigin = perimeterLayout.headOrigin,
            )

            drawEdge(canvas, w, h, alpha, head)
            drawTarget(canvas, alpha)
            val labelMoving = drawLabel(canvas, now, alpha)

            if (!animating || suppressed) return
            if (presence < 1f || labelMoving || idleFrameDelayMs <= 0L) {
                postInvalidateOnAnimation()
            } else {
                postInvalidateDelayed(idleFrameDelayMs)
            }
        }

        private fun drawTarget(canvas: Canvas, alpha: Float) {
            val bounds = target ?: return
            if (alpha <= 0.001f) return
            targetFillPaint.alpha = (0x33 * alpha).toInt().coerceIn(0, 255)
            targetStrokePaint.alpha = (0xCC * alpha).toInt().coerceIn(0, 255)
            val r = dp(12f)
            canvas.drawRoundRect(bounds, r, r, targetFillPaint)
            canvas.drawRoundRect(bounds, r, r, targetStrokePaint)
        }

        private fun drawEdge(canvas: Canvas, w: Int, h: Int, alpha: Float, head: Float) {
            if (alpha <= 0.001f) return
            // AGSL RuntimeShader has caused hard process kills on Xiaomi HyperOS /
            // Android 16 (API 36) inside TYPE_ACCESSIBILITY_OVERLAY — Java try/catch
            // cannot catch native GPU faults. Canvas PathMeasure is the production path.
            if (
                ENABLE_AGSL_EDGE &&
                Build.VERSION.SDK_INT >= 33 &&
                !edgeRuntimeFailed &&
                canvas.isHardwareAccelerated
            ) {
                try {
                    if (edgeRuntime == null) {
                        edgeRuntime = Api33.create()
                        edgeUniformsDirty = true
                    }
                    val shader = edgeRuntime ?: return
                    if (edgeUniformsDirty) {
                        edgeUniformsDirty = false
                        Api33.setGeometry(
                            shader = shader,
                            w = w.toFloat(),
                            h = h.toFloat(),
                            radii = radii,
                            pRadii = perimeterLayout.pRadii,
                            edgeStart = perimeterLayout.edgeStart,
                            arcStart = perimeterLayout.arcStart,
                            perimeter = max(1f, perimeterLayout.perimeter),
                            span = max(
                                1f,
                                perimeterLayout.perimeter * ActionOverlayGeometry.SHIMMER_SPAN,
                            ),
                            density = max(0.5f, density),
                        )
                    }
                    Api33.setFrame(shader, head, alpha, energy)
                    edgePaint.shader = shader
                    val maxR = max(max(radii[0], radii[1]), max(radii[2], radii[3]))
                    val band = min(
                        min(w, h) / 2f,
                        maxR * 0.2929f + dp(ActionOverlayGeometry.HALO_HI_DP + 2f),
                    ).coerceAtLeast(1f)
                    canvas.drawRect(0f, 0f, w.toFloat(), band, edgePaint)
                    canvas.drawRect(0f, h - band, w.toFloat(), h.toFloat(), edgePaint)
                    canvas.drawRect(0f, band, band, h - band, edgePaint)
                    canvas.drawRect(w - band, band, w.toFloat(), h - band, edgePaint)
                    return
                } catch (t: Throwable) {
                    VoxDebugLog.w(
                        TAG,
                        "edge shader unavailable: ${t.javaClass.simpleName}: ${t.message}",
                    )
                    edgeRuntimeFailed = true
                    edgeRuntime = null
                    edgePaint.shader = null
                }
            }
            drawEdgeFallback(canvas, w, h, alpha, head)
        }

        private fun drawEdgeFallback(canvas: Canvas, w: Int, h: Int, alpha: Float, head: Float) {
            if (edgePathDirty) {
                edgePathDirty = false
                edgePath.rewind()
                edgePath.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radii8, Path.Direction.CW)
                edgeMeasure.setPath(edgePath, true)
            }
            val pathLen = edgeMeasure.length
            val e = energy
            val haloGain = lerp(HALO_ALPHA_HOLD, HALO_ALPHA_ACT, e) / HALO_ALPHA_HOLD
            for (i in FALLBACK_HALO_DP.indices) {
                edgeStroke.strokeWidth = dp(FALLBACK_HALO_DP[i]) * 2f
                edgeStroke.color = withAlpha(COLOR_GLOW_BASE, FALLBACK_HALO_ALPHA[i] * haloGain * alpha)
                canvas.drawPath(edgePath, edgeStroke)
            }
            val coreBase = lerp(CORE_ALPHA_HOLD, CORE_ALPHA_ACT, e)
            edgeStroke.strokeWidth = dp(ActionOverlayGeometry.CORE_DP) * 2f
            edgeStroke.color = withAlpha(COLOR_GLOW_CORE, coreBase * alpha)
            canvas.drawPath(edgePath, edgeStroke)

            if (pathLen <= 1f) return
            val span = pathLen * ActionOverlayGeometry.SHIMMER_SPAN
            val slice = span / FALLBACK_SLICES
            val headD = head / perimeterLayout.perimeter * pathLen
            val coreLift = lerp(CORE_ALPHA_HI_HOLD, CORE_ALPHA_HI_ACT, e) - coreBase
            for (i in 0 until FALLBACK_SLICES) {
                val hl = ActionOverlayGeometry.highlightAt((i + 0.5f) / FALLBACK_SLICES)
                if (hl < 0.02f) continue
                var from = headD - (i + 1) * slice
                from -= kotlin.math.floor((from / pathLen).toDouble()).toFloat() * pathLen
                if (from < 0f) from += pathLen
                segPath.rewind()
                val to = from + slice
                if (to <= pathLen) {
                    edgeMeasure.getSegment(from, to, segPath, true)
                } else {
                    edgeMeasure.getSegment(from, pathLen, segPath, true)
                    edgeMeasure.getSegment(0f, to - pathLen, segPath, true)
                }
                edgeStroke.strokeWidth = dp(ActionOverlayGeometry.HALO_HI_DP) * 1.2f
                edgeStroke.color = withAlpha(COLOR_GLOW_HI, 0.30f * hl * alpha)
                canvas.drawPath(segPath, edgeStroke)
                edgeStroke.strokeWidth = dp(ActionOverlayGeometry.CORE_DP) * 2f
                edgeStroke.color = withAlpha(COLOR_GLOW_CORE_HI, coreLift * hl * alpha)
                canvas.drawPath(segPath, edgeStroke)
            }
        }

        private fun drawLabel(canvas: Canvas, now: Long, masterAlpha: Float): Boolean {
            if (labelText.isEmpty()) return false
            val enter = easeOutCubic((now - enterAt) / FADE_IN_MS.toFloat())
            var a = masterAlpha * enter
            var slide = (1f - enter) * dp(8f)
            var moving = enter < 1f
            var top = ActionOverlayGeometry.pillRestTop(pillLayout, labelMode, labelLift)
            if (labelMoveAt > 0L) {
                val el = now - labelMoveAt
                val from = ActionOverlayGeometry.pillRestTop(pillLayout, labelFromMode, labelFromLift)
                if (kotlin.math.abs(top - from) <= dp(ActionOverlayGeometry.LABEL_LIFT_MAX_DP) + dp(4f)) {
                    if (el < LABEL_LIFT_MS) {
                        top = lerp(from, top, easeOutCubic(el / LABEL_LIFT_MS.toFloat()))
                        moving = true
                    } else {
                        labelMoveAt = 0L
                    }
                } else if (el < LABEL_FLIP_OUT_MS) {
                    top = from
                    a *= 1f - el / LABEL_FLIP_OUT_MS.toFloat()
                    moving = true
                } else if (el < LABEL_FLIP_OUT_MS + LABEL_FLIP_IN_MS) {
                    val k = easeOutCubic(
                        (el - LABEL_FLIP_OUT_MS) / LABEL_FLIP_IN_MS.toFloat(),
                    )
                    a *= k
                    slide = (1f - k) * dp(6f)
                    moving = true
                } else {
                    labelMoveAt = 0L
                }
            }
            labelShownTop = top
            if (a <= 0.004f) return moving

            val r = pillLayout
            val dy = if (top < pillLayout.bottomTop - dp(ActionOverlayGeometry.LABEL_LIFT_MAX_DP) - dp(4f)) {
                -slide
            } else {
                slide
            }
            val l = r.left
            val t = top + dy
            val rr = r.left + r.width
            val b = t + r.height
            val cy = (t + b) / 2f
            val radius = (b - t) / 2f

            labelFill.color = withAlpha(0xFF000000.toInt(), 0.16f * a)
            canvas.drawRoundRect(l, t + dp(1.5f), rr, b + dp(1.5f), radius, radius, labelFill)
            labelFill.color = withAlpha(COLOR_PILL_FILL, 0.90f * a)
            canvas.drawRoundRect(l, t, rr, b, radius, radius, labelFill)
            val half = labelRim.strokeWidth / 2f
            labelRim.color = withAlpha(0xFFFFFFFF.toInt(), 0.16f * a)
            canvas.drawRoundRect(
                l + half,
                t + half,
                rr - half,
                b - half,
                radius - half,
                radius - half,
                labelRim,
            )

            val dotR = dp(3.5f)
            val dotX = l + dp(12f) + dotR
            if (energy > 0.01f) {
                dotPaint.color = withAlpha(COLOR_PILL_DOT, 0.28f * energy * a)
                canvas.drawCircle(dotX, cy, dotR + dp(2.5f) * energy, dotPaint)
            }
            dotPaint.color = withAlpha(COLOR_PILL_DOT, a)
            canvas.drawCircle(dotX, cy, dotR, dotPaint)

            labelPaint.color = withAlpha(COLOR_PILL_TEXT, 0.97f * a)
            canvas.drawText(labelText, l + dp(27f), cy + labelBaselineShift, labelPaint)
            return moving
        }

        private fun updateGeometry(w: Int, h: Int) {
            val insets = rootWindowInsets
            if (!geometryDirty && geoW == w && geoH == h) {
                // Still refresh insets-driven bottom when IME changes.
            } else {
                geometryDirty = false
                geoW = w
                geoH = h
                edgePathDirty = true
                edgeUniformsDirty = true
                labelDirty = true

                val fallback = resourceCornerRadius()
                val raw = FloatArray(4)
                var fromSystem = false
                if (Build.VERSION.SDK_INT >= 31 && insets != null) {
                    fromSystem = runCatching { Api31.readCornerRadii(insets, raw) }
                        .onFailure {
                            VoxDebugLog.w(
                                TAG,
                                "RoundedCorner read failed: ${it.javaClass.simpleName}: ${it.message}",
                            )
                        }
                        .getOrDefault(false)
                }
                val clamped = ActionOverlayGeometry.clampCornerRadii(
                    raw = if (fromSystem) raw else FloatArray(4),
                    width = w.toFloat(),
                    height = h.toFloat(),
                    fallbackPx = fallback,
                )
                for (i in 0 until 4) radii[i] = clamped[i]
                // radii8 for Path.addRoundRect: TL-x, TL-y, TR-x, TR-y, BR-x, BR-y, BL-x, BL-y
                radii8[0] = radii[0]; radii8[1] = radii[0]
                radii8[2] = radii[1]; radii8[3] = radii[1]
                radii8[4] = radii[2]; radii8[5] = radii[2]
                radii8[6] = radii[3]; radii8[7] = radii[3]

                perimeterLayout = ActionOverlayGeometry.buildPerimeter(
                    width = w.toFloat(),
                    height = h.toFloat(),
                    radii = radii,
                    haloPx = dp(ActionOverlayGeometry.HALO_DP),
                )
            }

            var top = dimenPx("status_bar_height")
            var bottom = dimenPx("navigation_bar_height")
            var ime = 0f
            if (Build.VERSION.SDK_INT >= 30 && insets != null) {
                try {
                    Api30.readInsets(insets, insetScratch)
                    top = max(insetScratch[0].toFloat(), top)
                    bottom = max(insetScratch[1].toFloat(), bottom)
                    ime = insetScratch[2].toFloat()
                } catch (_: Throwable) {
                }
            }
            if (insets != null) {
                val cutout: DisplayCutout? = insets.displayCutout
                if (cutout != null) top = max(top, cutout.safeInsetTop.toFloat())
            }
            insetTop = top
            insetBottom = max(bottom, ime)

            var rate = 60f
            val display: Display? = display
            if (display != null && display.refreshRate >= 30f) rate = display.refreshRate
            val stride = max(1, kotlin.math.round(rate / HOLD_FPS).toInt())
            idleFrameDelayMs = if (stride <= 1) {
                0L
            } else {
                max(1L, ((stride - 0.5f) * 1000f / rate).toLong())
            }
        }

        private fun layoutLabel(w: Int, h: Int) {
            if (!labelDirty) return
            labelDirty = false
            if (labelText.isBlank()) {
                labelText = defaultControllingLabel()
            }
            val padL = dp(12f)
            val dot = dp(7f)
            val gap = dp(8f)
            val padR = dp(14f)
            val fixed = padL + dot + gap + padR
            val maxPill = ActionOverlayGeometry.maxPillWidthPx(w.toFloat(), density)
            val maxText = max(dp(40f), maxPill - fixed)
            val clipped = TextUtils.ellipsize(
                labelText,
                labelPaint,
                maxText,
                TextUtils.TruncateAt.END,
            ).toString()
            labelText = clipped
            val labelW = fixed + labelPaint.measureText(labelText)
            pillLayout = ActionOverlayGeometry.layoutPill(
                screenW = w.toFloat(),
                screenH = h.toFloat(),
                pillWidth = labelW,
                density = density,
                insetTop = insetTop,
                insetBottom = insetBottom,
            )
        }

        private fun resolveLabelPosition() {
            val bounds = target ?: run {
                if (labelMode != ActionOverlayGeometry.LABEL_BOTTOM || labelLift != 0f) {
                    labelFromMode = labelMode
                    labelFromLift = labelLift
                    labelMode = ActionOverlayGeometry.LABEL_BOTTOM
                    labelLift = 0f
                    labelMoveAt = SystemClock.uptimeMillis()
                }
                return
            }
            // Convert screen-space tracker bounds into view-local if needed.
            val localL = bounds.left - locOnScreen[0]
            val localT = bounds.top - locOnScreen[1]
            val localR = bounds.right - locOnScreen[0]
            val localB = bounds.bottom - locOnScreen[1]
            val dodge = ActionOverlayGeometry.resolvePillDodge(
                pill = pillLayout,
                targetLeft = localL,
                targetTop = localT,
                targetRight = localR,
                targetBottom = localB,
                density = density,
            )
            if (
                dodge.mode == labelMode &&
                ActionOverlayGeometry.approxEqual(dodge.lift, labelLift, dp(2f))
            ) {
                return
            }
            if (labelMoveAt > 0L && !labelShownTop.isNaN()) {
                labelFromMode = ActionOverlayGeometry.LABEL_LIFTED
                labelFromLift = pillLayout.bottomTop - labelShownTop
            } else {
                labelFromMode = labelMode
                labelFromLift = labelLift
            }
            labelMode = dodge.mode
            labelLift = dodge.lift
            labelMoveAt = SystemClock.uptimeMillis()
        }

        private fun defaultControllingLabel(): String =
            try {
                context.getString(R.string.action_overlay_controlling)
            } catch (_: Resources.NotFoundException) {
                "Vox is controlling"
            }

        private fun resourceCornerRadius(): Float {
            var r = dimenPx("rounded_corner_radius")
            if (r <= 0f) r = dimenPx("rounded_corner_radius_top")
            return if (r > 0f) r else dp(ActionOverlayGeometry.FALLBACK_CORNER_DP)
        }

        private fun dimenPx(name: String): Float {
            val id = resources.getIdentifier(name, "dimen", "android")
            if (id <= 0) return 0f
            return try {
                resources.getDimensionPixelSize(id).toFloat()
            } catch (_: Resources.NotFoundException) {
                0f
            }
        }

        private fun sp(v: Float): Float {
            val scaled = resources.configuration.fontScale
            val clamped = ActionOverlayGeometry.clampFontScale(scaled)
            return v * density * clamped
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.isVisibleToUser = false
            info.isImportantForAccessibility = false
        }
    }

    private object Api30 {
        fun readInsets(insets: WindowInsets, out: IntArray) {
            val bars = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or
                    WindowInsets.Type.navigationBars() or
                    WindowInsets.Type.displayCutout(),
            )
            out[0] = bars.top
            out[1] = bars.bottom
            out[2] = insets.getInsets(WindowInsets.Type.ime()).bottom
        }
    }

    private object Api31 {
        private val POSITIONS = intArrayOf(
            RoundedCorner.POSITION_TOP_LEFT,
            RoundedCorner.POSITION_TOP_RIGHT,
            RoundedCorner.POSITION_BOTTOM_RIGHT,
            RoundedCorner.POSITION_BOTTOM_LEFT,
        )

        fun readCornerRadii(insets: WindowInsets, out: FloatArray): Boolean {
            var any = false
            for (i in 0 until 4) {
                val rc = insets.getRoundedCorner(POSITIONS[i])
                out[i] = if (rc != null) max(0, rc.radius).toFloat() else 0f
                any = any || out[i] > 0f
            }
            return any
        }
    }

    /** API 33+ AGSL helpers — callers must gate with SDK_INT >= 33. */
    @SuppressLint("NewApi")
    private object Api33 {
        // Emerald AGSL: Leaf/mint palette with arc-length shimmer (premultiplied).
        private val EDGE_AGSL =
            """
            uniform float2 uSize;
            uniform float4 uRadii;
            uniform float4 uPRadii;
            uniform float4 uEdgeStart;
            uniform float4 uArcStart;
            uniform float uPerimeter;
            uniform float uHead;
            uniform float uSpan;
            uniform float uDensity;
            uniform float uAlpha;
            uniform float uEnergy;

            float sdRoundBox(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + float2(r, r);
                return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
            }

            half4 main(float2 fragCoord) {
                float2 hs = uSize * 0.5;
                float2 p = fragCoord - hs;
                float r = p.x < 0.0 ? (p.y < 0.0 ? uRadii.x : uRadii.w)
                                    : (p.y < 0.0 ? uRadii.y : uRadii.z);
                r = min(r, min(hs.x, hs.y));
                float d = -sdRoundBox(p, hs, r);
                float inside = clamp(d + 1.0, 0.0, 1.0);
                d = max(d, 0.0);
                float u = uDensity;
                float e = uEnergy;

                float x = fragCoord.x;
                float y = fragCoord.y;
                float w = uSize.x;
                float h = uSize.y;
                float rTL = uPRadii.x;
                float rTR = uPRadii.y;
                float rBR = uPRadii.z;
                float rBL = uPRadii.w;
                float s = 0.0;
                if (x >= w - rTR && y <= rTR) {
                    s = uArcStart.x + rTR * atan(x - (w - rTR), rTR - y + 0.0001);
                } else if (x >= w - rBR && y >= h - rBR) {
                    s = uArcStart.y + rBR * atan(y - (h - rBR), x - (w - rBR) + 0.0001);
                } else if (x <= rBL && y >= h - rBL) {
                    s = uArcStart.z + rBL * atan(rBL - x, y - (h - rBL) + 0.0001);
                } else if (x <= rTL && y <= rTL) {
                    s = uArcStart.w + rTL * atan(rTL - y, rTL - x + 0.0001);
                } else {
                    float dt = y;
                    float db = h - y;
                    float dl = x;
                    float dr = w - x;
                    float m = min(min(dt, db), min(dl, dr));
                    if (m == dt) {
                        s = uEdgeStart.x + (x - rTL);
                    } else if (m == dr) {
                        s = uEdgeStart.y + (y - rTR);
                    } else if (m == db) {
                        s = uEdgeStart.z + (w - rBR - x);
                    } else {
                        s = uEdgeStart.w + (h - rBL - y);
                    }
                }

                float c = mod(uHead - s, uPerimeter) / uSpan;
                float hl = smoothstep(0.0, 0.20, c)
                    * (1.0 - smoothstep(0.42, 1.0, c));

                float coreW = 2.75 * u;
                float core = 1.0 - smoothstep(coreW - 0.6 * u, coreW + 0.6 * u, d);
                float q = clamp(1.0 - d / (mix(18.0, 22.0, hl) * u), 0.0, 1.0);
                float halo = q * q;
                float coreA = mix(mix(0.46, 0.55, e), mix(0.82, 0.88, e), hl);
                float haloA = mix(mix(0.32, 0.38, e), 0.68, hl);

                // Leaf #3DDC97 → #56E8A8; mint core #7BF0BC → #B8F7DC
                float3 col = mix(float3(0.239, 0.863, 0.592), float3(0.337, 0.910, 0.659), hl);
                col = mix(col, mix(float3(0.482, 0.941, 0.737), float3(0.722, 0.969, 0.863), hl), core);
                float a = mix(haloA * halo, coreA, core);
                a = clamp(a, 0.0, 1.0) * inside * uAlpha;
                return half4(half3(col * a), half(a));
            }
            """.trimIndent()

        @SuppressLint("NewApi")
        fun create(): Shader = RuntimeShader(EDGE_AGSL)

        @SuppressLint("NewApi")
        fun setGeometry(
            shader: Shader,
            w: Float,
            h: Float,
            radii: FloatArray,
            pRadii: FloatArray,
            edgeStart: FloatArray,
            arcStart: FloatArray,
            perimeter: Float,
            span: Float,
            density: Float,
        ) {
            val rs = shader as RuntimeShader
            rs.setFloatUniform("uSize", w, h)
            rs.setFloatUniform("uRadii", radii[0], radii[1], radii[2], radii[3])
            rs.setFloatUniform("uPRadii", pRadii[0], pRadii[1], pRadii[2], pRadii[3])
            rs.setFloatUniform("uEdgeStart", edgeStart[0], edgeStart[1], edgeStart[2], edgeStart[3])
            rs.setFloatUniform("uArcStart", arcStart[0], arcStart[1], arcStart[2], arcStart[3])
            rs.setFloatUniform("uPerimeter", perimeter)
            rs.setFloatUniform("uSpan", span)
            rs.setFloatUniform("uDensity", density)
        }

        @SuppressLint("NewApi")
        fun setFrame(shader: Shader, head: Float, alpha: Float, energy: Float) {
            val rs = shader as RuntimeShader
            rs.setFloatUniform("uHead", head)
            rs.setFloatUniform("uAlpha", alpha)
            rs.setFloatUniform("uEnergy", energy)
        }
    }

    companion object {
        private const val TAG = "ActionOverlay"

        /**
         * AGSL edge glow is disabled in production: native RuntimeShader draw has
         * hard-killed the process on Xiaomi HyperOS / Android 16 when the overlay
         * first shows. Canvas stroke fallback is the safe perimeter renderer.
         */
        const val ENABLE_AGSL_EDGE = false

        const val HIDE_DELAY_MS = 450L
        const val PROBE_DURATION_MS = 2500L
        const val PROBE_LABEL = "Проверка подсветки"
        private const val PROBE_LEFT = 80
        private const val PROBE_TOP = 320
        private const val PROBE_RIGHT = 640
        private const val PROBE_BOTTOM = 520

        private const val FADE_IN_MS = 180L
        private const val ACTION_MIN_MS = 360L
        private const val ENERGY_RISE_SEC = 0.16f
        private const val ENERGY_FALL_SEC = 0.70f
        private const val HOLD_FPS = 60f
        private const val LABEL_LIFT_MS = 220L
        private const val LABEL_FLIP_OUT_MS = 90L
        private const val LABEL_FLIP_IN_MS = 140L

        private const val CORE_ALPHA_HOLD = 0.46f
        private const val CORE_ALPHA_ACT = 0.55f
        private const val CORE_ALPHA_HI_HOLD = 0.82f
        private const val CORE_ALPHA_HI_ACT = 0.88f
        private const val HALO_ALPHA_HOLD = 0.32f
        private const val HALO_ALPHA_ACT = 0.38f
        private const val HALO_ALPHA_HI = 0.68f

        private val FALLBACK_HALO_DP = floatArrayOf(18f, 10f, 5f)
        private val FALLBACK_HALO_ALPHA = floatArrayOf(0.09f, 0.11f, 0.12f)
        private const val FALLBACK_SLICES = 10

        // Vox emerald palette (no blue).
        private const val COLOR_GLOW_BASE = 0xFF3DDC97.toInt()
        private const val COLOR_GLOW_HI = 0xFF56E8A8.toInt()
        private const val COLOR_GLOW_CORE = 0xFF7BF0BC.toInt()
        private const val COLOR_GLOW_CORE_HI = 0xFFB8F7DC.toInt()
        private const val COLOR_TARGET_FILL = 0x333DDC97
        private const val COLOR_TARGET_STROKE = 0xEE3DDC97.toInt()
        private const val COLOR_PILL_FILL = 0xFF0B1C17.toInt()
        private const val COLOR_PILL_TEXT = 0xFFE7F6EF.toInt()
        private const val COLOR_PILL_DOT = 0xFF3DDC97.toInt()

        private fun withAlpha(color: Int, alpha: Float): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            return (color and 0x00FFFFFF) or (a shl 24)
        }

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

        private fun easeOutCubic(t: Float): Float {
            val u = 1f - t.coerceIn(0f, 1f)
            return 1f - u * u * u
        }
    }
}

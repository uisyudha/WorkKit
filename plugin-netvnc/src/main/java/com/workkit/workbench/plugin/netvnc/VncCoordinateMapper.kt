package com.workkit.workbench.plugin.netvnc

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PointerControlMode(val label: String) {
    TRACKPAD("Trackpad"),
    DIRECT_TOUCH("Sentuh Langsung"),
}

data class ModifierKeyState(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val superKey: Boolean = false,
) {
    val hasAny: Boolean
        get() = ctrl || alt || shift || superKey

    fun toggle(key: String): ModifierKeyState = when (key) {
        "CTRL" -> copy(ctrl = !ctrl)
        "ALT" -> copy(alt = !alt)
        "SHIFT" -> copy(shift = !shift)
        "SUPER" -> copy(superKey = !superKey)
        else -> this
    }

    fun isActive(key: String): Boolean = when (key) {
        "CTRL" -> ctrl
        "ALT" -> alt
        "SHIFT" -> shift
        "SUPER" -> superKey
        else -> false
    }

    fun activeKeySyms(): List<Int> = buildList {
        if (ctrl) add(VncKeySyms.CONTROL_L)
        if (alt) add(VncKeySyms.ALT_L)
        if (shift) add(VncKeySyms.SHIFT_L)
        if (superKey) add(VncKeySyms.SUPER_L)
    }
}

data class VncRemoteUiState(
    val serverName: String = "",
    val resolutionText: String = "0×0",
    val latencyMs: Int = 0,
    val zoomPercent: Int = 100,
    val isConnected: Boolean = false,
    val isDarkTheme: Boolean = false,
    val isFullscreen: Boolean = false,
    val controlMode: PointerControlMode = PointerControlMode.TRACKPAD,
    val isDockExpanded: Boolean = true,
    val isKeyboardBarVisible: Boolean = false,
    val isGestureGuideVisible: Boolean = false,
    val modifiers: ModifierKeyState = ModifierKeyState(),
    val lastGestureFeedback: String? = null,
)

data class VncViewportGeometry(
    val baseScale: Float,
    val effectiveScale: Float,
    val renderedWidth: Float,
    val renderedHeight: Float,
    val left: Float,
    val top: Float,
)

/**
 * Pure-JVM coordinate conversion helpers between Android view coordinates and VNC
 * framebuffer coordinates. Accurately matches Compose `ContentScale.Fit` / `ContentScale.None`
 * combined with center-pivoted `graphicsLayer(scaleX, scaleY, translationX, translationY)`,
 * including ultrawide displays (e.g., 3840x1200) and portrait/landscape rotations.
 */
object VncCoordinateMapper {
    const val MIN_ZOOM = 0.5f
    const val MAX_ZOOM = 5.0f
    const val DEFAULT_TRACKPAD_SENSITIVITY = 1.35f

    fun computeBaseScale(
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        fitToScreen: Boolean,
    ): Float {
        if (canvasWidth <= 0 || canvasHeight <= 0 || fbWidth <= 0 || fbHeight <= 0) return 1f
        return if (fitToScreen) {
            min(
                canvasWidth.toFloat() / fbWidth.toFloat(),
                canvasHeight.toFloat() / fbHeight.toFloat(),
            )
        } else {
            1f
        }
    }

    fun computeGeometry(
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        panX: Float,
        panY: Float,
        fitToScreen: Boolean,
    ): VncViewportGeometry {
        val baseScale = computeBaseScale(canvasWidth, canvasHeight, fbWidth, fbHeight, fitToScreen)
        val clampedZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val effectiveScale = (baseScale * clampedZoom).coerceAtLeast(0.01f)
        val renderedW = fbWidth * effectiveScale
        val renderedH = fbHeight * effectiveScale
        val left = (canvasWidth - renderedW) / 2f + panX
        val top = (canvasHeight - renderedH) / 2f + panY
        return VncViewportGeometry(
            baseScale = baseScale,
            effectiveScale = effectiveScale,
            renderedWidth = renderedW,
            renderedHeight = renderedH,
            left = left,
            top = top,
        )
    }

    fun clampPan(
        panX: Float,
        panY: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        fitToScreen: Boolean,
    ): Pair<Float, Float> {
        if (canvasWidth <= 0 || canvasHeight <= 0 || fbWidth <= 0 || fbHeight <= 0) {
            return 0f to 0f
        }
        val baseScale = computeBaseScale(canvasWidth, canvasHeight, fbWidth, fbHeight, fitToScreen)
        val effectiveScale = (baseScale * zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)).coerceAtLeast(0.01f)
        val renderedW = fbWidth * effectiveScale
        val renderedH = fbHeight * effectiveScale
        val maxPanX = max(0f, (renderedW - canvasWidth) / 2f)
        val maxPanY = max(0f, (renderedH - canvasHeight) / 2f)
        return panX.coerceIn(-maxPanX, maxPanX) to panY.coerceIn(-maxPanY, maxPanY)
    }

    fun viewToFramebuffer(
        viewX: Float,
        viewY: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        panX: Float,
        panY: Float,
        fitToScreen: Boolean,
    ): Pair<Int, Int>? {
        if (canvasWidth <= 0 || canvasHeight <= 0 || fbWidth <= 0 || fbHeight <= 0) return null
        val geo = computeGeometry(canvasWidth, canvasHeight, fbWidth, fbHeight, zoom, panX, panY, fitToScreen)
        val rawX = ((viewX - geo.left) / geo.effectiveScale).roundToInt()
        val rawY = ((viewY - geo.top) / geo.effectiveScale).roundToInt()
        return rawX.coerceIn(0, fbWidth - 1) to rawY.coerceIn(0, fbHeight - 1)
    }

    fun framebufferToView(
        fbX: Float,
        fbY: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        panX: Float,
        panY: Float,
        fitToScreen: Boolean,
    ): Pair<Float, Float> {
        val geo = computeGeometry(canvasWidth, canvasHeight, fbWidth, fbHeight, zoom, panX, panY, fitToScreen)
        val vx = geo.left + fbX * geo.effectiveScale
        val vy = geo.top + fbY * geo.effectiveScale
        return vx to vy
    }

    /**
     * Moves a floating-point framebuffer cursor relative to one-finger drag delta in view pixels.
     * Sub-pixel accumulation ensures fine cursor positioning even on ultrawide framebuffers.
     */
    fun applyRelativeDelta(
        cursorX: Float,
        cursorY: Float,
        deltaViewX: Float,
        deltaViewY: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        fitToScreen: Boolean,
        sensitivity: Float = DEFAULT_TRACKPAD_SENSITIVITY,
    ): Pair<Float, Float> {
        if (fbWidth <= 0 || fbHeight <= 0) return 0f to 0f
        val baseScale = computeBaseScale(canvasWidth, canvasHeight, fbWidth, fbHeight, fitToScreen)
        val effectiveScale = (baseScale * zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)).coerceAtLeast(0.05f)
        val fbDx = (deltaViewX * sensitivity) / effectiveScale
        val fbDy = (deltaViewY * sensitivity) / effectiveScale
        val nextX = (cursorX + fbDx).coerceIn(0f, (fbWidth - 1).toFloat())
        val nextY = (cursorY + fbDy).coerceIn(0f, (fbHeight - 1).toFloat())
        return nextX to nextY
    }

    /**
     * Zooms smoothly around a focal view point (pinch centroid) and clamps pan offsets so the
     * framebuffer stays anchored inside the visible canvas.
     */
    fun zoomAroundPoint(
        focalX: Float,
        focalY: Float,
        currentPanX: Float,
        currentPanY: Float,
        currentZoom: Float,
        zoomFactor: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        fitToScreen: Boolean,
    ): Triple<Float, Float, Float> {
        val nextZoom = (currentZoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = if (currentZoom > 0.001f) nextZoom / currentZoom else 1f
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        val focalFromCenterX = focalX - cx
        val focalFromCenterY = focalY - cy
        val unClampedPanX = focalFromCenterX - (focalFromCenterX - currentPanX) * ratio
        val unClampedPanY = focalFromCenterY - (focalFromCenterY - currentPanY) * ratio
        val (clampedX, clampedY) = clampPan(
            panX = unClampedPanX,
            panY = unClampedPanY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            fbWidth = fbWidth,
            fbHeight = fbHeight,
            zoom = nextZoom,
            fitToScreen = fitToScreen,
        )
        return Triple(nextZoom, clampedX, clampedY)
    }

    /**
     * Returns the visible viewport pan delta needed to keep the virtual cursor comfortably visible
     * when moving in Trackpad mode while zoomed in (especially helpful on ultrawide 3840x1200).
     */
    fun keepCursorInView(
        cursorX: Float,
        cursorY: Float,
        canvasWidth: Int,
        canvasHeight: Int,
        fbWidth: Int,
        fbHeight: Int,
        zoom: Float,
        panX: Float,
        panY: Float,
        fitToScreen: Boolean,
        edgeMarginPx: Float = 40f,
    ): Pair<Float, Float> {
        if (canvasWidth <= 0 || canvasHeight <= 0 || fbWidth <= 0 || fbHeight <= 0) {
            return panX to panY
        }
        val (vx, vy) = framebufferToView(
            fbX = cursorX,
            fbY = cursorY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            fbWidth = fbWidth,
            fbHeight = fbHeight,
            zoom = zoom,
            panX = panX,
            panY = panY,
            fitToScreen = fitToScreen,
        )
        val marginX = min(edgeMarginPx, canvasWidth / 4f)
        val marginY = min(edgeMarginPx, canvasHeight / 4f)
        var nextPanX = panX
        var nextPanY = panY
        if (vx < marginX) nextPanX += (marginX - vx)
        else if (vx > canvasWidth - marginX) nextPanX -= (vx - (canvasWidth - marginX))
        if (vy < marginY) nextPanY += (marginY - vy)
        else if (vy > canvasHeight - marginY) nextPanY -= (vy - (canvasHeight - marginY))
        return clampPan(nextPanX, nextPanY, canvasWidth, canvasHeight, fbWidth, fbHeight, zoom, fitToScreen)
    }
}

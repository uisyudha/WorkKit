package com.workkit.workbench.plugin.netvnc

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Stateful VNC Remote Desktop container connected directly to real RFB pointer/key events.
 * Uses an invisible Full-Screen Relative Trackpad (or Direct Touch mode), collapsible dock,
 * dynamic PC keyboard toolbar, and WorkBench Material 3 Light/Dark theming.
 */
@Composable
fun RemoteDesktopScreen(
    device: NetworkDevice,
    framebuffer: Bitmap?,
    frameVersion: Long,
    sessionState: VncSessionState,
    isDarkTheme: Boolean,
    isFullscreen: Boolean,
    onToggleTheme: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onPointerEvent: (x: Int, y: Int, buttonMask: Int) -> Unit,
    onKeyEvent: (keysym: Int, pressed: Boolean) -> Unit,
    onReleaseAllInputs: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val hiddenInputFocus = remember { FocusRequester() }

    val connectedInfo = sessionState as? VncSessionState.Connected
    val fbWidth = framebuffer?.width ?: connectedInfo?.width ?: 1
    val fbHeight = framebuffer?.height ?: connectedInfo?.height ?: 1
    val isConnected = connectedInfo != null

    var fitToScreen by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var cursorFbX by remember(fbWidth) { mutableFloatStateOf((fbWidth / 2f).coerceAtLeast(0f)) }
    var cursorFbY by remember(fbHeight) { mutableFloatStateOf((fbHeight / 2f).coerceAtLeast(0f)) }
    var isLeftButtonHeld by remember { mutableStateOf(false) }

    var controlMode by remember { mutableStateOf(PointerControlMode.TRACKPAD) }
    var isDockExpanded by remember { mutableStateOf(true) }
    var isKeyboardBarVisible by remember { mutableStateOf(false) }
    var isGestureGuideVisible by remember { mutableStateOf(false) }
    var modifiers by remember { mutableStateOf(ModifierKeyState()) }
    var lastGestureFeedback by remember { mutableStateOf<String?>(null) }
    var feedbackJob by remember { mutableStateOf<Job?>(null) }
    var pendingSingleClickJob by remember { mutableStateOf<Job?>(null) }

    // Hidden sentinel field to forward real Android soft keyboard input to RFB KeyEvents.
    var imeDraft by remember { mutableStateOf(TextFieldValue(" ", TextRange(1))) }

    fun showFeedback(message: String, durationMs: Long = 1350L) {
        feedbackJob?.cancel()
        lastGestureFeedback = message
        feedbackJob = scope.launch {
            delay(durationMs)
            lastGestureFeedback = null
        }
    }

    fun releaseActivePointerIfHeld() {
        pendingSingleClickJob?.cancel()
        pendingSingleClickJob = null
        if (isLeftButtonHeld) {
            isLeftButtonHeld = false
            onPointerEvent(
                cursorFbX.toInt().coerceIn(0, (fbWidth - 1).coerceAtLeast(0)),
                cursorFbY.toInt().coerceIn(0, (fbHeight - 1).coerceAtLeast(0)),
                VncButtonMasks.NONE,
            )
        }
    }

    fun releaseModifiersAndInputs() {
        releaseActivePointerIfHeld()
        if (modifiers.hasAny) {
            modifiers.activeKeySyms().forEach { sym -> onKeyEvent(sym, false) }
            modifiers = ModifierKeyState()
        }
        onReleaseAllInputs()
    }

    // Clamp pan whenever viewport size, framebuffer dimensions, or fit mode change.
    LaunchedEffect(canvasSize, fbWidth, fbHeight, zoom, fitToScreen) {
        val (cx, cy) = VncCoordinateMapper.clampPan(
            panX = panX,
            panY = panY,
            canvasWidth = canvasSize.width,
            canvasHeight = canvasSize.height,
            fbWidth = fbWidth,
            fbHeight = fbHeight,
            zoom = zoom,
            fitToScreen = fitToScreen,
        )
        panX = cx
        panY = cy
    }

    // Safety release on disconnect or error so remote mouse/modifiers are never left stuck.
    LaunchedEffect(isConnected) {
        if (!isConnected) {
            releaseModifiersAndInputs()
        }
    }

    // Safety release when app loses focus, pauses, stops, or composable leaves composition.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                releaseModifiersAndInputs()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            feedbackJob?.cancel()
            pendingSingleClickJob?.cancel()
            releaseModifiersAndInputs()
        }
    }

    fun emitClickAt(x: Int, y: Int, buttonMask: Int) {
        onPointerEvent(x, y, buttonMask)
        onPointerEvent(x, y, VncButtonMasks.NONE)
    }

    fun emitDoubleClickAt(x: Int, y: Int) {
        emitClickAt(x, y, VncButtonMasks.LEFT)
        emitClickAt(x, y, VncButtonMasks.LEFT)
    }

    fun sendKeyTap(keysym: Int) {
        onKeyEvent(keysym, true)
        onKeyEvent(keysym, false)
    }

    fun sendKeyChar(ch: Char) {
        val sym = VncKeySyms.forChar(ch)
        sendKeyTap(sym)
    }

    fun toggleModifier(key: String) {
        val sym = VncKeySyms.forSpecialKey(key) ?: return
        val next = modifiers.toggle(key)
        val pressed = next.isActive(key)
        modifiers = next
        onKeyEvent(sym, pressed)
        showFeedback(if (pressed) "$key ditahan" else "$key dilepas", 900L)
    }

    val currentZoom by rememberUpdatedState(zoom)
    val currentPanX by rememberUpdatedState(panX)
    val currentPanY by rememberUpdatedState(panY)
    val currentCursorX by rememberUpdatedState(cursorFbX)
    val currentCursorY by rememberUpdatedState(cursorFbY)
    val currentControlMode by rememberUpdatedState(controlMode)
    val currentCanvasSize by rememberUpdatedState(canvasSize)
    val currentFbWidth by rememberUpdatedState(fbWidth)
    val currentFbHeight by rememberUpdatedState(fbHeight)
    val currentFitToScreen by rememberUpdatedState(fitToScreen)
    val currentLeftHeld by rememberUpdatedState(isLeftButtonHeld)

    val scrollStepPx = with(density) { 24.dp.toPx() }
    val doubleTapSlopPx = with(density) { 28.dp.toPx() }
    val pinchSlopPx = with(density) { 10.dp.toPx() }

    val baseScale = VncCoordinateMapper.computeBaseScale(
        canvasWidth = canvasSize.width,
        canvasHeight = canvasSize.height,
        fbWidth = fbWidth,
        fbHeight = fbHeight,
        fitToScreen = fitToScreen,
    )
    val effectiveScale = (baseScale * zoom).coerceAtLeast(0.01f)
    val uiState = VncRemoteUiState(
        serverName = connectedInfo?.desktopName?.ifBlank { device.deviceName } ?: device.deviceName,
        resolutionText = if (connectedInfo != null) "${connectedInfo.width}×${connectedInfo.height}" else "—",
        latencyMs = connectedInfo?.lastLatencyMs?.toInt() ?: 0,
        zoomPercent = (zoom * 100f).toInt(),
        isConnected = isConnected,
        isDarkTheme = isDarkTheme,
        isFullscreen = isFullscreen,
        controlMode = controlMode,
        isDockExpanded = isDockExpanded,
        isKeyboardBarVisible = isKeyboardBarVisible,
        isGestureGuideVisible = isGestureGuideVisible,
        modifiers = modifiers,
        lastGestureFeedback = lastGestureFeedback,
    )

    // Keep last tap info across gesture restarts for reliable double-tap detection.
    val lastTapTimeHolder = remember { mutableStateOf(0L) }
    val lastTapPosHolder = remember { mutableStateOf(Offset.Zero) }

    VncRemoteDesktopScreen(
        uiState = uiState,
        onBack = {
            releaseModifiersAndInputs()
            onBack()
        },
        onToggleTheme = onToggleTheme,
        onToggleControlMode = {
            releaseActivePointerIfHeld()
            controlMode = if (controlMode == PointerControlMode.TRACKPAD) {
                PointerControlMode.DIRECT_TOUCH
            } else {
                PointerControlMode.TRACKPAD
            }
            showFeedback("Mode ${controlMode.label}")
        },
        onToggleDock = { isDockExpanded = !isDockExpanded },
        onToggleKeyboardBar = {
            isKeyboardBarVisible = !isKeyboardBarVisible
            if (!isKeyboardBarVisible) {
                keyboardController?.hide()
            }
        },
        onToggleSoftKeyboard = {
            runCatching {
                hiddenInputFocus.requestFocus()
                keyboardController?.show()
            }
        },
        onZoomOut = {
            val (nextZ, nx, ny) = VncCoordinateMapper.zoomAroundPoint(
                focalX = canvasSize.width / 2f,
                focalY = canvasSize.height / 2f,
                currentPanX = panX,
                currentPanY = panY,
                currentZoom = zoom,
                zoomFactor = 0.8f,
                canvasWidth = canvasSize.width,
                canvasHeight = canvasSize.height,
                fbWidth = fbWidth,
                fbHeight = fbHeight,
                fitToScreen = fitToScreen,
            )
            zoom = nextZ; panX = nx; panY = ny
        },
        onZoomIn = {
            val (nextZ, nx, ny) = VncCoordinateMapper.zoomAroundPoint(
                focalX = canvasSize.width / 2f,
                focalY = canvasSize.height / 2f,
                currentPanX = panX,
                currentPanY = panY,
                currentZoom = zoom,
                zoomFactor = 1.25f,
                canvasWidth = canvasSize.width,
                canvasHeight = canvasSize.height,
                fbWidth = fbWidth,
                fbHeight = fbHeight,
                fitToScreen = fitToScreen,
            )
            zoom = nextZ; panX = nx; panY = ny
        },
        onFitToScreen = {
            if (!fitToScreen || zoom != 1f || panX != 0f || panY != 0f) {
                fitToScreen = true
                zoom = 1f
                panX = 0f
                panY = 0f
                showFeedback("Pas Layar", 900L)
            } else {
                fitToScreen = false
                zoom = 1f
                val (cx, cy) = VncCoordinateMapper.keepCursorInView(
                    cursorX = cursorFbX,
                    cursorY = cursorFbY,
                    canvasWidth = canvasSize.width,
                    canvasHeight = canvasSize.height,
                    fbWidth = fbWidth,
                    fbHeight = fbHeight,
                    zoom = 1f,
                    panX = 0f,
                    panY = 0f,
                    fitToScreen = false,
                )
                panX = cx; panY = cy
                showFeedback("Skala 1:1", 900L)
            }
        },
        onToggleFullscreen = onToggleFullscreen,
        onShowGestureGuide = { isGestureGuideVisible = it },
        onToggleModifier = ::toggleModifier,
        onSendSpecialKey = { label ->
            val sym = VncKeySyms.forSpecialKey(label) ?: return@VncRemoteDesktopScreen
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            sendKeyTap(sym)
        },
        hiddenImeField = {
            BasicTextField(
                value = imeDraft,
                onValueChange = { updated ->
                    val nextText = updated.text
                    when {
                        nextText.isEmpty() -> {
                            sendKeyTap(VncKeySyms.BACKSPACE)
                        }
                        nextText.startsWith(" ") && nextText.length > 1 -> {
                            nextText.substring(1).forEach(::sendKeyChar)
                        }
                        nextText != " " -> {
                            nextText.forEach(::sendKeyChar)
                        }
                    }
                    imeDraft = TextFieldValue(" ", TextRange(1))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = { sendKeyTap(VncKeySyms.RETURN) },
                ),
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .focusRequester(hiddenInputFocus)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            when (keyEvent.key) {
                                Key.Backspace -> {
                                    sendKeyTap(VncKeySyms.BACKSPACE)
                                    true
                                }
                                Key.Enter -> {
                                    sendKeyTap(VncKeySyms.RETURN)
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    },
            )
        },
    ) {
        // Invisible full-screen framebuffer + unified AVNC/RealVNC gesture surface
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(viewConfig, scrollStepPx) {
                    val touchSlop = viewConfig.touchSlop
                    val longPressMs = viewConfig.longPressTimeoutMillis.coerceIn(380L, 650L)

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downTimeMs = System.currentTimeMillis()
                        val downPos = firstDown.position
                        var prevSinglePos = downPos
                        var maxPointers = 1
                        var movedPastSlop = false
                        var holdReady = false
                        var dragButtonPressed = false
                        var twoFingerMoved = false
                        var scrollAccum = 0f
                        var prevTwoFingerDist = 0f
                        var prevTwoFingerCentroid = Offset.Zero
                        var initialTwoFingerDist = 0f
                        var initialTwoFingerY = 0f
                        var isPinching = false

                        val holdJob = scope.launch {
                            delay(longPressMs)
                            if (maxPointers == 1 && !movedPastSlop) {
                                holdReady = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showFeedback("Tahan: geser untuk seret · lepas untuk klik kanan", 1200L)
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                if (pressed.size >= 2) {
                                    holdJob.cancel()
                                    if (dragButtonPressed) {
                                        dragButtonPressed = false
                                        isLeftButtonHeld = false
                                        onPointerEvent(
                                            currentCursorX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0)),
                                            currentCursorY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0)),
                                            VncButtonMasks.NONE,
                                        )
                                    }
                                    maxPointers = maxOf(maxPointers, pressed.size)
                                    val p0 = pressed[0].position
                                    val p1 = pressed[1].position
                                    val centroid = (p0 + p1) / 2f
                                    val dist = hypot((p1.x - p0.x).toDouble(), (p1.y - p0.y).toDouble()).toFloat()

                                    if (prevTwoFingerDist == 0f) {
                                        prevTwoFingerDist = dist
                                        prevTwoFingerCentroid = centroid
                                        initialTwoFingerDist = dist
                                        initialTwoFingerY = centroid.y
                                    } else {
                                        val deltaCentroid = centroid - prevTwoFingerCentroid
                                        val distRatio = if (prevTwoFingerDist > 4f) dist / prevTwoFingerDist else 1f
                                        val totalDistDelta = abs(dist - initialTwoFingerDist)
                                        val totalYDelta = abs(centroid.y - initialTwoFingerY)

                                        if (totalDistDelta > pinchSlopPx || totalYDelta > touchSlop) {
                                            twoFingerMoved = true
                                        }

                                        if (totalDistDelta > pinchSlopPx && (isPinching || abs(1f - distRatio) > 0.015f)) {
                                            isPinching = true
                                            val (nextZ, nx, ny) = VncCoordinateMapper.zoomAroundPoint(
                                                focalX = centroid.x,
                                                focalY = centroid.y,
                                                currentPanX = currentPanX + deltaCentroid.x,
                                                currentPanY = currentPanY + deltaCentroid.y,
                                                currentZoom = currentZoom,
                                                zoomFactor = distRatio,
                                                canvasWidth = currentCanvasSize.width,
                                                canvasHeight = currentCanvasSize.height,
                                                fbWidth = currentFbWidth,
                                                fbHeight = currentFbHeight,
                                                fitToScreen = currentFitToScreen,
                                            )
                                            zoom = nextZ
                                            panX = nx
                                            panY = ny
                                        } else if (twoFingerMoved && abs(deltaCentroid.y) > 0.5f) {
                                            // Two-finger vertical drag -> RFB mouse wheel scroll
                                            scrollAccum += deltaCentroid.y
                                            val tx = currentCursorX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0))
                                            val ty = currentCursorY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0))
                                            while (scrollAccum >= scrollStepPx) {
                                                emitClickAt(tx, ty, VncButtonMasks.WHEEL_UP)
                                                scrollAccum -= scrollStepPx
                                            }
                                            while (scrollAccum <= -scrollStepPx) {
                                                emitClickAt(tx, ty, VncButtonMasks.WHEEL_DOWN)
                                                scrollAccum += scrollStepPx
                                            }
                                        }

                                        prevTwoFingerDist = dist
                                        prevTwoFingerCentroid = centroid
                                    }
                                    pressed.forEach { if (it.positionChanged()) it.consume() }
                                } else {
                                    // Single pointer active
                                    if (maxPointers >= 2) {
                                        // Wait for remaining finger to lift cleanly after 2-finger gesture.
                                        pressed.forEach { if (it.positionChanged()) it.consume() }
                                        continue
                                    }
                                    val change = pressed.first()
                                    val pos = change.position
                                    val delta = pos - prevSinglePos
                                    prevSinglePos = pos

                                    if (!movedPastSlop && (pos - downPos).getDistance() > touchSlop) {
                                        movedPastSlop = true
                                        if (holdReady && currentControlMode == PointerControlMode.TRACKPAD) {
                                            dragButtonPressed = true
                                            isLeftButtonHeld = true
                                            val tx = currentCursorX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0))
                                            val ty = currentCursorY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0))
                                            onPointerEvent(tx, ty, VncButtonMasks.LEFT)
                                            showFeedback("Mode seret aktif", 900L)
                                        } else {
                                            holdJob.cancel()
                                        }
                                    }

                                    if (movedPastSlop && (delta.x != 0f || delta.y != 0f)) {
                                        if (currentControlMode == PointerControlMode.TRACKPAD) {
                                            val (nextX, nextY) = VncCoordinateMapper.applyRelativeDelta(
                                                cursorX = currentCursorX,
                                                cursorY = currentCursorY,
                                                deltaViewX = delta.x,
                                                deltaViewY = delta.y,
                                                canvasWidth = currentCanvasSize.width,
                                                canvasHeight = currentCanvasSize.height,
                                                fbWidth = currentFbWidth,
                                                fbHeight = currentFbHeight,
                                                zoom = currentZoom,
                                                fitToScreen = currentFitToScreen,
                                            )
                                            cursorFbX = nextX
                                            cursorFbY = nextY
                                            val (autoPanX, autoPanY) = VncCoordinateMapper.keepCursorInView(
                                                cursorX = nextX,
                                                cursorY = nextY,
                                                canvasWidth = currentCanvasSize.width,
                                                canvasHeight = currentCanvasSize.height,
                                                fbWidth = currentFbWidth,
                                                fbHeight = currentFbHeight,
                                                zoom = currentZoom,
                                                panX = currentPanX,
                                                panY = currentPanY,
                                                fitToScreen = currentFitToScreen,
                                            )
                                            panX = autoPanX
                                            panY = autoPanY
                                            val mask = if (dragButtonPressed) VncButtonMasks.LEFT else VncButtonMasks.NONE
                                            onPointerEvent(
                                                nextX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0)),
                                                nextY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0)),
                                                mask,
                                            )
                                        } else {
                                            // Direct Touch mode: single-finger drag pans when zoomed in.
                                            val (nx, ny) = VncCoordinateMapper.clampPan(
                                                panX = currentPanX + delta.x,
                                                panY = currentPanY + delta.y,
                                                canvasWidth = currentCanvasSize.width,
                                                canvasHeight = currentCanvasSize.height,
                                                fbWidth = currentFbWidth,
                                                fbHeight = currentFbHeight,
                                                zoom = currentZoom,
                                                fitToScreen = currentFitToScreen,
                                            )
                                            panX = nx
                                            panY = ny
                                        }
                                        change.consume()
                                    }
                                }
                            }

                            val elapsedMs = System.currentTimeMillis() - downTimeMs
                            when {
                                dragButtonPressed -> {
                                    dragButtonPressed = false
                                    isLeftButtonHeld = false
                                    val tx = currentCursorX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0))
                                    val ty = currentCursorY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0))
                                    onPointerEvent(tx, ty, VncButtonMasks.NONE)
                                }
                                maxPointers >= 2 && !twoFingerMoved && elapsedMs < 480L -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val (tx, ty) = if (currentControlMode == PointerControlMode.DIRECT_TOUCH) {
                                        VncCoordinateMapper.viewToFramebuffer(
                                            viewX = downPos.x,
                                            viewY = downPos.y,
                                            canvasWidth = currentCanvasSize.width,
                                            canvasHeight = currentCanvasSize.height,
                                            fbWidth = currentFbWidth,
                                            fbHeight = currentFbHeight,
                                            zoom = currentZoom,
                                            panX = currentPanX,
                                            panY = currentPanY,
                                            fitToScreen = currentFitToScreen,
                                        ) ?: (currentCursorX.toInt() to currentCursorY.toInt())
                                    } else {
                                        currentCursorX.toInt() to currentCursorY.toInt()
                                    }
                                    emitClickAt(tx, ty, VncButtonMasks.RIGHT)
                                    showFeedback("Klik kanan", 900L)
                                }
                                maxPointers == 1 && holdReady && !movedPastSlop -> {
                                    val (tx, ty) = if (currentControlMode == PointerControlMode.DIRECT_TOUCH) {
                                        VncCoordinateMapper.viewToFramebuffer(
                                            viewX = downPos.x,
                                            viewY = downPos.y,
                                            canvasWidth = currentCanvasSize.width,
                                            canvasHeight = currentCanvasSize.height,
                                            fbWidth = currentFbWidth,
                                            fbHeight = currentFbHeight,
                                            zoom = currentZoom,
                                            panX = currentPanX,
                                            panY = currentPanY,
                                            fitToScreen = currentFitToScreen,
                                        ) ?: (currentCursorX.toInt() to currentCursorY.toInt())
                                    } else {
                                        currentCursorX.toInt() to currentCursorY.toInt()
                                    }
                                    cursorFbX = tx.toFloat()
                                    cursorFbY = ty.toFloat()
                                    emitClickAt(tx, ty, VncButtonMasks.RIGHT)
                                    showFeedback("Klik kanan", 900L)
                                }
                                maxPointers == 1 && !movedPastSlop -> {
                                    val (tx, ty) = if (currentControlMode == PointerControlMode.DIRECT_TOUCH) {
                                        val mapped = VncCoordinateMapper.viewToFramebuffer(
                                            viewX = downPos.x,
                                            viewY = downPos.y,
                                            canvasWidth = currentCanvasSize.width,
                                            canvasHeight = currentCanvasSize.height,
                                            fbWidth = currentFbWidth,
                                            fbHeight = currentFbHeight,
                                            zoom = currentZoom,
                                            panX = currentPanX,
                                            panY = currentPanY,
                                            fitToScreen = currentFitToScreen,
                                        )
                                        if (mapped != null) {
                                            cursorFbX = mapped.first.toFloat()
                                            cursorFbY = mapped.second.toFloat()
                                            mapped
                                        } else {
                                            currentCursorX.toInt() to currentCursorY.toInt()
                                        }
                                    } else {
                                        currentCursorX.toInt() to currentCursorY.toInt()
                                    }

                                    val now = System.currentTimeMillis()
                                    val prevTime = lastTapTimeHolder.value
                                    val prevPos = lastTapPosHolder.value
                                    if (now - prevTime in 1L..270L && (downPos - prevPos).getDistance() < doubleTapSlopPx) {
                                        pendingSingleClickJob?.cancel()
                                        pendingSingleClickJob = null
                                        lastTapTimeHolder.value = 0L
                                        emitDoubleClickAt(tx, ty)
                                        showFeedback("Double click", 750L)
                                    } else {
                                        lastTapTimeHolder.value = now
                                        lastTapPosHolder.value = downPos
                                        pendingSingleClickJob?.cancel()
                                        pendingSingleClickJob = scope.launch {
                                            delay(210L)
                                            emitClickAt(tx, ty, VncButtonMasks.LEFT)
                                            pendingSingleClickJob = null
                                        }
                                    }
                                }
                            }
                        } finally {
                            holdJob.cancel()
                            if (dragButtonPressed || currentLeftHeld) {
                                isLeftButtonHeld = false
                                onPointerEvent(
                                    currentCursorX.toInt().coerceIn(0, (currentFbWidth - 1).coerceAtLeast(0)),
                                    currentCursorY.toInt().coerceIn(0, (currentFbHeight - 1).coerceAtLeast(0)),
                                    VncButtonMasks.NONE,
                                )
                            }
                        }
                    }
                },
        ) {
            if (framebuffer != null && frameVersion >= 0L) {
                val imgBmp = remember(framebuffer, frameVersion) { framebuffer.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Layar remote ${device.deviceName}",
                    contentScale = if (fitToScreen) ContentScale.Fit else ContentScale.None,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = panX
                            translationY = panY
                        },
                )
                if (controlMode == PointerControlMode.TRACKPAD && isConnected && canvasSize.width > 0 && canvasSize.height > 0) {
                    val (cursorVx, cursorVy) = VncCoordinateMapper.framebufferToView(
                        fbX = cursorFbX,
                        fbY = cursorFbY,
                        canvasWidth = canvasSize.width,
                        canvasHeight = canvasSize.height,
                        fbWidth = fbWidth,
                        fbHeight = fbHeight,
                        zoom = zoom,
                        panX = panX,
                        panY = panY,
                        fitToScreen = fitToScreen,
                    )
                    RemoteCursorOverlay(
                        viewX = cursorVx,
                        viewY = cursorVy,
                        isDragging = isLeftButtonHeld,
                        effectiveScale = effectiveScale,
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Menunggu frame dari ${device.currentIp}...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

/**
 * Stateless VNC Remote Desktop presentation matching WorkBench Material 3 Light/Dark theme.
 */
@Composable
fun VncRemoteDesktopScreen(
    uiState: VncRemoteUiState,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleControlMode: () -> Unit,
    onToggleDock: () -> Unit,
    onToggleKeyboardBar: () -> Unit,
    onToggleSoftKeyboard: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onFitToScreen: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onShowGestureGuide: (Boolean) -> Unit,
    onToggleModifier: (String) -> Unit,
    onSendSpecialKey: (String) -> Unit,
    hiddenImeField: @Composable BoxScope.() -> Unit = {},
    framebufferContent: @Composable BoxScope.() -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (!uiState.isFullscreen) {
                VncCompactTopBar(
                    serverName = uiState.serverName,
                    resolutionText = uiState.resolutionText,
                    latencyMs = uiState.latencyMs,
                    zoomPercent = uiState.zoomPercent,
                    isConnected = uiState.isConnected,
                    isDarkTheme = uiState.isDarkTheme,
                    isKeyboardActive = uiState.isKeyboardBarVisible,
                    onBack = onBack,
                    onShowGuide = { onShowGestureGuide(true) },
                    onToggleTheme = onToggleTheme,
                    onToggleKeyboard = onToggleKeyboardBar,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            hiddenImeField()
            framebufferContent()

            // Temporary gesture feedback pill
            AnimatedVisibility(
                visible = uiState.lastGestureFeedback != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                ) {
                    Text(
                        text = uiState.lastGestureFeedback.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            // Bottom area: dynamic PC keyboard toolbar + collapsible floating dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = uiState.isKeyboardBarVisible,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    PcKeyboardToolbar(
                        modifiers = uiState.modifiers,
                        onToggleModifier = onToggleModifier,
                        onSendKey = onSendSpecialKey,
                        onOpenSoftKeyboard = onToggleSoftKeyboard,
                    )
                }

                if (uiState.isDockExpanded) {
                    VncFloatingControlDock(
                        controlMode = uiState.controlMode,
                        isKeyboardOpen = uiState.isKeyboardBarVisible,
                        isFullscreen = uiState.isFullscreen,
                        onToggleMode = onToggleControlMode,
                        onToggleKeyboard = onToggleKeyboardBar,
                        onZoomOut = onZoomOut,
                        onZoomIn = onZoomIn,
                        onFit = onFitToScreen,
                        onFullscreen = onToggleFullscreen,
                        onCollapse = onToggleDock,
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onToggleDock)
                            .padding(horizontal = 4.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 2.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Tampilkan kontrol",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Kontrol",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.isGestureGuideVisible) {
                GestureGuideDialog(onDismiss = { onShowGestureGuide(false) })
            }
        }
    }
}

@Composable
private fun RemoteCursorOverlay(
    viewX: Float,
    viewY: Float,
    isDragging: Boolean,
    @Suppress("UNUSED_PARAMETER") effectiveScale: Float,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (isDragging) {
            drawCircle(
                color = primary.copy(alpha = 0.25f),
                radius = 18.dp.toPx(),
                center = Offset(viewX, viewY),
            )
            drawCircle(
                color = primary,
                radius = 10.dp.toPx(),
                center = Offset(viewX, viewY),
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }
        val sizePx = 18.dp.toPx()
        val arrow = Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, sizePx)
            lineTo(sizePx * 0.28f, sizePx * 0.76f)
            lineTo(sizePx * 0.48f, sizePx * 1.12f)
            lineTo(sizePx * 0.64f, sizePx * 1.03f)
            lineTo(sizePx * 0.44f, sizePx * 0.68f)
            lineTo(sizePx * 0.76f, sizePx * 0.68f)
            close()
        }
        translate(left = viewX, top = viewY) {
            drawPath(
                path = arrow,
                color = onSurface.copy(alpha = 0.85f),
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = arrow,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun VncCompactTopBar(
    serverName: String,
    resolutionText: String,
    latencyMs: Int,
    zoomPercent: Int,
    isConnected: Boolean,
    isDarkTheme: Boolean,
    isKeyboardActive: Boolean,
    onBack: () -> Unit,
    onShowGuide: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleKeyboard: () -> Unit,
) {
    val semantic = WorkBenchColors
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) semantic.success else MaterialTheme.colorScheme.error),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = serverName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (isConnected) {
                            buildString {
                                append(resolutionText)
                                if (latencyMs in 1..9998) {
                                    append(" · ${latencyMs}ms")
                                }
                                append(" · $zoomPercent%")
                            }
                        } else {
                            "Terputus"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onShowGuide) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "Panduan Gestur",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Ubah Tema",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onToggleKeyboard) {
                    Icon(
                        imageVector = Icons.Rounded.Keyboard,
                        contentDescription = "Keyboard",
                        tint = if (isKeyboardActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun VncFloatingControlDock(
    controlMode: PointerControlMode,
    isKeyboardOpen: Boolean,
    isFullscreen: Boolean,
    onToggleMode: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    onFullscreen: () -> Unit,
    onCollapse: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockIconButton(
                icon = if (controlMode == PointerControlMode.TRACKPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                contentDescription = controlMode.label,
                active = true,
                onClick = onToggleMode,
            )
            DockIconButton(
                icon = Icons.Rounded.Keyboard,
                contentDescription = "Keyboard",
                active = isKeyboardOpen,
                onClick = onToggleKeyboard,
            )
            VerticalDivider(
                modifier = Modifier
                    .height(22.dp)
                    .padding(horizontal = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            DockIconButton(Icons.Rounded.ZoomOut, "Perkecil", false, onZoomOut)
            DockIconButton(Icons.Rounded.ZoomIn, "Perbesar", false, onZoomIn)
            DockIconButton(Icons.Rounded.FitScreen, "Pas Layar", false, onFit)
            DockIconButton(
                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = if (isFullscreen) "Keluar Layar Penuh" else "Layar Penuh",
                active = isFullscreen,
                onClick = onFullscreen,
            )
            VerticalDivider(
                modifier = Modifier
                    .height(22.dp)
                    .padding(horizontal = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            DockIconButton(Icons.Rounded.KeyboardArrowDown, "Sembunyikan Kontrol", false, onCollapse)
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    // 48.dp touch target wrapping crisp 38.dp visual pill.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PcKeyboardToolbar(
    modifiers: ModifierKeyState,
    onToggleModifier: (String) -> Unit,
    onSendKey: (String) -> Unit,
    onOpenSoftKeyboard: () -> Unit,
) {
    val specialKeys = remember {
        listOf(
            "Esc", "Tab", "Del", "Home", "End", "PgUp", "PgDn", "PrtSc",
            "←", "↑", "↓", "→",
            "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12",
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                KeyChip(label = "ABC", active = false, emphasize = true, onClick = onOpenSoftKeyboard)
            }
            item {
                KeyChip(label = "Ctrl", active = modifiers.ctrl, onClick = { onToggleModifier("CTRL") })
            }
            item {
                KeyChip(label = "Alt", active = modifiers.alt, onClick = { onToggleModifier("ALT") })
            }
            item {
                KeyChip(label = "Shift", active = modifiers.shift, onClick = { onToggleModifier("SHIFT") })
            }
            item {
                KeyChip(label = "Win", active = modifiers.superKey, onClick = { onToggleModifier("SUPER") })
            }
            items(specialKeys) { key ->
                KeyChip(label = key, active = false, onClick = { onSendKey(key) })
            }
        }
    }
}

@Composable
private fun KeyChip(
    label: String,
    active: Boolean,
    emphasize: Boolean = false,
    onClick: () -> Unit,
) {
    val bgColor = when {
        active -> MaterialTheme.colorScheme.primary
        emphasize -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = when {
        active -> MaterialTheme.colorScheme.onPrimary
        emphasize -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    // 48.dp vertical touch target wrapping crisp 34.dp visual key cap.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = bgColor,
            modifier = Modifier.heightIn(min = 34.dp),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active || emphasize) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun GestureGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Panduan Gestur Trackpad",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GuideRow("Geser 1 jari", "Gerakkan kursor relatif")
                GuideRow("Ketuk 1 jari", "Klik kiri")
                GuideRow("Ketuk 2× cepat", "Double click kiri")
                GuideRow("Ketuk 2 jari / Tahan", "Klik kanan")
                GuideRow("Geser 2 jari vertikal", "Scroll roda mouse")
                GuideRow("Cubit 2 jari", "Zoom in / Zoom out")
                GuideRow("Tahan lalu geser", "Seret & lepas (drag)")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Mengerti")
            }
        },
    )
}

@Composable
private fun GuideRow(gesture: String, action: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = gesture,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = action,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

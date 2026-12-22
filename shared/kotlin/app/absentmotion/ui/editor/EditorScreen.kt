package app.absentmotion.ui.editor

import kotlinx.coroutines.flow.drop
import app.absentmotion.ui.AppDialog
import kotlinx.coroutines.flow.collectLatest
import app.absentmotion.media.videoUris
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.platform.Log
import app.absentmotion.platform.BackHandler
import app.absentmotion.audio.soundUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import app.absentmotion.editor.EditorPanel
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.MultiSelect
import app.absentmotion.editor.stepBack
import app.absentmotion.editor.ungroupQuestion
import app.absentmotion.editor.ungroupSelected
import app.absentmotion.ui.editor.panels.FullColorPicker
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.Motion
import androidx.compose.animation.core.tween
import app.absentmotion.ui.theme.Presence
import app.absentmotion.ui.theme.Swap
import app.absentmotion.ui.theme.enterFade
import app.absentmotion.ui.theme.presence
import app.absentmotion.editor.FullColor
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import app.absentmotion.R
import app.absentmotion.ui.tutorial.tutorialGuard
import app.absentmotion.ui.tutorial.tutorialTarget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import app.absentmotion.ui.home.DialogPill

internal val LocalEditorScope = staticCompositionLocalOf<CoroutineScope> { error("outside the editor") }

@Composable
fun EditorScreen(state: EditorState, onExit: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.project }.collectLatest { project ->
            app.absentmotion.media.VideoProxies.inUse(state, withContext(kotlinx.coroutines.Dispatchers.Default) { project.videoUris() })
        }
    }
    DisposableEffect(state) { state.copyScope = scope; onDispose { state.copyScope = null; app.absentmotion.media.VideoProxies.inUse(state, emptySet()); app.absentmotion.editor.MultiSelect.clear(); app.absentmotion.ui.editor.DeskDrop.clear() } }
    CompositionLocalProvider(LocalEditorScope provides scope, LocalDeskEditor provides deskLayout) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    app.absentmotion.editor.PreviewCache.interaction()
                    if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll && deskLayout && app.absentmotion.desk.DeskShortcuts.wheel(state, event, onExit)) event.changes.forEach { it.consume() }
                }
            }
        }) {
            EditorBody(state, onExit)
            if (!state.lookOnly) {
                StylePasteHost(state)
            }
            val color = remember { arrayOfNulls<FullColor>(1) }.also { if (state.fullColor != null) it[0] = state.fullColor }[0]
            Presence(state.fullColor != null) { color?.let { app.absentmotion.ui.editor.panels.NativeOverlayLayer { PhoneScreen(onDismiss = { state.endGesture(); state.fullColor = null }, title = stringResource(R.string.color), onConfirm = { state.endGesture(); state.fullColor = null }) { Box(Modifier.fillMaxSize().presence(rise = 16.dp)) { FullColorPicker(state, it) } } } } }
            if (state.cameraOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { EditorCamera(state, scope) }
            if (state.recordOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { RecordSheet(state, { state.recordOpen = false }) }
        }
    }
}

@Composable
private fun EditorBody(state: EditorState, onExit: () -> Unit) {
    val wide = LocalWide.current
    BackHandler { if (state.previewPanelOpen) state.previewPanelOpen = false else if (!state.stepBack() && !app.absentmotion.platform.PlatformFeatures.desktop && !app.absentmotion.ui.adaptive.DeskLayout.escaping) onExit() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                state.playing = false
                state.engine.audio?.stop()
                state.endGesture()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.playing) { state.engine.setPlaying(state.playing) }
    if (!deskLayout && !wide && state.panel == EditorPanel.EditText && state.selectedId?.let { state.scene.layer(it) }?.kind == "text") {
        PhoneScreen(plain = true) { TextEditor(state) }
        return
    }
    if (!deskLayout && state.drawing != null && state.drawing !is app.absentmotion.editor.PointMode) {
        PhoneScreen(fillWidth = Dp.Infinity) { DrawingEditor(state) }
        return
    }
    PointSession(state)
    val addLibrary = rememberAddLibrary(state.settings.demoMode)
    Playback(state)
    LaunchedEffect(state) { app.absentmotion.media.ModelDetail.budget.drop(1).collect { state.engine.refreshMedia() } }
    LaunchedEffect(state.selectedId) {
        state.beatMarkersOpen = false
        state.beatLinkOpen = false
    }
    LaunchedEffect(state.panel, state.selectedId) {
        state.easingOpen = false
        state.keypad = null
        if (state.panel == EditorPanel.Tools && state.drawing !is app.absentmotion.editor.PointMode) state.keyTarget = null
    }
    if (state.easingHint) AppDialog(
        onDismissRequest = { state.easingHint = false }, title = { Text(stringResource(if (state.easingBetween) R.string.easing_between_title else R.string.add_keyframes_first)) },
        text = { Text(state.easingElsewhere?.let { stringResource(R.string.easing_keys_elsewhere, stringResource(it)) } ?: stringResource(if (state.easingBetween) R.string.easing_between_text else R.string.easing_needs_at_least_two_keyframes)) },
        confirmButton = { DialogPill(stringResource(R.string.ok)) { state.easingHint = false } },
        containerColor = Am.Field, titleContentColor = Am.OnDark, textContentColor = Am.OnDark,
    )
    if (state.ungroupAsk) AppDialog(
        onDismissRequest = { state.ungroupAsk = false },
        text = { Text(stringResource(state.scene.ungroupQuestion(state.selectedId)), color = Am.OnDark) },
        confirmButton = { DialogPill(stringResource(R.string.layer_tool_ungroup)) { state.ungroupAsk = false; state.ungroupSelected() } },
        dismissButton = { DialogPill(stringResource(R.string.cancel), primary = false, editor = true) { state.ungroupAsk = false } },
        containerColor = Am.Field,
    )
    state.pointsAsk?.let { go ->
        AppDialog(
            onDismissRequest = { state.pointsAsk = null },
            text = { Text(stringResource(R.string.shape_points_lose_animation), color = Am.OnDark) },
            confirmButton = { DialogPill(stringResource(R.string.action_continue)) { state.pointsAsk = null; go() } },
            dismissButton = { DialogPill(stringResource(R.string.cancel), primary = false, editor = true) { state.pointsAsk = null } },
            containerColor = Am.Field,
        )
    }
    MissingMediaCheck(state)
    Box(Modifier.fillMaxSize()) {
        if (deskLayout) {
            if (app.absentmotion.platform.PlatformFeatures.desktop) DeskWorkspace(state, onExit, addLibrary)
            else Column(Modifier.fillMaxSize().background(Am.TopBar).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    DeskTopBar(state, onExit, app.absentmotion.desk.LocalDeskMenu.current)
                }
                Box(Modifier.fillMaxWidth().weight(1f)) { DeskWorkspace(state, onExit, addLibrary) }
            }
        } else {
            if (wide) WideEditorBody(state, onExit, addLibrary) else PhoneEditorBody(state, onExit, addLibrary)
            SlideOver(state.effectBrowserOpen) { PhoneScreen(onDismiss = { state.effectBrowserOpen = false }, fillWidth = if (!deskLayout && app.absentmotion.ui.adaptive.adaptiveWindowIsWide()) 0.dp else if (wide && LocalConfiguration.current.screenWidthDp >= 900) Dp.Infinity else 720.dp) { app.absentmotion.ui.editor.effects.EffectBrowser(state) } }
            if (state.quickEffectsOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { app.absentmotion.ui.editor.effects.QuickEffectsPalette(state) { state.quickEffectsOpen = false } }
        }
        if (state.beatMarkersOpen) state.selectedLayer?.takeIf { it.soundUri != null }?.let { BeatMarkerSheet(state, it) { state.beatMarkersOpen = false } }
        if (state.beatLinkOpen) state.selectedLayer?.takeIf { it.soundUri != null }?.let { BeatLinkSheet(state, it) { state.beatLinkOpen = false } }
    }
}

@Composable
private fun SlideOver(open: Boolean, content: @Composable () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(
        open,
        enter = androidx.compose.animation.slideInHorizontally(tween(320, easing = Motion.EaseOut)) { it },
        exit = androidx.compose.animation.slideOutHorizontally(tween(260, easing = Motion.EaseIn)) { it },
    ) {
        app.absentmotion.ui.editor.panels.NativeOverlayLayer {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {}) { content() }
        }
    }
}

@Composable
private fun PhoneEditorBody(state: EditorState, onExit: () -> Unit, addLibrary: AddLibrary) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Am.TopBar).systemBarsPadding().displayCutoutPadding().imePadding()) {
            val available = maxHeight
            val shown = remember { state.bodyShown }
            SideEffect { state.bodyShown = true }
            Column(Modifier.fillMaxSize()) {
                EditorTopBar(state, onExit, Modifier.fillMaxWidth().height(42.dp).enterFade(skip = shown).tutorialGuard(any = true))
                Box(Modifier.fillMaxWidth().weight(1f).tutorialTarget("preview")) {
                    Preview(state, Modifier.fillMaxSize())
                    (state.drawing as? app.absentmotion.editor.PointMode)?.let { PointOverlay(state, it, Modifier.fillMaxSize()) }
                    Presence(state.previewPanelOpen) { PreviewModePanel(state, Modifier.align(Alignment.CenterEnd).presence(slideX = 0.4f).tutorialGuard(any = true)) }
                    AnimateButton(state, Modifier.align(Alignment.BottomEnd))
                    if (state.settings.transitionInPreview) TransitionButton(state, Modifier.align(Alignment.BottomStart).padding(12.dp).tutorialTarget("transition"))
                    HistoryNotes(state, Modifier.align(Alignment.BottomCenter))
                }
                val screen = LocalConfiguration.current
                val defaultLower = if (isTablet(screen.smallestScreenWidthDp)) maxOf(280, screen.screenHeightDp * 2 / 5).dp else 280.dp
                // Resize bar above the play button: drag to trade height
                // between the preview box and the timeline.
                var resizedLower by remember { mutableStateOf<Dp?>(null) }
                var resizeStart by remember { mutableStateOf<Dp?>(null) }
                var resizing by remember { mutableStateOf(false) }
                val maxLower = maxOf(MinLower, available - EditorBars - MinPreview - ResizeBarHeight)
                val wanted = (resizedLower ?: defaultLower).coerceIn(MinLower, maxLower)
                TimelineResizeBar(
                    stringResource(R.string.history_size),
                    Modifier.enterFade(skip = shown),
                    onDragStart = { resizeStart = wanted; resizing = true },
                    onDragEnd = { resizing = false },
                ) { total ->
                    // Absolute from the height at drag start: no accumulation,
                    // no stale-capture jitter.
                    // Quantize to 2dp steps so a drag does not recompose the
                    // whole editor body on every pointer event.
                    resizedLower = (((resizeStart ?: wanted) - total).value / 2f).let { (kotlin.math.round(it) * 2f).dp }.coerceIn(MinLower, maxLower)
                }
                Box(Modifier.fillMaxWidth().height(46.dp).enterFade(skip = shown).tutorialTarget("playbar")) {
                    PlayBar(state, Modifier.fillMaxSize().tutorialGuard(any = true))
                    LevelMeter(state, Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.1.dp))
                }
                val lower = lowerPanelHeight(available, wanted)
                val scroll = androidx.compose.foundation.rememberScrollState()
                // Keep the panel end in view, but not while the resize bar is
                // being dragged: scrolling on every height change there made
                // the timeline jump (kapakapi) under the finger.
                LaunchedEffect(scroll, resizing) {
                    if (!resizing) androidx.compose.runtime.snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) }
                }
                Box(Modifier.fillMaxWidth().height(lower).enterFade(skip = shown).background(Am.TimelineBg).tutorialTarget("timeline").verticalScroll(scroll, enabled = lower < wanted)) {
                    Box(Modifier.fillMaxWidth().height(wanted)) {
                        Timeline(state, Modifier.fillMaxSize())
                        LowerPanels(state, addLibrary)
                    }
                }
            }
        }
}

internal fun lowerPanelHeight(available: Dp, wanted: Dp): Dp = minOf(wanted, maxOf(available - EditorBars - MinPreview, MinLower))

private val EditorBars = 88.dp
private val MinPreview = 120.dp
private val MinLower = 140.dp
private val ResizeBarHeight = 18.dp

@Composable
internal fun LowerPanels(state: EditorState, addLibrary: AddLibrary, top: Boolean = false, transitionHere: Boolean = true) {
    Swap(
        when {
            state.drawing is app.absentmotion.editor.PointMode -> "points" to state.easingOpen
            state.addOpen -> "add"
            MultiSelect.active -> "multi"
            state.selectedId == null -> "button"
            state.panel == EditorPanel.Tools -> if (state.volumeOpen) "volume" to state.easingOpen else "tools"
            else -> state.panel to state.easingOpen
        },
        Modifier.fillMaxSize(),
    ) {
        val rail = LocalRail.current
        val lower = Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth().pointerInput(Unit) {}.tutorialGuard(any = true)
        val tall = (top && (rail || !state.easingOpen) && (state.panel == EditorPanel.Blending || state.panel == EditorPanel.Effects || state.panel == EditorPanel.MoveTransform || (rail && state.panel == EditorPanel.BorderShadow))) ||
            (state.panel == EditorPanel.SpriteController && !state.easingOpen)
        val nativeScale = rail && (state.panel == EditorPanel.Effects || state.panel == EditorPanel.BorderShadow || state.panel == EditorPanel.Blending)
        when {
            state.drawing is app.absentmotion.editor.PointMode -> if (state.easingOpen && !rail) {
                app.absentmotion.ui.editor.panels.PhoneFit(lower.height(PanelHeight).tutorialTarget("panel")) {
                    app.absentmotion.ui.editor.panels.EasingPanel(state, Modifier.fillMaxSize())
                }
            } else {
                Box(lower.height(PanelHeight).background(Am.Panel).tutorialTarget("panel")) { (state.drawing as? app.absentmotion.editor.PointMode)?.let { PointPanel(state, it) } }
            }
            state.addOpen -> AddPopup(state, lower.height(AddPopupHeight).tutorialTarget("add_panel"), addLibrary)
            MultiSelect.active -> MultiBar(state, lower.height(48.dp))
            state.selectedId == null -> {
                if (transitionHere && !state.settings.transitionInPreview) TransitionButton(state, Modifier.align(Alignment.BottomEnd).padding(bottom = 58.dp).tutorialTarget("transition"), fromEnd = true)
                AddButton(state, Modifier.align(Alignment.BottomEnd).tutorialTarget("add"))
            }
            state.volumeOpen && state.panel == EditorPanel.Tools -> key(state.selectedId) { app.absentmotion.ui.editor.panels.PhoneFit(lower.height(PanelHeight).tutorialTarget("panel")) { VolumePanel(state, Modifier.fillMaxSize()) } }
            state.panel == EditorPanel.Tools -> LayerTools(state, (if (top) lower else lower.height(PanelHeight)).tutorialTarget("tools"), side = top)
            nativeScale -> LayerPanel(state, lower.fillMaxHeight().tutorialTarget("panel"))
            else -> app.absentmotion.ui.editor.panels.PhoneFit((if (tall) lower.fillMaxHeight() else lower.height(PanelHeight)).tutorialTarget("panel")) { LayerPanel(state, Modifier.fillMaxSize()) }
        }
    }
    Swap(state.keypad, Modifier.fillMaxSize(), rise = 0.dp) {
        state.keypad?.let { ValueKeypad(it, onClose = { state.keypad = null }, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun Playback(state: EditorState) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(state.playing) {
        view.keepScreenOn = state.playing
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(state.countInRemaining) {
        if (state.countInRemaining > 0) { kotlinx.coroutines.delay(1000); state.countInStep() }
    }
    LaunchedEffect(state.playing) {
        if (!state.playing) return@LaunchedEffect
        if (state.frame >= state.scene.lastFrame) state.frame = 0
        val audio = state.engine.audio
        audio?.quality = state.settings.audioResampling
        try {
            var startFrame = state.frame
            var startMs = state.scene.frameStart(startFrame)
            var speed = state.settings.playbackSpeed
            var audible = audio?.play(startMs.toDouble(), speed / 4.0) == true
            var startNanos = withFrameNanos { it }
            var shown = startFrame
            while (state.playing) {
                val now = withFrameNanos { it }
                if (audible && audio?.interrupted == true) { state.playing = false; break }
                if (state.settings.playbackSpeed != speed) {
                    speed = state.settings.playbackSpeed
                    if (audible) audio?.changeSpeed(speed / 4.0) else { startFrame = state.frame; startNanos = now }
                }
                if (state.frame != shown) {
                    startFrame = state.frame
                    startMs = state.scene.frameStart(startFrame)
                    startNanos = now
                    audible = audio?.play(startMs.toDouble(), speed / 4.0) == true
                }
                val fps = state.scene.fps
                val frame = if (audible) {
                    val ms = audio?.positionMs() ?: startMs.toDouble()
                    startFrame + ((ms - startMs).coerceAtLeast(0.0) * fps / 1000.0 + 0.25).toInt()
                } else {
                    startFrame + previewFrameOffset(now - startNanos, fps, speed)
                }
                if (frame > state.scene.lastFrame) {
                    if (state.settings.loopingPlay && state.scene.lastFrame > 0) {
                        startFrame = 0
                        startMs = state.scene.frameStart(0)
                        startNanos = now
                        audible = audio?.play(startMs.toDouble(), speed / 4.0) == true
                        state.frame = 0
                    } else {
                        state.parkAtEnd()
                        state.playing = false
                    }
                } else {
                    state.frame = maxOf(frame, startFrame)
                }
                shown = state.frame
                audio?.frameShown(shown, state.scene.frameStart(shown))
            }
        } finally {
            audio?.stop()
            withContext(NonCancellable) { state.engine.timing().takeUnless { "\"samples\":0," in it || it == "{}" }?.let { Log.i("AMPlay", it) } }
        }
    }
}

internal fun previewFrameOffset(elapsedNanos: Long, fps: Int, speed: Int): Int =
    ((elapsedNanos.toDouble() * fps * speed / 4.0 + 250_000_000.0) / 1_000_000_000.0).toInt()


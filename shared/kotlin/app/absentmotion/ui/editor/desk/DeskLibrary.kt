package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import app.absentmotion.R
import app.absentmotion.editor.*
import app.absentmotion.model.ShapeCatalog
import app.absentmotion.platform.Hint
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.tutorial.tutorialTarget
import app.absentmotion.ui.tutorial.tutorialGuard

private class Section(val title: Int, val rail: Int, val icon: ImageVector)

private val Sections = listOf(
    Section(R.string.add_tab_media, R.string.add_tab_media, ChromeIcons.MediaTab),
    Section(R.string.add_tab_audio, R.string.add_tab_audio, ChromeIcons.AudioTab),
    Section(R.string.add_tab_shape, R.string.add_tab_shape, ChromeIcons.ShapeTab),
    Section(R.string.add_quick_text, R.string.add_quick_text, ChromeIcons.TextTool),
    Section(R.string.add_tab_object_asset, R.string.desk_objects, ChromeIcons.ObjectTab),
    Section(R.string.desk_draw, R.string.desk_draw, ChromeIcons.Freehand),
)

internal val DeskRailHeight = (Sections.size * 54 + 8).dp

@Composable
internal fun DeskLibraryRail(selected: Int, expanded: Boolean, modifier: Modifier, select: (Int) -> Unit) {
    Column(modifier.background(Am.Panel).tutorialTarget("lib_rail").deskVerticalScroll().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sections.forEachIndexed { index, section ->
            val title = stringResource(section.title)
            val active = expanded && selected == index
            val tint = if (active) Am.Accent else Am.OnDark
            Hint(title) {
                val source = remember { MutableInteractionSource() }
                val hovered by source.collectIsHoveredAsState()
                Column(Modifier.width(56.dp).height(54.dp).tutorialTarget(when (index) { 0 -> "lib_tab_media"; 1 -> "lib_tab_audio"; 3 -> "lib_tab_text"; else -> null }).clip(RoundedCornerShape(8.dp)).background(if (active) Am.Accent.copy(alpha = .16f) else if (hovered) Am.Field else androidx.compose.ui.graphics.Color.Transparent)
                    .tutorialGuard().hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable { select(index) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(section.icon, null, Modifier.size(22.dp), tint = tint)
                    Text(stringResource(section.rail), Modifier.fillMaxWidth().padding(top = 3.dp), color = if (active) Am.Accent else Am.OnDarkDim,
                        lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Clip, textAlign = TextAlign.Center,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(9.sp, 12.sp))
                }
            }
        }
    }
}

@Composable
internal fun DeskLibrary(state: EditorState, library: AddLibrary, tab: Int, modifier: Modifier, close: () -> Unit) {
    Column(modifier.background(Am.Panel)) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Sections[tab].title), Modifier.weight(1f), color = Am.OnDark, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DeskIcon(ChromeIcons.Close, deskShortcut(R.string.action_close, deskKeys("Library", "${DeskMod}1")), shortcut = app.absentmotion.desk.Shortcut.Library, action = close)
        }
        Box(Modifier.weight(1f).fillMaxWidth().tutorialGuard(any = true)) {
            when (tab) {
                0 -> DeskMedia(state, library)
                1 -> DeskAudio(state, library)
                2 -> DeskGrid(Modifier.fillMaxSize()) {
                    items(ShapeCatalog.all) { shape ->
                        DeskTile(state, stringResource(shape.title), { ShapeThumbnail(shape, state.engine, Modifier.size(44.dp)) }) { state.addShape(shape) }
                    }
                }
                3 -> DeskGrid(Modifier.fillMaxSize()) {
                    item { DeskIconTile(state, stringResource(R.string.add_quick_text), ChromeIcons.TextTool, target = "lib_text") { state.addText() } }
                }
                4 -> DeskObjects(state)
                else -> Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeskToolRow(ChromeIcons.Freehand, stringResource(R.string.add_quick_freehand_brush), stringResource(R.string.desk_draw_freehand_hint)) { state.startFreehand() }
                    DeskToolRow(ChromeIcons.VectorDrawing, stringResource(R.string.add_quick_pen_tool), stringResource(R.string.desk_draw_pen_hint)) { state.startVectorDrawing() }
                }
            }
        }
    }
}

@Composable
internal fun DeskGrid(modifier: Modifier, top: Any? = null, content: LazyGridScope.() -> Unit) {
    val grid = rememberLazyGridState()
    var shownTop by remember { mutableStateOf(top) }
    LaunchedEffect(top) { if (top != shownTop) { shownTop = top; grid.scrollToItem(0) } }
    LazyVerticalGrid(GridCells.Adaptive(80.dp), modifier.deskScrollbar(grid), grid, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun DeskTile(state: EditorState, label: String, picture: @Composable () -> Unit, reveal: (() -> Unit)? = null, direct: Boolean = true, detail: String? = null, remove: DeskRemove? = null, target: String? = null, enabled: Boolean = true, add: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    if (remove != null && app.absentmotion.platform.PlatformFeatures.desktop) {
        val removeNow = remember { { remove.run(false) } }
        DisposableEffect(hovered) {
            if (hovered) DeskDrop.removeHovered = removeNow
            onDispose { if (DeskDrop.removeHovered === removeNow) DeskDrop.removeHovered = null }
        }
    }
    val body: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().tutorialTarget(target).tutorialGuard().alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(8.dp)).background(if (hovered && enabled) Am.Button else Am.Field).hoverable(source)
                .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier).then(if (direct && enabled) Modifier.deskDrag(state, label, add, picture) else Modifier).clickable(enabled = enabled, onClick = add).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(4.dp)), Alignment.Center) { picture() }
            Column(Modifier.fillMaxWidth().height(32.dp).padding(top = 4.dp), Arrangement.Center) {
                Text(label, Modifier.fillMaxWidth(), color = Am.OnDark, fontSize = 12.sp, lineHeight = 14.sp, maxLines = if (detail == null) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (detail != null) Text(detail, Modifier.fillMaxWidth(), color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
    DeskTip(if (detail != null) "$label · $detail" else label) { if (direct && enabled) DeskContext(add, reveal, remove) { body() } else body() }
}

@Composable
internal fun DeskToolRow(icon: ImageVector, title: String, description: String, add: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (hovered) Am.Button else Am.Field).hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = add).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Am.Panel), Alignment.Center) { Icon(icon, null, Modifier.size(26.dp), tint = Am.OnDark) }
        Column(Modifier.weight(1f)) {
            Text(title, color = Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(description, Modifier.padding(top = 2.dp), color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun DeskIconTile(state: EditorState, label: String, icon: ImageVector, direct: Boolean = true, target: String? = null, enabled: Boolean = true, add: () -> Unit) {
    DeskTile(state, label, { Icon(icon, null, Modifier.size(36.dp), tint = Am.OnDark) }, direct = direct, target = target, enabled = enabled, add = add)
}

@Composable
internal fun Modifier.deskDrag(state: EditorState, label: String, add: () -> Unit, picture: @Composable () -> Unit): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val latest by rememberUpdatedState(add)
    val latestPicture by rememberUpdatedState(picture)
    val live = remember { BooleanArray(1) }
    DisposableEffect(Unit) { onDispose { if (live[0]) DeskDrop.clear() } }
    return onGloballyPositioned { origin = it.positionInWindow() }.pointerInput(state, label) {
        fun beginDrag(at: Offset) {
            live[0] = true
            DeskDrop.item = DropItem(label) { latest() }
            DeskGhost.picture = latestPicture
            DeskDrop.at = origin + at
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            if (down.type != PointerType.Mouse) {
                val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                beginDrag(longPress.position)
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == longPress.id } ?: break
                        if (!change.pressed) {
                            val hadConsumed = change.isConsumed
                            change.consume()
                            if (!hadConsumed) finishDeskDrop(state, DeskDrop.at) { latest() }
                            break
                        }
                        DeskDrop.at = origin + change.position
                        change.consume()
                    }
                } finally {
                    live[0] = false
                    DeskDrop.clear()
                }
            } else {
                val gate = maxOf(viewConfiguration.touchSlop * 2f, 20.dp.toPx())
                var started = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (started && !change.isConsumed) finishDeskDrop(state, DeskDrop.at) { latest() }
                            break
                        }
                        if (!started) {
                            if ((change.position - down.position).getDistance() < gate) continue
                            started = true
                            beginDrag(change.position)
                            change.consume()
                        } else {
                            DeskDrop.at = origin + change.position
                            change.consume()
                        }
                    }
                } finally {
                    live[0] = false
                    DeskDrop.clear()
                }
            }
        }
    }
}

private class AtPointer(private val at: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        (anchorBounds.left + at.x).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        (anchorBounds.top + at.y).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
    )
}

internal class DeskRemove(val inUse: Boolean, val folder: String?, val run: (unlinkFolder: Boolean) -> Unit)

@Composable
internal fun DeskContext(add: () -> Unit, reveal: (() -> Unit)? = null, remove: DeskRemove? = null, menu: (@Composable (close: () -> Unit) -> Unit)? = null, content: @Composable () -> Unit) {
    var at by remember { mutableStateOf<IntOffset?>(null) }
    Box(Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && (event.buttons.isSecondaryPressed || mac && event.keyboardModifiers.isCtrlPressed)) {
                    val position = event.changes.first().position
                    at = IntOffset(position.x.toInt(), position.y.toInt())
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }) {
        content()
        at?.let { point ->
            MenuPopup(remember(point) { AtPointer(point) }, { at = null }) {
                if (menu != null) menu { at = null } else {
                MenuRow(stringResource(R.string.desk_add)) { at = null; add() }
                if (reveal != null && app.absentmotion.platform.PlatformFeatures.userFiles) MenuRow(stringResource(R.string.desk_reveal_file)) { at = null; reveal() }
                if (remove != null) {
                    if (app.absentmotion.platform.PlatformFeatures.desktop) MenuRow(stringResource(R.string.desk_remove_media), subText = stringResource(if (remove.inUse) R.string.desk_remove_media_used else R.string.desk_remove_media_note), divider = true) { at = null; remove.run(false) }
                    if (remove.folder != null) MenuRow(stringResource(R.string.desk_unlink_folder, remove.folder), divider = !app.absentmotion.platform.PlatformFeatures.desktop) { at = null; remove.run(true) }
                }
                }
            }
        }
    }
}

internal object DeskGhost { var picture by mutableStateOf<(@Composable () -> Unit)?>(null) }

@Composable
internal fun DeskObjects(state: EditorState) {
    var speaking by remember { mutableStateOf(false) }
    DeskGrid(Modifier.fillMaxSize()) {
        item { DeskIconTile(state, stringResource(R.string.camera), PanelIcons.Camera, enabled = !state.inGroup) { state.addCamera() } }
        item { DeskIconTile(state, stringResource(R.string.structure_null), ChromeIcons.NullObject) { state.addNull() } }
        item { DeskIconTile(state, stringResource(R.string.structure_adjustment), ChromeIcons.Adjustment) { state.addAdjustment() } }
        item { DeskIconTile(state, stringResource(R.string.text_to_speech), ChromeIcons.Captions, direct = false) { speaking = true } }
    }
    if (speaking) VoiceSheet(state) { speaking = false }
}


package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.theme.Am

/**
 * Null-connection mode (HighXSin change list 43). UI-only state: the actual
 * connection is the existing layer "parent" attribute, so it stays saved in
 * the project even when the handles/lines are hidden again.
 */
internal object NullConnect {
    /** Connect handles are shown beside every layer bar and can be dragged. */
    var modeOn by mutableStateOf(false)

    /** Curved child -> parent lines are shown (arrow ends on the parent). */
    var showLines by mutableStateOf(false)

    /** Layer whose handle is being dragged, and where the finger is now. */
    var dragFrom by mutableStateOf<Long?>(null)
    var dragAt by mutableStateOf<Offset?>(null)

    fun toggleMode() {
        modeOn = !modeOn
        if (!modeOn) {
            showLines = false
            dragFrom = null
            dragAt = null
        }
    }

    /** Parent/child button beside Delete: show/hide handles + connection lines. */
    fun toggleLines() {
        showLines = !showLines
        modeOn = showLines
        if (!showLines) {
            dragFrom = null
            dragAt = null
        }
    }
}

/** Two linked squares with a connector dot; accent-coloured while connect mode is on. */
@Composable
internal fun NullConnectIcon(active: Boolean, modifier: Modifier = Modifier) {
    val ink = if (active) Am.Accent else Am.OnDark
    Canvas(modifier.size(26.dp)) {
        val d = density
        val line = 1.7f * d
        // Child square (lower left) and Null square (upper right), joined by a curve.
        drawRoundRect(ink, Offset(2.5f * d, 14f * d), Size(9f * d, 9f * d), CornerRadius(2f * d), style = Stroke(line))
        drawRoundRect(ink, Offset(14.5f * d, 2.5f * d), Size(9f * d, 9f * d), CornerRadius(2f * d), style = Stroke(line))
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(11.5f * d, 15f * d)
            cubicTo(17f * d, 15f * d, 9f * d, 11f * d, 14.5f * d, 9f * d)
        }
        drawPath(path, ink, style = Stroke(line, cap = StrokeCap.Round))
        drawCircle(ink, 2f * d, Offset(7f * d, 18.5f * d))
        drawCircle(ink, 2f * d, Offset(19f * d, 7f * d))
    }
}

/**
 * Resize bar above the play button (change list 23): drag vertically to make
 * the timeline taller / the preview smaller, or the other way round.
 * [onDragStart] fires once when the drag begins (capture the height then);
 * [onDrag] receives the TOTAL vertical drag since the start in dp
 * (positive = dragged down), so the caller sets an absolute height from
 * start height + total instead of accumulating per-event deltas. The old
 * per-event delta version captured a stale height in pointerInput(Unit)
 * and the bar jittered back and forth (kapakapi).
 */
@Composable
internal fun TimelineResizeBar(
    description: String,
    modifier: Modifier = Modifier,
    onDragStart: () -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDrag: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val start by androidx.compose.runtime.rememberUpdatedState(onDragStart)
    val end by androidx.compose.runtime.rememberUpdatedState(onDragEnd)
    val drag by androidx.compose.runtime.rememberUpdatedState(onDrag)
    Box(
        modifier
            .fillMaxWidth()
            .height(18.dp)
            .background(Am.TimelineBg)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f; start() },
                    onDragEnd = { total = 0f; end() },
                    onDragCancel = { total = 0f; end() },
                ) { change, dragAmount ->
                    change.consume()
                    total += dragAmount
                    drag(with(density) { total.toDp() })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(52.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(2.5.dp))
                .background(Am.OnDarkDim.copy(alpha = 0.75f)),
        )
    }
}

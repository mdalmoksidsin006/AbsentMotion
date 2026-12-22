package app.absentmotion.ui.editor

import app.absentmotion.model.finiteDouble
import app.absentmotion.model.loopStart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import app.absentmotion.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.absentmotion.audio.Waveforms
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.VideoTiming
import app.absentmotion.model.XmlNode
import kotlin.math.max
import kotlin.math.min
import app.absentmotion.ui.theme.Am

private val AudioBar get() = Am.AudioBar
private val AudioWave get() = Am.AudioWave
private val AudioShadow get() = Am.PreviewBg

@Composable
internal fun LoadWaveforms(scene: Scene) {
    val context = LocalContext.current
    val uris = scene.layers.filter { it.kind == "audio" }.mapNotNull { it.node["src"] }.toSet()
    LaunchedEffect(uris) { uris.forEach { Waveforms.request(context, it) } }
}

private val timings = HashMap<Long, Pair<java.lang.ref.WeakReference<XmlNode>, VideoTiming>>()

internal fun timingOf(layer: Layer): VideoTiming {
    val cached = timings[layer.id]
    if (cached != null && cached.first.get() === layer.node) return cached.second
    if (timings.size > 512) timings.clear()
    return VideoTiming(layer).also { timings[layer.id] = java.lang.ref.WeakReference(layer.node) to it }
}

internal fun DrawScope.drawAudioBar(outline: Path, layer: Layer, left: Float, right: Float, top: Float, bottom: Float, pxPerMs: Float) {
    val radius = 2.dp.toPx()
    val from = max(left, -2 * radius)
    val to = min(right, size.width + 2 * radius)
    if (from >= to) return
    drawRect(AudioShadow, Offset(from, bottom - radius), Size(to - from, radius + 2.dp.toPx()))
    drawRoundRect(AudioBar, Offset(from, top), Size(to - from, bottom - top), CornerRadius(radius))
    clipRect(left = from, top = top, right = to, bottom = bottom) {
        // Waveform lives only under the audio layer: a baseline along the
        // bottom of the audio bar, with peaks rising from it where a beat
        // hits (higher for a harder beat). See AudioPeaks.beatPeak.
        // All columns go into one Path: one draw op per audio row per frame
        // instead of ~180 separate lines.
        val base = bottom - 2.dp.toPx()
        drawLine(AudioWave.copy(alpha = 0.6f), Offset(from, base), Offset(to, base), 1.dp.toPx())
        val peaks = layer.node["src"]?.let { Waveforms.peaks(it) } ?: return@clipRect
        val timing = timingOf(layer)
        val loopFrom = layer.loopStart?.toDouble()
        val inMs = loopFrom ?: layer.node["inTime"]?.finiteDouble() ?: 0.0
        val outMs = layer.node["outTime"]?.finiteDouble() ?: Double.MAX_VALUE
        val span = (outMs - inMs).coerceAtLeast(1.0).takeIf { loopFrom != null && outMs != Double.MAX_VALUE }
        val column = 2.dp.toPx()
        val room = (bottom - top) - 5.dp.toPx()
        val minHeight = 0.5.dp.toPx()
        outline.rewind()
        var x = left + column * kotlin.math.floor((from - left) / column)
        while (x < to) {
            val raw = timing.mediaMs((x - left) / pxPerMs.toDouble())
            val a = span?.let { inMs + ((raw - inMs) % it + it) % it } ?: raw
            val b = a + timing.mediaMs((x + column - left) / pxPerMs.toDouble()) - raw
            if (a >= inMs && a < outMs) {
                val height = max(minHeight, peaks.beatPeak(a, max(a, b)) * room)
                outline.moveTo(x + column / 2, base - height)
                outline.lineTo(x + column / 2, base)
            }
            x += column
        }
        drawPath(outline, AudioWave, style = Stroke(column * 0.6f, cap = StrokeCap.Butt))
    }
}

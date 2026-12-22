package app.absentmotion.export

import android.hardware.HardwareBuffer
import app.absentmotion.engine.EngineThread
import app.absentmotion.model.Scene
import app.absentmotion.platform.PlatformFeatures
import java.io.OutputStream

internal class ByteCounter : OutputStream() {
    var bytes = 0L
    override fun write(value: Int) { bytes++ }
    override fun write(data: ByteArray, offset: Int, length: Int) { bytes += length }
}

internal fun drawSamples(frames: Int): List<Int> {
    val last = (frames - 1).coerceAtLeast(0)
    return listOf(0, 1, frames / 3, frames / 3 + 1, frames * 2 / 3, frames * 2 / 3 + 1).map { it.coerceIn(0, last) }
}

internal fun drawingMs(times: List<Double>, interpolation: FrameInterpolation): Double = when {
    PlatformFeatures.desktop || interpolation == FrameInterpolation.Off -> times.filterIndexed { i, _ -> i % 2 == 1 }.sorted()[1]
    else -> times.drop(2).average()
}

internal suspend fun measureVideoDraw(engine: EngineThread, scene: Scene, settings: ExportSettings): Double {
    val (width, height) = exportSize(scene, settings.shortSide, even = true)
    engine.checkSample(width, height)
    val frames = frameCount(scene, settings.fps)
    val buffer = HardwareBuffer.create(width, height, HardwareBuffer.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
    try {
        return engine.exportSession(scene, settings.smoothing, settings.fps) {
            try {
                val times = drawSamples(frames).map { index ->
                    val started = System.nanoTime()
                    check(renderInto(buffer, frameTimeMs(scene, settings.fps, index))) { "Cannot sample the drawing time" }
                    (System.nanoTime() - started) / 1e6
                }
                drawingMs(times, settings.interpolation)
            } finally {
                releaseBuffers()
            }
        }
    } finally {
        buffer.close()
    }
}

private suspend fun EngineThread.checkSample(width: Int, height: Int) {
    val side = maxPictureSize()
    check(width <= side && height <= side && stillFits(width, height)) { "Too large to sample ${width}x$height" }
}


package app.absentmotion.ai

import androidx.annotation.StringRes
import app.absentmotion.Feature
import app.absentmotion.R
import app.absentmotion.Risk
import app.absentmotion.RiskAsk
import app.absentmotion.Tier
import app.absentmotion.Unlock
import app.absentmotion.i18n.AppText
import app.absentmotion.i18n.UiText
import app.absentmotion.i18n.txt
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import app.absentmotion.editor.EditorPanel
import app.absentmotion.editor.EditorState
import app.absentmotion.export.holdingVideo
import app.absentmotion.library.CrashLogs
import app.absentmotion.model.Layer
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.XmlNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.sqrt

enum class AiAction(@StringRes val title: Int) {
    Background(R.string.ai_remove_background), Video(R.string.ai_remove_background_video);

    val offered: Boolean get() = BackgroundRemoval.AVAILABLE

    val aliases: List<String> get() = emptyList()

    fun unavailable(layer: Layer?): UiText? = when (this) {
        Background -> when {
            layer?.mediaFill?.video != false -> txt(R.string.ai_select_image_layer)
            layer.aiBuried(AiKind.Background) -> txt(R.string.ai_undo_newer_first)
            else -> null
        }
        Video -> when {
            layer?.mediaFill?.video != true -> txt(R.string.ai_select_video_layer)
            layer.shape.isEmpty() -> txt(R.string.ai_select_video_layer)
            else -> null
        }
    }
}

internal data class AiMedia(val file: File, val declaration: MediaDeclaration)
internal typealias AiProgress = suspend (Float, String) -> Unit

class AiTools(private val context: Context, private val state: EditorState, private val scope: CoroutineScope) {
    var running by mutableStateOf<AiAction?>(null)
        private set
    var last by mutableStateOf<AiAction?>(null)
        private set
    var progress by mutableStateOf(0f)
        private set
    var message by mutableStateOf("")
        private set
    var retry by mutableStateOf<AiAction?>(null)
        private set
    var videoSetup by mutableStateOf<Layer?>(null)
    var videoSide by mutableIntStateOf(MatteSides[1])
    var cutoutSetup by mutableStateOf<Layer?>(null)
    var cutoutQuality by mutableStateOf(CutoutQuality.Standard)
    internal var subject by mutableStateOf<List<Tap>>(emptyList())
    internal var edge by mutableStateOf(MatteEdge())
    private var job: Job? = null
    private val unlock = Unlock()
    var risk by mutableStateOf<RiskAsk?>(null)

    fun ask(risk: Risk?, go: () -> Unit) {
        if (risk == null) go() else this.risk = RiskAsk(listOf(risk)) { unlock.confirm(listOf(risk, struggle)); go() }
    }

    private val struggle = Risk(AiVerdict.Cannot, txt(R.string.ai_phone_cannot))

    private fun risks(action: AiAction, confirmed: Boolean, struggles: Boolean): List<Risk> = listOfNotNull(
        Tier.risk(Feature.BestCutout).takeIf { confirmed && action == AiAction.Background && cutoutSetup != null && BestCutout.offered && cutoutQuality == CutoutQuality.Best },
        struggle.takeIf { struggles },
    )

    private suspend fun <T> holdingPreview(action: AiAction, block: suspend () -> T): T =
        if (action == AiAction.Background) block() else holdingVideo(state.engine::holdVideo, state.engine::releaseVideo, block)

    fun cancel() { job?.cancel(); message = AppText.get(R.string.ai_cancelling) }
    fun dismiss() { message = ""; retry = null }

    fun apply(action: AiAction, confirmed: Boolean = false, target: Long? = null, struggles: Boolean = false) {
        if (running != null) return
        val layer = (target ?: state.selectedId)?.let(state.scene::layer)
        action.unavailable(layer)?.let { message = AppText.get(it); return }
        layer ?: return
        val risks = risks(action, confirmed, struggles)
        unlock.pending(risks).takeIf { it.isNotEmpty() }?.let { open ->
            risk = RiskAsk(open) { unlock.confirm(open + struggle); apply(action, confirmed, target, struggles) }
            return
        }
        if (action == AiAction.Video && !confirmed) {
            if (retry != action) subject = emptyList()
            dismiss()
            videoSetup = layer
            return
        }
        if (action == AiAction.Background && !confirmed) {
            if (retry != action) Cutout.parse(layer.backgroundMark?.node?.get("option")).let { subject = it.keep; edge = it.edge }
            dismiss()
            cutoutQuality = if (AiModel.Cutout.installed(context)) CutoutQuality.Best else CutoutQuality.Standard
            cutoutSetup = layer
            return
        }
        if (action == AiAction.Background && cutoutSetup != null && BestCutout.offered) CutoutChoice.of(context).choose(cutoutQuality)
        val quality = if (BestCutout.offered && cutoutSetup != null) cutoutQuality else if (BestCutout.kept) CutoutChoice.of(context).quality(true) else CutoutQuality.Standard
        unlock.spend()
        cutoutSetup = null
        videoSetup = null
        state.playing = false
        running = action; last = action; progress = 0f; message = AppText.get(R.string.ai_preparing); retry = null
        job = scope.launch {
            var result: AiMedia? = null
            var committed = false
            var fallback: Int? = null
            try { CrashLogs.during("running AI ${action.name.lowercase()}") { Tier.unlocking(risks.mapNotNull { it.key as? Feature }) { holdingPreview(action) {
                val report: AiProgress = { fraction, text ->
                    withContext(Dispatchers.Main) { progress = fraction.coerceIn(0f, 1f); message = text }
                }
                if (action == AiAction.Video) {
                    val media = checkNotNull(state.scene.media(layer.mediaFill!!.uri)) { AppText.get(R.string.ai_video_missing) }
                    val keep = subject
                    val matte = withContext(Dispatchers.IO) { VideoBackground.run(context, layer, media, videoSide, keep, report).also { result = it.media } }
                    ensureActive()
                    check(state.scene.layer(layer.id) == layer) { AppText.get(R.string.ai_layer_changed) }
                    val groupId = Layer.newId()
                    val next = checkNotNull(state.scene.withVideoMatte(layer, matte.media.declaration, matte.frameWidth, matte.frameHeight, Layer.newId(), groupId)) { AppText.get(R.string.ai_cannot_mask) }
                    state.edit { next.update(groupId) { it.withAiMark(AiKind.Video, null, null) } }
                    state.selectedId = groupId
                } else {
                    val mark = layer.backgroundMark
                    val source = mark?.original ?: layer.node["fillImage"]!!
                    val original = state.scene.media(source) ?: mark?.media
                    val cutout = Cutout(subject, edge)
                    var note: Int? = null
                    withContext(Dispatchers.IO) {
                        val limit = state.engine.maxPictureSize()
                        result = bestOrStandard(quality,
                            install = {
                                if (!AiModel.Cutout.installed(context)) report(0f, AppText.get(R.string.ai_downloading_model))
                                BestCutout.install(context) { fraction -> progress = fraction.coerceIn(0f, 1f) }
                            },
                            best = { BestCutout.run(context, source, original, limit, cutout, report) },
                            standard = {
                                smallOrStandard(
                                    install = {
                                        if (!AiModel.CutoutSmall.installed(context)) report(0f, AppText.get(R.string.ai_downloading_model))
                                        BestCutout.installSmall(context) { fraction -> progress = fraction.coerceIn(0f, 1f) }
                                    },
                                    small = { BestCutout.runSmall(context, source, original, limit, cutout, report) },
                                    standard = { BackgroundRemoval.run(context, source, original, limit, cutout, report) },
                                )
                            },
                        ).also { note = it.note }.value
                    }
                    ensureActive()
                    check(state.scene.layer(layer.id) == layer) { AppText.get(R.string.ai_layer_changed) }
                    val output = result!!
                    state.edit { scene ->
                        scene.update(layer.id) { current ->
                            val base = if (mark == null) current.withoutAiMark(AiKind.Background) else current
                            base.copy(node = base.node.with(AiKind.Background.attribute!!, output.declaration.uri))
                                .withAiMark(AiKind.Background, base.node[AiKind.Background.attribute], output.declaration.uri, cutout.option, original)
                        }.withMedia(output.declaration)
                    }
                    fallback = note
                }
                committed = true
                message = fallback?.let { AppText.get(it) } ?: ""
                if (fallback == null && state.panel != EditorPanel.Speed) {
                    state.panel = EditorPanel.Tools
                    state.effectBrowserOpen = false
                }
            } } } } catch (_: CancellationException) {
                message = AppText.get(R.string.ai_cancelled)
            } catch (e: ModelNotReady) {
                message = e.message ?: AppText.get(R.string.ai_model_not_ready_default); retry = action
            } catch (e: Exception) {
                message = app.absentmotion.i18n.failureText(AppText.get(R.string.ai_unable_to_process), e); retry = action
            } catch (_: OutOfMemoryError) {
                message = AppText.get(if (action == AiAction.Background) R.string.ai_out_of_memory_image else R.string.ai_out_of_memory_media); retry = action
            } catch (_: LinkageError) {
                message = AppText.get(R.string.ai_background_unavailable)
            } finally {
                if (!committed) result?.file?.delete()
                running = null
            }
        }
    }
}

internal const val MAX_MATTE_PIXELS = 16_000_000L

internal fun matteLimit(width: Int, height: Int, limit: Int, maxPixels: Long = MAX_MATTE_PIXELS): Int {
    val side = maxOf(width, height)
    val fit = (side * sqrt(maxPixels.toDouble() / (width.toLong() * height))).toLong()
    return minOf(limit.toLong(), fit).toInt().coerceAtLeast(1)
}

internal fun aiFile(context: Context, extension: String): File {
    val directory = File(checkNotNull(context.getExternalFilesDir(null)) { AppText.get(R.string.ai_storage_unavailable) }, "ai")
    check(directory.isDirectory || directory.mkdirs()) { AppText.get(R.string.ai_storage_cannot_create) }
    return File(directory, "${UUID.randomUUID()}.$extension")
}

internal fun aiMedia(context: Context, file: File, type: String, extra: Map<String, String>): AiMedia {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
    return AiMedia(file, MediaDeclaration(XmlNode("media", linkedMapOf(
        "uri" to uri, "filename" to file.name, "title" to file.name, "type" to type,
        "size" to "${file.length()}", "infoUpdated" to "${System.currentTimeMillis()}",
    ) + extra)))
}

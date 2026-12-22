package app.absentmotion.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.effects.EffectCatalog
import app.absentmotion.engine.EngineThread
import app.absentmotion.export.formatBytes
import app.absentmotion.library.CommunityClient
import app.absentmotion.library.CommunityDamagedException
import app.absentmotion.library.communityDownloadSource
import app.absentmotion.library.CommunityIndex
import app.absentmotion.library.CommunityItem
import app.absentmotion.library.installedIn
import app.absentmotion.library.coverContent
import androidx.compose.runtime.collectAsState
import app.absentmotion.library.CommunityItemUnavailable
import app.absentmotion.library.CommunityWriteException
import app.absentmotion.platform.MobileDataRefused
import app.absentmotion.library.CommunityKind
import app.absentmotion.library.MediaAccess
import app.absentmotion.library.PresetStore
import app.absentmotion.library.addCommunityPreset
import app.absentmotion.media.pictureSample
import app.absentmotion.platform.BitmapFactory
import app.absentmotion.platform.EffectPicture
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.PlatformFeatures
import app.absentmotion.platform.Toast
import app.absentmotion.platform.asImageBitmap
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.ThemeFade
import java.io.File
import java.text.NumberFormat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

internal var sessionIndex: CommunityIndex? = null
private val communityFiles = EffectCatalog(open = { File(it).inputStream() })
private var sessionAllowedState by mutableStateOf(false)
private var sessionExplicitlyCleared = false
internal var sessionAllowed: Boolean
    get() = sessionAllowedState
    set(value) {
        sessionAllowedState = value
        sessionExplicitlyCleared = !value
    }

private fun bundledPackLogoBytes(context: android.content.Context, item: CommunityItem): ByteArray? {
    if (item.kind != CommunityKind.Effect) return null
    val name = item.name.takeIf { it == "toji-motion" || it == "ultra-motion" } ?: return null
    return runCatching { context.assets.open("effect-packs/$name.png").use { it.readBytes() } }.getOrNull()
}

private class ActiveDownload(
    val http: TrustedHttp,
    val job: Job,
    val cancelled: AtomicBoolean
)

@Composable
internal fun ToolCommunityLogo(item: CommunityItem, modifier: Modifier, tint: androidx.compose.ui.graphics.Color = Am.Navy) {
    val context = LocalContext.current
    val logo by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.vector.ImageVector?>(null, item.thumbnail) {
        value = withContext(Dispatchers.IO) { runCatching { CommunityClient(context.cacheDir).thumbnail(item)?.decodeToString()?.let(app.absentmotion.tools.custom.ToolLogo::parse) }.getOrNull() }
    }
    Icon(logo ?: HomeIcons.ToolsTab, null, modifier, tint = tint)
}

@Composable
private fun ThemeCommunityPreview(item: CommunityItem, modifier: Modifier) {
    val context = LocalContext.current
    val palette by produceState<app.absentmotion.ui.theme.Palette?>(null, item.sha256) {
        value = withContext(Dispatchers.IO) { runCatching { CommunityClient(context.cacheDir).themePreview(item).paletteFor(app.absentmotion.ui.theme.Themes.device) }.getOrNull() }
    }
    val p = palette ?: return
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(p.PreviewBg)
        drawRect(p.TopBar, size = Size(w, h * .14f))
        drawCircle(p.Accent, h * .1f, Offset(w * .5f, h * .33f))
        drawRect(p.TimelineBg, Offset(0f, h * .52f), Size(w, h * .48f))
        listOf(p.LayerBar to .78f, p.TextBar to .6f, p.AudioBar to .7f).forEachIndexed { i, (colour, length) ->
            drawRoundRect(colour, Offset(w * .08f, h * (.59f + i * .12f)), Size(w * length, h * .08f), CornerRadius(h * .02f, h * .02f))
        }
        drawRect(p.Accent, Offset(w * .45f, h * .54f), Size(h * .012f, h * .44f))
    }
}

@Composable
internal fun CommunityItemSheet(
    item: CommunityItem,
    thumb: ImageBitmap?,
    client: CommunityClient,
    engine: (() -> EngineThread)?,
    count: Long?,
    onDismiss: () -> Unit,
    onImport: (File) -> Unit,
    onEffect: ((File) -> Unit)?,
    onPresetBundle: ((File) -> Unit)?,
    onTool: ((File) -> Unit)? = null,
    onTheme: ((File) -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val installed = engine?.let { e -> item.installedIn(e().effects.collectAsState().value) } == true
    val scope = rememberCoroutineScope()
    var activeDownload by remember(item) { mutableStateOf<ActiveDownload?>(null) }
    val downloading = activeDownload != null
    val addLabel = stringResource(
        if (item.kind == CommunityKind.Preset) R.string.community_add_preset
        else if (item.kind == CommunityKind.Theme) R.string.apply
        else R.string.community_add
    )

    fun stopDownload() {
        val active = activeDownload ?: return
        active.cancelled.set(true)
        active.http.abort()
        active.job.cancel()
        activeDownload = null
    }

    val closeSheet: () -> Unit = {
        stopDownload()
        onDismiss()
    }

    fun startDownload() {
        if (activeDownload != null || (item.kind == CommunityKind.Effect && onEffect == null) || (item.kind == CommunityKind.Theme && onTheme == null)) return
        val http = TrustedHttp(communityDownloadSource(item))
        val cancelled = AtomicBoolean(false)
        val job = scope.launch {
            val me = coroutineContext.job
            try {
                val file = withContext(Dispatchers.IO) {
                    val downloaded = runInterruptible { CommunityClient(context.cacheDir) { http }.download(item) }
                    if (item.kind == CommunityKind.Preset) {
                        if (downloaded.extension != "absproj") addCommunityPreset(downloaded, PresetStore(context), MediaAccess.forApp(context), runCatching { app.absentmotion.compat.EffectMigration.read(context) }.getOrNull())
                        else if (onPresetBundle == null) app.absentmotion.library.addPresetBundle(context, downloaded)
                    }
                    downloaded
                }
                if (cancelled.get()) return@launch
                if (activeDownload?.job === me) {
                    activeDownload = null
                }
                onDismiss()
                when (item.kind) {
                    CommunityKind.Bundle -> onImport(file)
                    CommunityKind.Effect -> onEffect?.invoke(file)
                    CommunityKind.Preset -> {
                        if (file.extension == "absproj" && onPresetBundle != null) onPresetBundle(file)
                        else Toast.makeText(context, context.getString(R.string.community_added_preset), Toast.LENGTH_SHORT).show()
                    }
                    CommunityKind.Brush -> {}
                    CommunityKind.Tool -> onTool?.invoke(file)
                    CommunityKind.Theme -> onTheme?.invoke(file)
                }
            } catch (e: CancellationException) {
                if (activeDownload?.job === me) {
                    activeDownload = null
                }
                throw e
            } catch (_: CommunityDamagedException) {
                if (activeDownload?.job === me) {
                    activeDownload = null
                }
                if (!cancelled.get()) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.community_download_damaged),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                if (activeDownload?.job === me) {
                    activeDownload = null
                }
                if (!cancelled.get()) {
                    val reason = when {
                        e is MobileDataRefused -> R.string.mobile_data_refused
                        e is CommunityItemUnavailable -> R.string.added_effect_community_unavailable
                        e is CommunityWriteException -> R.string.added_effect_save_failed
                        item.kind == CommunityKind.Effect -> R.string.added_effect_community_unreachable
                        else -> R.string.community_download_failed
                    }
                    Toast.makeText(
                        context,
                        context.getString(reason),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        if (!job.isCompleted) {
            activeDownload = ActiveDownload(http, job, cancelled)
        }
    }

    ThemeFade.Hold(downloading)
    DisposableEffect(downloading) {
        view.keepScreenOn = downloading
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(item) {
        onDispose { stopDownload() }
    }

    ToolSheet(
        title = item.title.ifEmpty { item.name },
        onBack = closeSheet,
        bottom = {
            Column(Modifier.fillMaxWidth().background(Am.Card).padding(16.dp)) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                    if (downloading) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.community_adding),
                                color = Am.Navy,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = Am.Accent,
                                trackColor = Am.Navy.copy(alpha = 0.12f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BigButton(
                        label = stringResource(R.string.cancel),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        primary = false
                    ) {
                        if (downloading) stopDownload() else closeSheet()
                    }
                    BigButton(
                        label = if (installed) stringResource(R.string.community_downloaded) else addLabel,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = if (installed) null else HomeIcons.Plus,
                        enabled = !installed && !downloading && (item.kind != CommunityKind.Effect || onEffect != null) && (item.kind != CommunityKind.Theme || onTheme != null)
                    ) {
                        startDownload()
                    }
                }
            }
        },
        side = { CommunityItemDetails(item, count, client, engine) }
    ) {
        Spacer(Modifier.height(16.dp))
        val hero by produceState<ImageBitmap?>(null, item) {
            val packLogo = bundledPackLogoBytes(context, item)
            if (packLogo != null) {
                value = withContext(Dispatchers.IO) { decodeCommunityThumb(packLogo) }
                return@produceState
            }
            val rel = item.coverContent()?.hero
            if (item.thumbnail == null && rel == null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    decodeCommunityThumb(if (item.thumbnail != null) client.thumbnail(item) else client.effectPicture(item, checkNotNull(rel), hero = true)?.readBytes(), 1600)
                }.getOrNull()
            }
        }
        val picture = hero ?: thumb
        val hasPackLogo = remember(item) { item.kind == CommunityKind.Effect && (item.name == "toji-motion" || item.name == "ultra-motion") }
        val thumbRatio = if (picture != null && picture.width > 0 && picture.height > 0) {
            (picture.width.toFloat() / picture.height.toFloat()).coerceIn(0.2f, 5f)
        } else {
            1.5f
        }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(thumbRatio.coerceAtLeast(1f))
                .clip(RoundedCornerShape(12.dp))
                .then(if (picture != null && item.kind != CommunityKind.Bundle && !hasPackLogo) Modifier.checkerboard(8.dp) else Modifier.background(if (hasPackLogo) Am.HomePanel else Am.Scrim)),
            Alignment.Center
        ) {
            if (item.kind == CommunityKind.Tool) {
                ToolCommunityLogo(item, Modifier.size(72.dp), Am.OnScrim)
            } else if (item.kind == CommunityKind.Theme) {
                ThemeCommunityPreview(item, Modifier.fillMaxSize())
            } else if (picture != null) {
                Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Icon(
                    HomeIcons.CommunityTab,
                    null,
                    Modifier.size(48.dp),
                    tint = Am.OnScrim.copy(alpha = 0.7f)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CommunityItemDetails(item: CommunityItem, count: Long?, client: CommunityClient, engine: (() -> EngineThread)?) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(16.dp))
        if (item.creator.isNotEmpty()) {
            Text(
                text = stringResource(R.string.community_by, item.creator),
                color = Am.Navy,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(
            text = formatBytes(item.bytes),
            color = Am.HomeDim,
            fontSize = 13.sp
        )
        if (item.description.isNotEmpty()) {
            var expanded by remember(item) { mutableStateOf(false) }
            var overflowed by remember(item) { mutableStateOf(false) }
            Spacer(Modifier.height(14.dp))
            Text(
                text = item.description,
                color = Am.Navy,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                onTextLayout = {
                    if (!expanded) {
                        overflowed = it.hasVisualOverflow
                    }
                }
            )
            if (overflowed || expanded) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        if (expanded) R.string.community_show_less else R.string.community_read_more
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .deskPress(6.dp)
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    color = Am.HomeAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (item.tags.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = item.tags.joinToString("  \u00B7  "),
                color = Am.HomeDim,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
        if (item.kind == CommunityKind.Effect && item.contents.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.community_effects_included), color = Am.Navy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            CommunityEffectTiles(item, client, engine)
        }
        count?.let {
            Text(communityDownloadLabel(it), Modifier.padding(top = 14.dp), color = Am.HomeMid, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CommunityEffectTiles(item: CommunityItem, client: CommunityClient, engine: (() -> EngineThread)?) {
    val context = LocalContext.current
    val rendered by produceState<Map<String, ImageBitmap?>?>(null, item) {
        if (item.contents.all { it.thumbnail != null }) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { engine?.let { client.renderedEffectPictures(item, it(), context).mapValues { (_, bytes) -> decodeCommunityThumb(bytes) } } }.getOrNull().orEmpty()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val columns = ((maxWidth + gap) / ((if (PlatformFeatures.desktop) 96.dp else 76.dp) + gap)).toInt().coerceAtLeast(3)
        val tile = with(LocalDensity.current) { ((constraints.maxWidth - gap.roundToPx() * (columns - 1)) / columns).toDp() }
        val shape = RoundedCornerShape(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (effect in item.contents) {
                val label = if (effect.version == 1L) effect.name else stringResource(R.string.community_effect_version, effect.name, effect.version)
                Column(Modifier.width(tile), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(tile).clip(shape).background(Am.HomePanel)) {
                        val still = rendered?.get(effect.id)
                        when {
                            effect.thumbnail != null -> CommunityEffectThumb(client, item, effect.thumbnail, shape)
                            still != null -> Image(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            rendered == null && engine != null -> Box(Modifier.fillMaxSize().shimmer(shape))
                        }
                    }
                    Text(label, Modifier.fillMaxWidth().padding(top = 4.dp), color = Am.Navy, fontSize = 12.sp, lineHeight = 15.sp,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun CommunityPackBundleSheet(
    name: String,
    title: String,
    packs: List<CommunityItem>,
    client: CommunityClient,
    engine: (() -> EngineThread)?,
    onDismiss: () -> Unit,
    onBundle: ((List<Pair<CommunityItem, File>>) -> Unit)?,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val catalog = engine?.let { it().effects.collectAsState().value }
    val missing = remember(packs, catalog) { if (catalog == null) packs else packs.filterNot { it.installedIn(catalog) } }
    val installed = catalog != null && missing.isEmpty()
    val scope = rememberCoroutineScope()
    var activeDownload by remember(name, packs) { mutableStateOf<ActiveDownload?>(null) }
    val activeHttp = remember(name, packs) { arrayOfNulls<TrustedHttp>(1) }
    val downloading = activeDownload != null
    val addLabel = stringResource(R.string.community_add)

    fun stopDownload() {
        val active = activeDownload ?: return
        active.cancelled.set(true)
        activeHttp[0]?.abort()
        active.http.abort()
        active.job.cancel()
        activeDownload = null
        activeHttp[0] = null
    }

    val closeSheet: () -> Unit = {
        stopDownload()
        onDismiss()
    }

    fun startDownload() {
        val targets = if (missing.isNotEmpty()) missing else packs
        if (activeDownload != null || onBundle == null || targets.isEmpty()) return
        val cancelled = AtomicBoolean(false)
        val initialHttp = TrustedHttp(communityDownloadSource(targets.first()))
        activeHttp[0] = initialHttp
        val job = scope.launch {
            val me = coroutineContext.job
            try {
                val files = withContext(Dispatchers.IO) {
                    targets.mapIndexed { idx, item ->
                        val http = if (idx == 0) initialHttp else TrustedHttp(communityDownloadSource(item)).also { activeHttp[0] = it }
                        if (cancelled.get()) throw CancellationException()
                        val downloaded = runInterruptible { CommunityClient(context.cacheDir) { http }.download(item) }
                        item to downloaded
                    }
                }
                if (cancelled.get()) return@launch
                if (activeDownload?.job === me) activeDownload = null
                onDismiss()
                onBundle(files)
            } catch (e: CancellationException) {
                if (activeDownload?.job === me) activeDownload = null
                throw e
            } catch (_: CommunityDamagedException) {
                if (activeDownload?.job === me) activeDownload = null
                if (!cancelled.get()) {
                    Toast.makeText(context, context.getString(R.string.community_download_damaged), Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                if (activeDownload?.job === me) activeDownload = null
                if (!cancelled.get()) {
                    val reason = when (e) {
                        is MobileDataRefused -> R.string.mobile_data_refused
                        is CommunityItemUnavailable -> R.string.added_effect_community_unavailable
                        is CommunityWriteException -> R.string.added_effect_save_failed
                        else -> R.string.added_effect_community_unreachable
                    }
                    Toast.makeText(context, context.getString(reason), Toast.LENGTH_LONG).show()
                }
            }
        }
        if (!job.isCompleted) {
            activeDownload = ActiveDownload(initialHttp, job, cancelled)
        }
    }

    ThemeFade.Hold(downloading)
    DisposableEffect(downloading) {
        view.keepScreenOn = downloading
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(name, packs) {
        onDispose { stopDownload() }
    }

    val totalBytes = remember(packs) { packs.sumOf { it.bytes } }
    val allTags = remember(packs) { packs.flatMap { it.tags }.distinct() }
    val allEffects = remember(packs) { packs.flatMap { pack -> pack.contents.map { pack to it } } }
    val total = remember(packs) { packs.sumOf { it.contents.size } }
    val parts = remember(packs) { packs.joinToString(", ") { "${it.title.ifEmpty { it.name }} (${it.contents.size})" } }
    val summary = pluralStringResource(R.plurals.effects_count, total, total) + ": " + parts

    ToolSheet(
        title = title,
        onBack = closeSheet,
        bottom = {
            Column(Modifier.fillMaxWidth().background(Am.Card).padding(16.dp)) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                    if (downloading) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.community_adding),
                                color = Am.Navy,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = Am.Accent,
                                trackColor = Am.Navy.copy(alpha = 0.12f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BigButton(
                        label = stringResource(R.string.cancel),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        primary = false
                    ) {
                        if (downloading) stopDownload() else closeSheet()
                    }
                    BigButton(
                        label = if (installed) stringResource(R.string.community_downloaded) else addLabel,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        icon = if (installed) null else HomeIcons.Plus,
                        enabled = !installed && !downloading && onBundle != null
                    ) {
                        startDownload()
                    }
                }
            }
        },
        side = {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = formatBytes(totalBytes),
                    color = Am.HomeDim,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = summary,
                    color = Am.Navy,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
                if (allTags.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = allTags.joinToString("  \u00B7  "),
                        color = Am.HomeDim,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                if (allEffects.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.community_effects_included), color = Am.Navy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    CommunityBundleEffectTiles(allEffects, client)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    ) {
        Spacer(Modifier.height(16.dp))
        val hero by produceState<ImageBitmap?>(null, name) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.assets.open("effect-packs/$name.png").use { it.readBytes() } }.getOrNull()
                    ?.let { decodeCommunityThumb(it) }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Am.HomePanel),
            Alignment.Center
        ) {
            if (hero != null) {
                Image(hero!!, title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Icon(HomeIcons.CommunityTab, null, Modifier.size(48.dp), tint = Am.OnScrim.copy(alpha = 0.7f))
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CommunityBundleEffectTiles(effects: List<Pair<CommunityItem, app.absentmotion.library.CommunityEffectContent>>, client: CommunityClient) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val columns = ((maxWidth + gap) / ((if (PlatformFeatures.desktop) 96.dp else 76.dp) + gap)).toInt().coerceAtLeast(3)
        val tile = with(LocalDensity.current) { ((constraints.maxWidth - gap.roundToPx() * (columns - 1)) / columns).toDp() }
        val shape = RoundedCornerShape(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((pack, effect) in effects) {
                val label = if (effect.version == 1L) effect.name else stringResource(R.string.community_effect_version, effect.name, effect.version)
                Column(Modifier.width(tile), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(tile).clip(shape).background(Am.HomePanel)) {
                        if (effect.thumbnail != null) {
                            CommunityEffectThumb(client, pack, effect.thumbnail, shape)
                        }
                    }
                    Text(label, Modifier.fillMaxWidth().padding(top = 4.dp), color = Am.Navy, fontSize = 12.sp, lineHeight = 15.sp,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CommunityEffectThumb(client: CommunityClient, item: CommunityItem, rel: String, shape: RoundedCornerShape) {
    val file by produceState<Result<String>?>(null, item.sha256, rel) {
        value = withContext(Dispatchers.IO) { runCatching { requireNotNull(client.effectPicture(item, rel, hero = false)).path } }
    }
    var onScreen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { onScreen = !it.boundsInWindow().isEmpty }) {
        when (val shown = file) {
            null -> Box(Modifier.fillMaxSize().shimmer(shape))
            else -> if (onScreen) shown.getOrNull()?.let { EffectPicture(communityFiles, it, ContentScale.Crop) }
        }
    }
}

@Composable
private fun communityDownloadLabel(count: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(count, locale) { NumberFormat.getIntegerInstance(locale).format(count) }
    return pluralStringResource(R.plurals.community_download_count, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), number)
}

@Composable
private fun CommunityDownloadBadge(count: Long, modifier: Modifier) {
    val label = communityDownloadLabel(count)
    val style = TextStyle(fontSize = 10.sp)
    val measure = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val available = with(LocalDensity.current) { (maxWidth - 12.dp).toPx() }
        if (measure.measure(label, style, maxLines = 1).size.width <= available) {
            Text(
                label, Modifier.background(Am.Card, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Am.HomeMid, style = style, maxLines = 1,
            )
        }
    }
}

private val CommunityItem.thumbKey: String get() = "${kind.id}/$name/$sha256"

internal class ThumbKeeper(private val thumbs: MutableMap<String, ImageBitmap?>, private val files: MutableMap<String, String>, private val keep: Int = 60) {
    private val live = HashMap<String, Int>()
    private val idle = LinkedHashSet<String>()

    fun shown(key: String) {
        live[key] = (live[key] ?: 0) + 1
        idle -= key
    }

    fun hidden(key: String) {
        val left = (live[key] ?: 1) - 1
        if (left > 0) { live[key] = left; return }
        live -= key
        idle += key
        while (idle.size > keep) idle.first().let { idle -= it; thumbs -= it; files -= it }
    }
}

internal suspend fun <T> withRetries(tries: Int, pause: Long, load: suspend () -> Result<T>): Result<T> {
    var result = load()
    for (n in 1 until tries) {
        if (result.isSuccess) break
        delay(pause * n)
        result = load()
    }
    return result
}

internal fun decodeCommunityThumb(bytes: ByteArray?, limit: Int = 512): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampled = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = pictureSample(maxOf(bounds.outWidth, bounds.outHeight), limit)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sampled)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}


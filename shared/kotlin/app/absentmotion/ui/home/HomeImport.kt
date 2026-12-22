package app.absentmotion.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.i18n.UiText
import app.absentmotion.i18n.text
import app.absentmotion.platform.Uri
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val HomeProjectFileTypes = arrayOf("text/xml", "application/xml", "application/zip", "application/octet-stream")

class NativeMenuItem(val title: String, val symbol: String, val pick: () -> Unit, val children: List<NativeMenuItem> = emptyList())

object NativeMenu {
    var overlay: (@Composable (Modifier, String, List<NativeMenuItem>) -> Unit)? = null
}

internal object ProjectLinkStart {
    var pictures: List<Uri> = emptyList()
    var text: String? = null

    fun takePictures(): List<Uri> = pictures.also { pictures = emptyList() }
    fun takeText(): String? = text.also { text = null }
}


@Composable
internal fun homeFileDropArea(enabled: Boolean, onFiles: suspend (List<Uri>) -> Unit): Modifier {
    var hovering by remember { mutableStateOf(false) }
    val target = homeFileDropTarget(enabled, { hovering = it }, onFiles)
    val accent = Am.HomeAccent
    return target.drawWithContent {
        drawContent()
        if (enabled && hovering) {
            val inset = 3.dp.toPx()
            val bounds = Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f))
            val corner = CornerRadius(12.dp.toPx())
            val start = Offset(inset, inset)
            drawRoundRect(accent.copy(alpha = 0.10f), start, bounds, corner)
            drawRoundRect(accent, start, bounds, corner, style = Stroke(2.dp.toPx()))
        }
    }
}

internal class HomeImportPill(val message: UiText)

internal class HomeImportPills {
    private val lock = Mutex()
    private val waiting = ArrayDeque<HomeImportPill>()
    var visible by mutableStateOf<List<HomeImportPill>>(emptyList())
        private set

    suspend fun receive(uris: List<Uri>, assets: Boolean, importFiles: suspend (List<Uri>, Boolean) -> List<UiText>) {
        lock.withLock {
            val messages = importFiles(uris, assets).map(::HomeImportPill)
            visible = (visible + messages.take(Limit)).takeLast(Limit)
            waiting.addAll(messages.drop(Limit))
        }
    }

    fun dismiss(pill: HomeImportPill) {
        if (pill in visible) visible = visible - pill + listOfNotNull(waiting.removeFirstOrNull())
    }

    private companion object {
        const val Limit = 3
    }
}

@Composable
internal fun HomeImportPillHost(pills: HomeImportPills, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (pill in pills.visible) key(pill) {
            LaunchedEffect(pill) {
                delay(4000)
                pills.dismiss(pill)
            }
            ToastPill(pill.message.text(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 2)
        }
    }
}

@Composable
internal fun ToastPill(text: String, modifier: Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text, modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(20.dp)).background(Am.Field)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        color = Am.OnDark, fontSize = 14.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

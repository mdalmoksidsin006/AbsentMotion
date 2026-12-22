package app.absentmotion.ui.home

import app.absentmotion.platform.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import app.absentmotion.platform.asImageBitmap
import app.absentmotion.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.SavedPreset
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.animatedColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val Grey get() = Am.HomeDim

@Composable
internal fun Chip(text: String, selected: Boolean, crisp: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (crisp) 8.dp else 14.dp)
    Box(
        Modifier.height(if (crisp) 36.dp else 40.dp).then(if (crisp) Modifier.border(1.dp, Am.NavyLine, shape) else Modifier.shadow(3.dp, shape)).clip(shape)
            .background(animatedColor(if (selected) Am.Navy else Am.Card)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = animatedColor(if (selected) Am.OnNavy else Grey), fontWeight = FontWeight.Medium, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(11.sp, if (crisp) 15.sp else 18.sp, 0.5.sp)) }
}

@Composable
internal fun rememberPresetPicture(preset: SavedPreset, engine: (() -> app.absentmotion.engine.EngineThread)?, on: app.absentmotion.model.MediaDeclaration? = null): ImageBitmap? {
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, preset, engine != null, on) {
        value = engine?.let { make ->
            try {
                withContext(Dispatchers.IO) { decodeCommunityThumb(app.absentmotion.library.presetCardPicture(context, preset, make(), on)) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        }
    }
    return picture
}

@Composable
internal fun rememberFileBitmap(file: File?, key: Any?): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, file, key) {
        value = file?.let { withContext(Dispatchers.IO) { decodeThumbnail(it) } }
    }
    return bitmap
}

internal fun decodeThumbnail(file: File, limit: Int = 512): ImageBitmap? = try {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
    else BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = app.absentmotion.media.pictureSample(maxOf(bounds.outWidth, bounds.outHeight), limit) })?.asImageBitmap()
} catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

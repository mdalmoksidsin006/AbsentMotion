package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.editor.KeypadField
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.ui.editor.panels.ThinSlider
import app.absentmotion.ui.editor.panels.TypedValue
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.animatedColor
import kotlin.math.roundToInt

// Shared sheet building blocks. These used to live at the bottom of
// CaptionsSheet.kt; when the captions feature was removed the helpers went
// with it, breaking every other sheet that used them. Restored verbatim.

internal val SheetShape get() = if (deskLayout) RoundedCornerShape(12.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val ChoiceShape = RoundedCornerShape(6.dp)
internal val Warning get() = Am.Warning

@Composable
internal fun Line(label: String, modifier: Modifier = Modifier, control: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Am.OnDark, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        control()
    }
}

@Composable
internal fun Choices(options: List<String>, chosen: Int, onChoose: (Int) -> Unit) {
    Row(Modifier.height(32.dp).background(Am.PanelInset, ChoiceShape).padding(2.dp)) {
        options.forEachIndexed { i, label ->
            val bg = animatedColor(if (i == chosen) Am.Accent else Color.Transparent)
            val fg = animatedColor(if (i == chosen) Am.OnAccent else Am.OnDark)
            Box(
                Modifier.fillMaxHeight().clip(ChoiceShape).background(bg)
                    .clickable { onChoose(i) }.padding(horizontal = 10.dp),
                Alignment.Center,
            ) {
                Text(label, color = fg, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun Steps(value: Int, range: IntRange, step: Int, text: String, unit: String = "", onChange: (Int) -> Unit) {
    ThinSlider(
        value.toFloat(), { onChange((it / step).roundToInt() * step) }, Modifier.width(180.dp),
        valueRange = range.first.toFloat()..range.last.toFloat(), inactive = Am.Field,
    )
    TypedValue(KeypadField("", value.toFloat(), unit, range.first.toFloat(), range.last.toFloat()), Modifier.width(44.dp), onDone = { onChange(it.roundToInt().coerceIn(range)) }) {
        Text(text, Modifier.fillMaxWidth(), color = Am.OnDark, fontSize = 14.sp, maxLines = 1, textAlign = TextAlign.End)
    }
}

@Composable
internal fun Action(label: String, modifier: Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 40.dp).alpha(if (enabled) 1f else 0.4f).clip(ChoiceShape).background(if (primary) Am.Accent else Am.Button).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp), Alignment.Center) {
        Text(label, color = if (primary) Am.OnAccent else Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

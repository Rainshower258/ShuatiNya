package com.example.english.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.english.data.preferences.Appearance
import kotlin.math.roundToInt

@Composable
fun ColorPicker(currentColor: Color, onColorSelected: (Color) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.2f
    val presets = if (dark) listOf(Appearance.NIGHT, 0xFF202126, 0xFF15282A, 0xFF272137, 0xFF30232A, 0xFF2C241F)
                  else listOf(Appearance.DAY, 0xFFD5D6D8, 0xFFCADDD8, 0xFFDAD4E5, 0xFFE5D2D6, 0xFFE3D9CA)
    var hsv by remember(currentColor, dark) {
        mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(currentColor.toArgb(), it) })
    }
    val preview = Color(android.graphics.Color.HSVToColor(hsv))
    val ranges = listOf(0f..360f, 0f..(if (dark) .55f else .16f), if (dark) .08f.. .30f else .78f.. .94f)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(preview, CircleShape).border(1.dp, colors.outline, CircleShape))
            Spacer(Modifier.width(12.dp))
            Text(if (dark) "深色背景" else "浅色背景", modifier = Modifier.weight(1f))
            TextButton(onClick = { onColorSelected(Color(presets.first())) }) { Text("恢复默认") }
        }
        listOf("色相", "饱和度", "亮度").forEachIndexed { i, label ->
            val display = if (i == 0) "${hsv[i].roundToInt()}°" else "${(hsv[i]*100).roundToInt()}%"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 54.dp))
                Slider(
                    value = hsv[i], valueRange = ranges[i],
                    onValueChange = { value -> hsv = hsv.copyOf().also { it[i] = value } },
                    onValueChangeFinished = { onColorSelected(Color(android.graphics.Color.HSVToColor(hsv))) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = label }
                )
                Text(display, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets) { argb ->
                val color = Color(argb)
                val selected = color.toArgb() == currentColor.toArgb()
                Box(Modifier.size(48.dp).clip(CircleShape).background(color)
                    .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outline, CircleShape)
                    .semantics { contentDescription = "背景色 " + listOf("蓝灰", "中性灰", "松绿", "紫灰", "豆沙", "棕灰")[presets.indexOf(argb)] }
                    .clickable { onColorSelected(color) })
            }
        }
    }
}

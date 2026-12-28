package com.example.english.ui.screens.question_practice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.english.ui.components.CustomScrollbar

internal val tileShape = RoundedCornerShape(16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeLayout(
    title: String,
    onBack: () -> Unit,
    scrollKey: Any,
    counter: String = "",
    buttons: @Composable RowScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                title = { Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                actions = {
                    if (counter.isNotEmpty()) Text(counter, Modifier.padding(end = 20.dp),
                        color = colors.primary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            )
        },
        bottomBar = {
            Surface(color = colors.surface) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically, content = buttons)
                }
            }
        }
    ) { insets ->
        key(scrollKey) {
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(scroll)
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp), content = body)
                CustomScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@Composable
internal fun RowScope.PracticeAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = tileShape,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = Modifier.weight(1.5f).heightIn(min = 54.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** A small cat reading a book, drawn at the current density and theme colors. */
@Composable
internal fun ReadingCat(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val paper = MaterialTheme.colorScheme.primaryContainer
    val cover = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(84.dp)) {
        scale(size.width / 96f, pivot = Offset.Zero) {
            val line = Stroke(3f, cap = StrokeCap.Round)
            val face = Path().apply {
                moveTo(16f, 38f)
                lineTo(18f, 12f)
                quadraticTo(18f, 8f, 22f, 11f)
                lineTo(36f, 22f)
                quadraticTo(48f, 19f, 60f, 22f)
                lineTo(74f, 11f)
                quadraticTo(78f, 8f, 78f, 12f)
                lineTo(80f, 38f)
                cubicTo(89f, 69f, 7f, 69f, 16f, 38f)
                close()
            }
            drawPath(face, paper)
            drawPath(face, ink, style = line)
            for (x in listOf(33f, 63f)) drawLine(ink, Offset(x, 35f), Offset(x, 39f), 4f, StrokeCap.Round)
            for (x in listOf(41f, 48f)) drawArc(ink, 0f, 180f, false, Offset(x, 38f), Size(7f, 7f), style = line)
            val book = Path().apply {
                moveTo(10f, 49f)
                quadraticTo(31f, 48f, 48f, 57f)
                quadraticTo(65f, 48f, 86f, 49f)
                lineTo(84f, 78f)
                quadraticTo(64f, 77f, 48f, 85f)
                quadraticTo(32f, 77f, 12f, 78f)
                close()
            }
            drawPath(book, cover)
            drawLine(paper, Offset(48f, 57f), Offset(48f, 85f), 2.5f)
            for (x in listOf(12f, 84f)) {
                drawCircle(paper, 7f, Offset(x, 64f))
                drawCircle(ink, 7f, Offset(x, 64f), style = line)
            }
        }
    }
}

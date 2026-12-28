package com.example.english.ui.screens.question_practice

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.english.data.model.QuestionStudyState
import kotlin.math.roundToInt

@Composable
internal fun CompletionScreen(questions: List<QuestionStudyState>, back: () -> Unit, home: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val right = questions.count { it.isCorrect == true }
    val fraction = right.toFloat() / questions.size
    val misses = questions.size - right
    var mistakesOnly by rememberSaveable { mutableStateOf(misses > 0) }
    var expanded by rememberSaveable { mutableIntStateOf(-1) }
    PracticeLayout("练习完成", back, "summary", buttons = {
        OutlinedButton(onClick = home, modifier = Modifier.weight(1f).heightIn(min = 54.dp),
            contentPadding = PaddingValues(horizontal = 6.dp), shape = tileShape) {
            Text("返回首页", style = MaterialTheme.typography.titleMedium)
        }
        PracticeAction("再练一组", onClick = back)
    }) {
        Surface(color = colors.surface, shape = tileShape) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(148.dp),
                        color = colors.tertiary, trackColor = colors.outlineVariant, strokeWidth = 10.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${(fraction * 100).roundToInt()}%", style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold)
                        Text("正确率", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("总题数" to questions.size, "答对" to right, "答错" to misses).forEachIndexed { i, (label, value) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                                color = when(i) { 1 -> colors.tertiary; 2 -> if (misses > 0) colors.error else colors.onSurface; else -> colors.onSurface })
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (mistakesOnly) "错题回顾" else "答题回顾",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (misses in 1 until questions.size) {
                TextButton(onClick = { mistakesOnly = !mistakesOnly; expanded = -1 }) {
                    Text(if (mistakesOnly) "查看全部" else "只看错题")
                }
            }
        }
        questions.forEachIndexed { i, state ->
            if (!mistakesOnly || state.isCorrect == false) {
                val open = expanded == i
                val q = state.question
                val correct = state.isCorrect == true
                Surface(onClick = { expanded = if (open) -1 else i }, shape = tileShape,
                    color = colors.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (correct) Icons.Default.Check else Icons.Default.Close,
                                if (correct) "答对" else "答错", tint = if (correct) colors.tertiary else colors.error)
                            Text("${i+1}. ${q.questionText}", Modifier.weight(1f), maxLines = if (open) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis)
                            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                if (open) "收起" else "展开", tint = colors.onSurfaceVariant)
                        }
                        if (open) {
                            HorizontalDivider()
                            q.options().forEach { (id, text) ->
                                if (id.length == 1) Text("$id.  $text", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (!correct) Text("你的答案  ${state.userAnswer.orEmpty().displayAnswer()}", color = colors.error)
                        if (!correct || open) Text("正确答案  ${q.correctAnswer.displayAnswer()}", color = colors.tertiary)
                    }
                }
            }
        }
    }
}

package com.example.english.ui.screens.question_practice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.english.EnglishApp
import com.example.english.data.model.Question
import com.example.english.data.model.QuestionType
import com.example.english.data.service.QuestionPracticeService

@Composable
fun QuestionPracticeScreen(navController: NavController, deckId: Long, plannedCount: Int, mistakesOnly: Boolean = false, importedIds: List<Long>? = null) {
    val app = LocalContext.current.applicationContext as EnglishApp
    val vm: QuestionPracticeViewModel = viewModel(factory = remember {
        QuestionPracticeViewModelFactory(app.services.practice())
    })
    val questions by vm.questions.collectAsState()
    val index by vm.currentIndex.collectAsState()
    val completed by vm.isCompleted.collectAsState()
    val loading by vm.isLoading.collectAsState()
    val saving by vm.saving.collectAsState()
    val error by vm.error.collectAsState()
    val back: () -> Unit = { navController.navigateUp() }
    LaunchedEffect(deckId, plannedCount) { vm.startPractice(deckId, plannedCount, mistakesOnly, importedIds) }
    val item = questions.getOrNull(index)
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        completed -> CompletionScreen(questions, back) { navController.popBackStack("deck_list", false) }
        item == null -> PracticeLayout("刷题", back, "empty", buttons = {
            PracticeAction("返回", onClick = back)
        }) { Text(error.ifEmpty { "暂无可练习的题目" }) }
        else -> {
            val q = item.question
            val multiple = q.questionType == QuestionType.MULTIPLE_CHOICE
            val submitted = item.isCompleted
            var draft by rememberSaveable(q.id) { mutableStateOf("") }
            val answer = item.userAnswer ?: draft
            val colors = MaterialTheme.colorScheme
            PracticeLayout(if (mistakesOnly) "错题重练" else "刷题", back, q.id, "${index+1} / ${questions.size}", buttons = {
                if (index > 0) {
                    OutlinedButton(onClick = vm::moveToPrevious, enabled = !saving,
                        modifier = Modifier.weight(1f).heightIn(min = 54.dp), shape = tileShape,
                        contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("上一题", style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (submitted) {
                    PracticeAction(if (index == questions.lastIndex) "查看结果" else "下一题", onClick = vm::moveToNext)
                } else {
                    PracticeAction(if (saving) "保存中…" else "提交答案", !saving && answer.isNotEmpty()) {
                        vm.submitAnswer(q.id, answer)
                    }
                }
            }) {
                LinearProgressIndicator(progress = { (index + 1f) / questions.size },
                    modifier = Modifier.fillMaxWidth().height(5.dp), trackColor = colors.outlineVariant)
                Surface(shape = tileShape, color = colors.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(when(q.questionType) {
                            QuestionType.MULTIPLE_CHOICE -> "多选题 · 可选择多项"
                            QuestionType.SINGLE_CHOICE -> "单选题"
                            QuestionType.TRUE_FALSE -> "判断题"
                        }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        Text(q.questionText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    q.options().forEach { (id, text) ->
                        val selected = if (multiple) id in answer else id == answer
                        val correct = if (multiple) id in q.correctAnswer else id == q.correctAnswer
                        AnswerOption(id, text, multiple, selected, !saving && !submitted,
                            submitted && correct, submitted && selected && !correct) {
                            draft = when {
                                !multiple -> id
                                selected -> draft.replace(id, "")
                                else -> (draft + id).toList().sorted().joinToString("")
                            }
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = colors.error)
                if (submitted) {
                    val right = item.isCorrect == true
                    if (q.explanation.isNotBlank()) Text("解析  " + q.explanation)
                    val quote = runCatching { org.json.JSONArray(q.sourceJson).optJSONObject(0)?.optString("quote") }.getOrNull()
                    if (!quote.isNullOrBlank()) Text("原文  $quote", color = colors.onSurfaceVariant)
                    Text(if (right) "回答正确" else "答错了，正确答案是「${q.correctAnswer.displayAnswer()}」",
                        color = if (right) colors.tertiary else colors.error,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

internal fun Question.options() =
    if (questionType == QuestionType.TRUE_FALSE) listOf("true" to "正确", "false" to "错误")
    else listOfNotNull(optionA?.let { "A" to it }, optionB?.let { "B" to it },
        optionC?.let { "C" to it }, optionD?.let { "D" to it })

internal fun String.displayAnswer() = when (this) {
    "true" -> "正确"
    "false" -> "错误"
    else -> this
}

@Composable
private fun AnswerOption(
    id: String, text: String, multiple: Boolean, selected: Boolean, enabled: Boolean,
    correct: Boolean, wrong: Boolean, onChoose: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    val fill = when {
        correct -> c.tertiaryContainer
        wrong -> c.errorContainer
        selected -> c.primaryContainer
        else -> c.surface
    }
    val accent = when {
        correct -> c.tertiary
        wrong -> c.error
        selected -> c.primary
        else -> c.outlineVariant
    }
    val action = if (multiple) Modifier.toggleable(selected, enabled, Role.Checkbox) { onChoose() }
        else Modifier.selectable(selected, enabled, Role.RadioButton, onChoose)
    Surface(color = fill, shape = tileShape,
        border = BorderStroke(if (correct || wrong || selected) 2.dp else 1.dp, accent)) {
        Row(Modifier.fillMaxWidth().then(action).heightIn(min = 66.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val badgeColor = when {
                correct -> c.onTertiary
                wrong -> c.onError
                selected -> c.onPrimary
                else -> c.onSurfaceVariant
            }
            Box(Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp)
                .background(if (selected || correct) accent else c.surfaceVariant,
                    if (multiple) RoundedCornerShape(9.dp) else CircleShape),
                contentAlignment = Alignment.Center) {
                if (id.length == 1) Text(id, color = badgeColor, fontWeight = FontWeight.Bold)
                else Icon(if (id == "true") Icons.Default.Check else Icons.Default.Close, null, tint = badgeColor)
            }
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            when {
                wrong -> Icon(Icons.Default.Close, "选错", tint = accent)
                correct && !selected && multiple -> Text("漏选", color = accent, style = MaterialTheme.typography.labelLarge)
                correct -> Icon(Icons.Default.Check, "正确答案", tint = accent)
                selected -> Icon(Icons.Default.Check, "已选", tint = accent)
            }
        }
    }
}

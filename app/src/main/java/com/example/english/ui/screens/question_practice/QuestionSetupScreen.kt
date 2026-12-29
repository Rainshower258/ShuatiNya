package com.example.english.ui.screens.question_practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.english.EnglishApp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionSetupScreen(
    navController: NavController,
    deckId: Long
) {
    val application = LocalContext.current.applicationContext as EnglishApp

    // 使用 remember 缓存 Repository，避免重组时重复创建
    val deckRepository = application.services.decks
    val questionRepository = application.services.questions

    val viewModel: QuestionSetupViewModel = viewModel(
        factory = remember { QuestionSetupViewModelFactory(deckRepository, questionRepository) }
    )

    val missed by remember(deckId) { application.services.questions.latestMistakes(deckId) }.collectAsState(initial=emptyList())
    val deck by viewModel.deck.collectAsState()
    val questionCount by viewModel.questionCount.collectAsState()
    LaunchedEffect(deckId) { viewModel.loadDeck(deckId) }
    DeckSessionSetup(navController, deckId, deck, questionCount, missed = missed.size)
}

@Composable
internal fun DeckSessionSetup(
    navController: NavController,
    deckId: Long,
    deck: com.example.english.data.model.Deck?,
    questionCount: Int,
    missed: Int = 0,
    words: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var choice by rememberSaveable(deckId) { mutableIntStateOf(10) }
    var custom by rememberSaveable(deckId) { mutableStateOf("") }
    val takingAll = choice == 0 || choice >= questionCount
    val count = practiceCount(choice, custom, questionCount)
    val valid = count > 0
    val label = if (words) "开始学习" else "开始刷题"
    val unit = if (words) "个词" else "题"
    val route = if (words) "study" else "question_practice"

    PracticeLayout(label, { navController.navigateUp() }, deckId, buttons = {
        PracticeAction(if (questionCount == 0) "暂无内容" else if (valid) "$label  ·  $count $unit" else label, valid) {
            focus.clearFocus()
            navController.navigate("$route/$deckId/$count") { launchSingleTop = true }
        }
    }) {
        Surface(color = colors.primaryContainer, shape = tileShape) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(deck?.name ?: "正在读取题库…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("共 $questionCount $unit", style = MaterialTheme.typography.bodyLarge)
                }
                ReadingCat()
            }
        }
        deck?.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.onSurfaceVariant) }
        if (questionCount == 0) {
            Text(if(words) "请先导入单词。" else "请先在题库中导入题目。")
        } else {
            if (missed > 0) {
                OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={ navController.navigate("retry/$deckId") }) {
                    Text("错题重练 · $missed 题")
                }
            }
            Text(if(words) "今日学习数量" else "今日刷题数量", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val choices = listOf(5, 10, 15, 20, 25, 30).filter { it < questionCount } + 0
                for (row in choices.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (n in row) {
                            val active = if (takingAll) n == 0 else n == choice
                            Surface(
                                modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                                shape = tileShape,
                                color = if (active) colors.primary else colors.surface,
                                border = if (active) null else BorderStroke(1.dp, colors.outlineVariant)
                            ) {
                                Box(Modifier.selectable(active, role = Role.RadioButton, onClick = {
                                    focus.clearFocus()
                                    custom = ""
                                    choice = n
                                }).padding(10.dp), contentAlignment = Alignment.Center) {
                                    Text(if (n == 0) "全部" else "$n $unit", textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = custom,
                    onValueChange = { value ->
                        if (value.length <= 9 && value.all { it in '0'..'9' }) {
                            custom = value
                            choice = -1
                        }
                    },
                    label = { Text("自定义") }, placeholder = { Text("1 至 $questionCount") },
                    suffix = { Text(unit) }, singleLine = true,
                    isError = choice == -1 && custom.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) choice = -1 },
                    shape = tileShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
                )
                if (choice == -1 && !valid) Text("请输入 1 至 $questionCount 的整数", color = colors.error)
            }
            Text(if(words) "先复习到期词，再学新词。不足时补充已学词，已掌握的词排在最后。" else "优先练习到期的复习题，其余随机抽取。提交后自动记录答题结果。",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// 0 means the entire deck, -1 selects the numeric input.
internal fun practiceCount(choice: Int, custom: String, available: Int): Int {
    val requested = when (choice) {
        -1 -> custom.toIntOrNull() ?: return 0
        0 -> available
        else -> minOf(choice, available)
    }
    return if (requested in 1..available) requested else 0
}

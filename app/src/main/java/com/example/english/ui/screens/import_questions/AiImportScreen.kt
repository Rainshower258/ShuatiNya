package com.example.english.ui.screens.import_questions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.english.EnglishApp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiImportScreen(navController:NavController,deckId:Long) {
    val app=LocalContext.current.applicationContext as EnglishApp
    val vm:AiImportViewModel=viewModel(key="ai_$deckId",factory=remember(deckId) { AiImportFactory(app,deckId) })
    val state by vm.state.collectAsState()
    Scaffold(topBar={TopAppBar(title={Text("资料转题库")},navigationIcon={TextButton(onClick={navController.navigateUp()}) { Text("返回") }})}) { padding ->
        LazyColumn(modifier=Modifier.fillMaxSize().padding(padding).testTag("ai_list"),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            item {
                Text("把课程资料变成练习",style=MaterialTheme.typography.titleMedium)
                Text("仅通过 USB 调用本机模型。先核对原文，再提交。拔线后仍可离线刷题。",style=MaterialTheme.typography.bodyMedium)

                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected=state.mode=="generate",onClick={vm.input(mode="generate")},label={Text("根据资料出新题")},enabled=!state.busy)
                    FilterChip(selected=state.mode=="extract",onClick={vm.input(mode="extract")},label={Text("提取已有试题")},enabled=!state.busy)
                }
                com.example.english.ui.components.SourcePicker(ai=true,enabled=!state.busy,onDocument=vm::setDocument) { vm.input(text=it) }
                if (state.document == null) {
                    OutlinedTextField(
                        value = state.text, onValueChange = { vm.input(text = it) },
                        label = { Text("粘贴课程资料") }, minLines = 4, maxLines = 8,
                        enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("source_text")
                    )
                } else {
                    TextButton(onClick = { vm.input(text = "") }, enabled = !state.busy) { Text("移除文件，改为粘贴") }
                }
            }
            val document = state.document
            if (document != null) {
                itemsIndexed(document.blocks, key = { _, block -> "page-${block.sourceId}-${block.blockId}" }) { _, block ->
                    val edited = state.pageEdits[block.blockId] ?: block.text
                    Text("第 ${block.page} 页 / 图 · " + when {
                        block.blockId in state.pageEdits -> "修改待确认"
                        !block.clean -> "请对照原件核对"
                        block.revisedFrom != null -> "已人工核对"
                        else -> "已读取"
                    })
                    OutlinedTextField(edited, { vm.editPage(block.blockId, it) }, maxLines = 6, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
                    if (!block.clean || edited != block.text) {
                        Button(onClick = { vm.confirmPage(block.blockId) },
                            enabled = !state.busy && edited.isNotBlank()) { Text("确认此页文字") }
                    }
                }
            }
            item {
                OutlinedTextField(value=state.count,onValueChange={vm.input(count=it)},label={Text("题数（1—30）")},singleLine=true,
                    enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("question_count"))
                if (state.unconfirmed) Text("请先确认各页文字，再提交给本地模型。", color = MaterialTheme.colorScheme.error)
                Button(onClick={vm.generate()},enabled=!state.busy && !state.unconfirmed,modifier=Modifier.fillMaxWidth().testTag("generate")) {Text(if(state.mode=="extract") "提取原题" else "生成候选题")}
                if(state.jobId.isNotBlank()) Row {
                    TextButton(onClick={vm.resume()},enabled=!state.busy,modifier=Modifier.testTag("resume")) {Text("恢复查询")}
                    TextButton(onClick={vm.resume(true)},enabled=!state.busy) {Text("重试原任务")}
                }
                if(state.busy) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                Text(state.message,modifier=Modifier.testTag("ai_message"))
            }
            itemsIndexed(state.candidates,key={_,q->q.id}) { index,candidate ->
                Card(modifier = Modifier.fillMaxWidth().testTag("candidate_$index")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("第${index+1}题 · ${candidate.typeLabel}", style = MaterialTheme.typography.titleMedium)
                        Text(candidate.review, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(candidate.stem, { vm.edit(candidate.id,"stem",it) }, label = { Text("题干") },
                            enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("stem_$index"))
                        candidate.options.forEachIndexed { i, option ->
                            OutlinedTextField(option.text, { vm.edit(candidate.id, "option:$i", it) },
                                label = { Text("选项 ${option.id}") }, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(candidate.answerText(), { vm.edit(candidate.id, "answer", it) },
                            label = { Text("答案：字母组合或 true / false") }, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().testTag("answer_$index"))
                        OutlinedTextField(candidate.explanation, { vm.edit(candidate.id, "explanation", it) },
                            label = { Text("解析与选项理由") }, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
                        candidate.references.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        candidate.problem()?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Row {
                            Checkbox(checked=candidate.approved,onCheckedChange={vm.approve(candidate.id,it)},enabled=!state.busy && candidate.problem()==null,modifier=Modifier.testTag("approve_$index"))
                            Text("我已核对题干、答案、选项、解析和原文依据",modifier=Modifier.weight(1f))
                        }
                        TextButton(onClick={vm.remove(candidate.id)},enabled=!state.busy) {Text("删除候选题")}
                    }
                }
            }
            item {
                if(state.candidates.isNotEmpty()) {
                    Button(onClick={vm.importApproved()},enabled=!state.busy,modifier=Modifier.fillMaxWidth().testTag("import_approved")) {Text("将已核对题目加入题库")}
                    if (state.insertedIds.isNotEmpty()) {
                        Button(onClick = {
                            val ids = state.insertedIds.joinToString(",")
                            navController.navigate("imported/$deckId/$ids") { launchSingleTop = true }
                        }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("start_generated_practice")) {
                            Text("练习本次新增的 ${state.insertedIds.size} 题")
                        }
                    }
                }
            }
        }
    }
}

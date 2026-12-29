package com.example.english.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.english.data.repository.BackupInfo
import com.example.english.ui.components.SwitchSetting
import com.example.english.ui.viewmodel.*
import java.text.DateFormat
import java.util.Date

private fun BackupInfo.displayTime() = DateFormat.getDateTimeInstance().format(Date(createdAt))

@Composable
internal fun BackupManagementCard(viewModel: SettingsViewModel, backups: BackupViewModel = viewModel()) {
    val state by backups.state.collectAsState()
    val settings by viewModel.settings.collectAsState()
    var picker by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = state.busy) {}
    LaunchedEffect(backups) { backups.refresh() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("数据备份", style = MaterialTheme.typography.titleMedium)
            Text("备份题库、词库和学习记录。恢复保留本机外观和提醒设置。卸载实验版会删除应用内备份。",
                style = MaterialTheme.typography.bodyMedium)
            SwitchSetting("自动备份", "切到后台时保存，保留最近三份自动备份", settings.isAutoBackup, viewModel::updateAutoBackup)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = backups::create, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("立即备份") }
                OutlinedButton(onClick = { picker = true }, enabled = !state.busy && state.files.isNotEmpty(),
                    modifier = Modifier.weight(1f)) { Text("恢复") }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.message.isNotEmpty()) Text(state.message)
            Text("备份历史 (${state.files.size})", style = MaterialTheme.typography.titleMedium)
            state.files.take(if (expanded) state.files.size else 3).forEach { item ->
                HorizontalDivider()
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.displayTime())
                        Text("${item.name} · ${item.bytes / 1024} KB", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { backups.select(BackupRequest(item, BackupAction.RESTORE)) },
                        modifier = Modifier.testTag("restore-${item.name}"), enabled = !state.busy) { Text("恢复") }
                    Box {
                        TextButton(onClick = { menu = item.name }, enabled = !state.busy) { Text("更多") }
                        DropdownMenu(expanded = menu == item.name, onDismissRequest = { menu = null }) {
                            listOf(BackupAction.REPAIR, BackupAction.DELETE).forEach { action ->
                                DropdownMenuItem(text = { Text(action.label) }, onClick = {
                                    menu = null
                                    backups.select(BackupRequest(item, action))
                                })
                            }
                        }
                    }
                }
            }
            if (state.files.size > 3) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起" else "查看全部")
            }
            Text(backups.path, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (picker) AlertDialog(
        onDismissRequest = { picker = false }, title = { Text("选择备份") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(state.files, key = { it.name }) { item ->
                    TextButton(onClick = {
                        picker = false
                        backups.select(BackupRequest(item, BackupAction.RESTORE))
                    }) { Text("${item.displayTime()}\n${item.name}") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picker = false }) { Text("取消") } }
    )
    state.request?.let { request ->
        val action = request.action
        val note = when (action) {
            BackupAction.RESTORE -> "当前学习数据会被覆盖。恢复前将另存一份备份。"
            BackupAction.DELETE -> "删除后无法找回此备份。"
            BackupAction.REPAIR -> "将先校验副本，成功后替换原文件。"
        }
        AlertDialog(
            onDismissRequest = { backups.select(null) },
            title = { Text("确认${action.label}备份？") },
            text = { Text("${request.item.name}\n${request.item.displayTime()}\n\n$note") },
            confirmButton = { Button(onClick = backups::confirm) { Text("确认${action.label}") } },
            dismissButton = { TextButton(onClick = { backups.select(null) }) { Text("取消") } }
        )
    }
}

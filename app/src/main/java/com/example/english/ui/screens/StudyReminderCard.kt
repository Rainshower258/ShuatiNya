package com.example.english.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.english.ui.viewmodel.SettingsViewModel

/**
 * 学习提醒卡片
 */
@Composable
internal fun StudyReminderCard(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val studyReminderEnabled by viewModel.studyReminderEnabled.collectAsState()
    val reminderTimeMillis by viewModel.reminderTimeMillis.collectAsState()
    val reminderType by viewModel.reminderType.collectAsState()
    val notice by viewModel.message.collectAsState()
    if (notice.isNotBlank()) Text(notice)
    val missingPermissions = viewModel.checkPermissions()

    // 临时状态（用于在点击"应用"前存储用户选择）
    var tempReminderType by remember { mutableStateOf(reminderType) }
    var tempReminderTimeMillis by remember { mutableStateOf(reminderTimeMillis) }
    var showTimePicker by remember { mutableStateOf(false) }
    var hasChanges by remember { mutableStateOf(false) }

    // 同步已保存的设置到临时状态
    LaunchedEffect(reminderType, reminderTimeMillis) {
        if (!hasChanges) {
            tempReminderType = reminderType
            tempReminderTimeMillis = reminderTimeMillis
        }
    }

    val (hour, minute) = remember(tempReminderTimeMillis) {
        com.example.english.ui.components.parseTimeFromMillis(tempReminderTimeMillis)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 标题行
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            "每日学习提醒",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "设置固定时间提醒学习",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = studyReminderEnabled,
                    onCheckedChange = { viewModel.updateStudyReminder(it, tempReminderType, hour, minute) }
                )
            }

            // Keep all channels reachable after a scheduling failure or while disabled.
            Box {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    // 步骤1: 提醒方式选择
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "1️⃣ 提醒方式",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        if (tempReminderType != reminderType) {
                            Text(
                                "（待应用）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = tempReminderType == "NOTIFICATION",
                            onClick = {
                                tempReminderType = "NOTIFICATION"
                                hasChanges = true
                            },
                            label = { Text("通知") },
                            leadingIcon = if (tempReminderType == "NOTIFICATION") {
                                { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = tempReminderType == "CALENDAR",
                            onClick = {
                                tempReminderType = "CALENDAR"
                                hasChanges = true
                            },
                            label = { Text("日历") },
                            leadingIcon = if (tempReminderType == "CALENDAR") {
                                { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = tempReminderType == "ALARM",
                            onClick = {
                                tempReminderType = "ALARM"
                                hasChanges = true
                            },
                            label = { Text("闹钟") },
                            leadingIcon = if (tempReminderType == "ALARM") {
                                { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // 说明文字
                    Text(
                        text = when (tempReminderType) {
                            "NOTIFICATION" -> "通知提醒：实验版静默发送"
                            "CALENDAR" -> "📅 日历事件：会写入系统日历"
                            "ALARM" -> "定时提醒：本地测试使用静默通知"
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )

                    Spacer(Modifier.height(16.dp))

                    // 步骤2: 提醒时间
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "2️⃣ 提醒时间",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        if (tempReminderTimeMillis != reminderTimeMillis) {
                            Text(
                                "（待应用）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("选择时间：${com.example.english.ui.components.formatTime(hour, minute)}")
                    }

                    Spacer(Modifier.height(16.dp))

                    // 步骤3: 应用设置
                    Text(
                        "3️⃣ 应用设置",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 应用按钮
                        Button(
                            onClick = {
                                val (h, m) = com.example.english.ui.components.parseTimeFromMillis(tempReminderTimeMillis)
                                viewModel.applyReminder(tempReminderType, h, m)
                                hasChanges = false
                            },
                            enabled = hasChanges,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (hasChanges) "应用设置" else "已应用")
                        }

                        // 测试按钮
                        OutlinedButton(
                            onClick = { viewModel.testReminder() },
                            enabled = studyReminderEnabled && !hasChanges,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("测试")
                        }
                    }

                    // 状态显示
                    var statusText by remember { mutableStateOf("检查中...") }
                    LaunchedEffect(studyReminderEnabled, reminderType, reminderTimeMillis, notice) {
                        statusText = if (studyReminderEnabled) viewModel.getReminderStatus() else "提醒已关闭，可更改方式"
                    }

                    if (statusText.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "当前状态：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusText.startsWith("✅")) {
                                    Color(0xFF4CAF50)
                                } else if (statusText.startsWith("❌")) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    // 提示信息
                    if (hasChanges) {
                        Spacer(Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "您有未应用的更改，点击\"应用设置\"以保存",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    // 权限警告
                    if (missingPermissions.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "缺少必要权限",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        "部分功能可能无法正常使用",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                TextButton(onClick = { viewModel.openAppSettings() }) {
                                    Text("设置")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 时间选择器对话框
    if (showTimePicker) {
        com.example.english.ui.components.TimePickerDialog(
            initialHour = hour,
            initialMinute = minute,
            onConfirm = { selectedHour, selectedMinute ->
                // 更新临时状态
                val reminderManager = com.example.english.util.ReminderManager(context)
                tempReminderTimeMillis = reminderManager.calculateNextReminderTime(selectedHour, selectedMinute)
                hasChanges = true
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false }
        )
    }
}

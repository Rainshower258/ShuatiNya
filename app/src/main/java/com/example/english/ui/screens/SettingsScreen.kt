package com.example.english.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import coil.compose.rememberAsyncImagePainter
import coil.decode.GifDecoder
import coil.request.ImageRequest
import com.example.english.ui.components.ColorPicker
import com.example.english.ui.components.SliderSetting
import com.example.english.ui.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val fontSize by viewModel.fontSize.collectAsState()
    val backgroundColor by viewModel.backgroundColor.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // === 外观设置 ===
            item {
                Text(
                    text = "外观设置",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }

            // 主题模式
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "主题模式",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "选择浅色或深色主题",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FilterChip(
                                selected = themeMode == "LIGHT",
                                onClick = { viewModel.updateThemeMode("LIGHT") },
                                label = { Text("浅色") },
                                leadingIcon = if (themeMode == "LIGHT") {
                                    { Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp)) }
                                } else null,
                                modifier = Modifier.weight(1f)
                            )

                            FilterChip(
                                selected = themeMode == "DARK",
                                onClick = { viewModel.updateThemeMode("DARK") },
                                label = { Text("深色") },
                                leadingIcon = if (themeMode == "DARK") {
                                    { Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp)) }
                                } else null,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 字体大小
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SliderSetting(
                            title = "字体大小",
                            value = fontSize,
                            onValueChange = { viewModel.updateFontSize(it) },
                            valueRange = 12f..24f,
                            steps = 11,
                            valueDisplay = { "${it.toInt()} sp" }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // 预览
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "预览效果 Preview",
                                    fontSize = fontSize.sp
                                )
                                Text(
                                    text = "这是一段示例文字用于预览字体大小效果",
                                    fontSize = (fontSize - 2).sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 背景颜色
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Icon(
                                Icons.Default.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "背景颜色",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = "深浅主题分别保存，可随时恢复预设",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        ColorPicker(
                            currentColor = Color(backgroundColor.toInt()),
                            onColorSelected = { color ->
                                viewModel.updateBackgroundColor(color.toArgb().toLong())
                            }
                        )
                    }
                }
            }

            // === 学习设置 ===
            item {
                Text(
                    text = "学习设置",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            item {
                StudyReminderCard(viewModel = viewModel)
            }

            // === 数据管理 ===
            item {
                Text(
                    text = "数据管理",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            item {
                BackupManagementCard(viewModel = viewModel)
            }

            // === 关于 ===
            item {
                Text(
                    text = "关于",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // GIF 图标
                        val context = LocalContext.current
                        val imageLoader = ImageLoader.Builder(context)
                            .components {
                                add(GifDecoder.Factory())
                            }
                            .build()

                        val painter = rememberAsyncImagePainter(
                            model = ImageRequest.Builder(context)
                                .data("file:///android_asset/1000022308.gif")
                                .build(),
                            imageLoader = imageLoader
                        )

                        Image(
                            painter = painter,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "刷题Nya",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "版本 ${com.example.english.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "单词/刷题记忆助手",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

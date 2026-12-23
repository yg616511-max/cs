package io.github.zensu357.camswap.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.zensu357.camswap.*

@Composable
fun HomeScreen(
    streamController: StreamAudioSyncController,
    onNavigateManage: () -> Unit,
    onNavigateSettings: () -> Unit
) {
    val context = LocalContext.current
    val state by EngineModeManager.state.collectAsState()
    val streamStatus by streamController.status.collectAsState()
    val keys = EngineModeManager.toggleKeys()

    var streamInput by remember(state.streamUrl) { mutableStateOf(state.streamUrl) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "CamSwap Pro",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        val cardColor = when (state.activeMode) {
            EngineMode.HOOK_XPOSED -> MaterialTheme.colorScheme.primaryContainer
            EngineMode.CONTAINER_SANDBOX -> MaterialTheme.colorScheme.secondaryContainer
            EngineMode.NOROOT_STANDALONE -> MaterialTheme.colorScheme.surfaceVariant
        }

        Card(colors = CardDefaults.cardColors(containerColor = cardColor)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = state.activeMode.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when {
                                    state.hookActiveInCurrentProcess -> "当前进程已挂载 Hook 增强"
                                    state.hookFrameworkDetected -> "检测到框架环境，免 Root 引擎就绪"
                                    else -> "免 Root 独立链路就绪（支持容器/重打包挂载）"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    AssistChip(
                        onClick = { EngineModeManager.refreshEnvironment(context) },
                        label = { Text(state.activeMode.badge) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("自动切换（Hook / 容器 / 免 Root）", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.autoSwitchEnabled,
                        onCheckedChange = { EngineModeManager.setAutoSwitch(context, it) }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EngineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.activeMode == mode,
                            onClick = { EngineModeManager.switchModeManually(context, mode) },
                            label = { Text(mode.badge) }
                        )
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("媒体源类型", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MediaSourceType.entries.forEach { type ->
                        val selected = state.mediaSourceType == type
                        if (selected) {
                            Button(onClick = { EngineModeManager.setMediaSourceType(type) }) {
                                Text(type.label)
                            }
                        } else {
                            OutlinedButton(onClick = { EngineModeManager.setMediaSourceType(type) }) {
                                Text(type.label)
                            }
                        }
                    }
                }

                if (state.mediaSourceType == MediaSourceType.NETWORK_STREAM) {
                    OutlinedTextField(
                        value = streamInput,
                        onValueChange = { streamInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("RTSP / RTMP / HLS / HTTP-FLV 地址") },
                        placeholder = { Text("rtsp:// 或 https://.../index.m3u8") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            EngineModeManager.setStreamUrl(streamInput)
                            streamController.startNetworkStream(streamInput)
                        }) {
                            Text("连接并同步")
                        }
                        OutlinedButton(onClick = { streamController.stopStream() }) {
                            Text("断开")
                        }
                    }
                    Text(
                        text = "流状态：${streamStatus.stateText}  |  重连次数：${streamStatus.reconnectCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onNavigateManage) {
                            Icon(Icons.Outlined.VideoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("选择本地媒体")
                        }
                        OutlinedButton(onClick = onNavigateSettings) {
                            Text("高级参数")
                        }
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("麦克风 Hook", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("静音 / 替换 / 视频原声音轨同步", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = state.audioHookEnabled,
                        onCheckedChange = { EngineModeManager.setAudioHookEnabled(it) }
                    )
                }

                AudioHookMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = state.audioHookMode == mode,
                            onClick = {
                                EngineModeManager.setAudioHookMode(mode)
                                streamController.applyAudioMode(mode)
                            }
                        )
                        Column {
                            Text(mode.label, fontWeight = FontWeight.Medium)
                            Text(mode.desc, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickSwitchRow("启用通知栏控制", state.notificationControlEnabled) {
                    EngineModeManager.updateToggle(EngineModeManager.toggleKeys().notifCtrl, it)
                }
                QuickSwitchRow("替换视频时播放原声音频", state.playOriginalAudio) {
                    EngineModeManager.updateToggle(EngineModeManager.toggleKeys().playAudio, it)
                }
                QuickSwitchRow("启用拍照内容替换", state.photoReplaceEnabled) {
                    EngineModeManager.updateToggle(EngineModeManager.toggleKeys().photoReplace, it)
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("版本 ${state.versionName} (${state.buildTime})", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com"))
                        )
                    }) {
                        Text("GitHub")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

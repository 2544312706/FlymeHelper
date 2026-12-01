package io.github.flymehelper.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.flymehelper.BuildConfig
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.ui.components.SectionCard
import io.github.flymehelper.util.RootShell
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    service: XposedService?,
    onShowMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeScopes by remember(service) { mutableStateOf<List<String>>(emptyList()) }
    var runningTargets by remember(service) { mutableStateOf<List<HookedTarget>>(emptyList()) }
    var rootAvailable by remember { mutableStateOf<Boolean?>(null) }

    fun refreshServiceInfo() {
        if (service == null) {
            activeScopes = emptyList()
            runningTargets = emptyList()
            return
        }
        activeScopes = runCatching { service.scope }.getOrDefault(emptyList())
        runningTargets = if (service.apiVersion >= XposedService.API_102) {
            runCatching { service.runningTargets }.getOrDefault(emptyList())
        } else emptyList()
    }

    LaunchedEffect(service) {
        refreshServiceInfo()
        rootAvailable = RootShell.hasRoot()
    }

    val missingScopes = remember(activeScopes) {
        PrefsKeys.RECOMMENDED_SCOPES.filter { it !in activeScopes }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Status Banner Card
        val isActive = service != null
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isActive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    },
                    modifier = Modifier.size(36.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isActive) "模块已激活 (libxposed)" else "模块未激活",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val detail = if (service != null) {
                        "${service.frameworkName} ${service.frameworkVersion} · API ${service.apiVersion}"
                    } else {
                        "请在 LSPosed (API 101/102) 中启用本模块并勾选作用域"
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        },
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.DISPLAY} · v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.72f)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Scope management
        if (service != null) {
            SectionCard(
                title = "作用域管理",
                subtitle = "已授权 ${activeScopes.size} / ${PrefsKeys.RECOMMENDED_SCOPES.size} 个推荐作用域",
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PrefsKeys.RECOMMENDED_SCOPES.forEach { pkg ->
                            val enabled = pkg in activeScopes
                            AssistChip(
                                onClick = {},
                                label = {
                                    Text(
                                        text = pkg.substringAfterLast('.') + if (enabled) " ✓" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (missingScopes.isNotEmpty()) {
                            Button(
                                onClick = {
                                    service.requestScope(
                                        missingScopes,
                                        object : XposedService.OnScopeEventListener {
                                            override fun onScopeRequestApproved(approved: List<String>) {
                                                refreshServiceInfo()
                                                onShowMessage("已添加作用域: ${approved.size} 个")
                                            }

                                            override fun onScopeRequestFailed(message: String) {
                                                onShowMessage("作用域申请失败: $message")
                                            }
                                        },
                                    )
                                },
                            ) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("申请缺失作用域 (${missingScopes.size})")
                            }
                        }
                        OutlinedButton(onClick = { refreshServiceInfo() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("刷新状态")
                        }
                    }
                }
            }
        }

        // Quick Actions (Hot reload & Root restart)
        SectionCard(
            title = "快捷控制",
            subtitle = when (rootAvailable) {
                true -> "Root 权限可用 · 支持直接重启系统组件"
                false -> "未授予 Root 权限 · 仅支持 LSPosed 远程配置与热重载"
                null -> "正在检测 Root 状态..."
            },
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                val r = RootShell.restartSystemUI()
                                onShowMessage(if (r.isSuccess) "已重启 SystemUI" else "重启失败: ${r.stderr}")
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("重启状态栏")
                    }
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                val r = RootShell.restartLauncher()
                                onShowMessage(if (r.isSuccess) "已重启 Flyme 桌面" else "重启失败: ${r.stderr}")
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("重启桌面")
                    }
                }

                if (service != null && service.apiVersion >= XposedService.API_102) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            refreshServiceInfo()
                            if (runningTargets.isEmpty()) {
                                onShowMessage("当前没有运行中的已 Hook 进程")
                            } else {
                                var count = 0
                                runningTargets.forEach { target ->
                                    runCatching {
                                        service.hotReloadModule(target, null) { t, result ->
                                            onShowMessage("热重载 ${t.processName}: ${result.status}")
                                        }
                                        count++
                                    }
                                }
                                onShowMessage("已向 $count 个运行中进程发送 API 102 热重载请求")
                            }
                        },
                    ) {
                        Text("热重载已注入进程 (${runningTargets.size})")
                    }
                }
            }
        }
    }
}

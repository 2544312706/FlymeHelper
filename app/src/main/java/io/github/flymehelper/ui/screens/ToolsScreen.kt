package io.github.flymehelper.ui.screens

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.flymehelper.BuildConfig
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.ui.PrefsStore
import io.github.flymehelper.ui.components.SectionCard
import io.github.flymehelper.ui.components.SwitchSettingRow
import io.github.flymehelper.util.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SystemAppEntry(
    val label: String,
    val packageName: String,
    val enabled: Boolean,
)

@Composable
fun ToolsScreen(
    prefs: PrefsStore,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<SystemAppEntry>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var onlyDisabled by remember { mutableStateOf(false) }
    var confirmTarget by remember { mutableStateOf<SystemAppEntry?>(null) }

    fun reloadApps() {
        scope.launch {
            apps = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
                    .map { info ->
                        SystemAppEntry(
                            label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName),
                            packageName = info.packageName,
                            enabled = info.enabled,
                        )
                    }
                    .sortedWith(compareBy<SystemAppEntry> { it.enabled }.thenBy { it.label })
            }
        }
    }

    LaunchedEffect(Unit) { reloadApps() }

    val filtered = remember(apps, search, onlyDisabled) {
        apps.filter { entry ->
            (!onlyDisabled || !entry.enabled) &&
                (search.isBlank() ||
                    entry.label.contains(search, ignoreCase = true) ||
                    entry.packageName.contains(search, ignoreCase = true))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        item {
            SectionCard(title = "模块设置") {
                SwitchSettingRow(
                    title = "隐藏桌面应用图标",
                    summary = "隐藏后仍可从 LSPosed 管理器模块列表点击进入",
                    checked = prefs.getBoolean(PrefsKeys.HIDE_MODULE_LAUNCHER_ICON, false),
                    onCheckedChange = { hide ->
                        prefs.putBoolean(PrefsKeys.HIDE_MODULE_LAUNCHER_ICON, hide)
                        val alias = ComponentName(context, "io.github.flymehelper.ui.LauncherAlias")
                        val newState = if (hide) {
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        } else {
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        }
                        context.packageManager.setComponentEnabledSetting(
                            alias,
                            newState,
                            PackageManager.DONT_KILL_APP,
                        )
                        onShowMessage(if (hide) "已隐藏桌面图标" else "已恢复桌面图标")
                    },
                )
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Flyme 助手 · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "纯现代重构版 · Jetpack Compose MD3 · libxposed API 101/102 · DexKit 2.3",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Text(
                text = "系统应用冻结管理 (需 Root)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                placeholder = { Text("搜索系统应用名称或包名...") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !onlyDisabled,
                    onClick = { onlyDisabled = false },
                    label = { Text("全部系统应用 (${apps.size})") },
                )
                FilterChip(
                    selected = onlyDisabled,
                    onClick = { onlyDisabled = true },
                    label = { Text("已冻结 (${apps.count { !it.enabled }})") },
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        items(filtered, key = { it.packageName }) { app ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { confirmTarget = app }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = if (app.enabled) "正常" else "已冻结",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (app.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }

    confirmTarget?.let { target ->
        val actionText = if (target.enabled) "冻结" else "解冻"
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = { Text("确认${actionText}系统应用？") },
            text = { Text("${target.label}\n${target.packageName}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmTarget = null
                        scope.launch {
                            val r = RootShell.setPackageEnabled(target.packageName, !target.enabled)
                            if (r.isSuccess) {
                                onShowMessage("已${actionText}: ${target.label}")
                                reloadApps()
                            } else {
                                onShowMessage("${actionText}失败: ${r.stderr}")
                            }
                        }
                    },
                ) { Text(actionText) }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) { Text("取消") }
            },
        )
    }
}

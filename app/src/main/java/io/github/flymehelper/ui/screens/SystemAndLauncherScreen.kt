package io.github.flymehelper.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.ui.PrefsStore
import io.github.flymehelper.ui.components.SectionCard
import io.github.flymehelper.ui.components.SwitchSettingRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class LaunchableApp(
    val label: String,
    val packageName: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemAndLauncherScreen(
    prefs: PrefsStore,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var showHideAppsDialog by remember { mutableStateOf(false) }

    val gridOptions = listOf(
        "" to "跟随系统",
        "4x5" to "4 × 5",
        "5x5" to "5 × 5",
        "5x6" to "5 × 6",
        "5x7" to "5 × 7",
        "6x6" to "6 × 6",
    )
    val selectedGrid = prefs.getString(PrefsKeys.LAUNCHER_GRID_OVERRIDE, "")
    val hiddenApps = prefs.getStringSet(PrefsKeys.LAUNCHER_HIDDEN_APPS)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SectionCard(
            title = "Flyme 桌面定制",
            subtitle = "修改布局或隐藏应用后建议在首页一键重启桌面生效",
        ) {
            SwitchSettingRow(
                title = "隐藏桌面图标标签文字",
                summary = "隐藏桌面应用图标与文件夹下方的名称文字",
                checked = prefs.getBoolean(PrefsKeys.LAUNCHER_HIDE_ICON_LABEL, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.LAUNCHER_HIDE_ICON_LABEL, it) },
            )

            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = "桌面网格布局覆盖",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    gridOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedGrid == key,
                            onClick = {
                                prefs.putString(PrefsKeys.LAUNCHER_GRID_OVERRIDE, key)
                                onShowMessage("已设置网格：$label（重启桌面生效）")
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showHideAppsDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "桌面隐藏应用列表",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "已选择隐藏 ${hiddenApps.size} 个应用（点击管理）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCard(
            title = "应用安装器与系统更新",
            subtitle = "签名/降级等核心校验请继续交给核心破解模块处理",
        ) {
            SwitchSettingRow(
                title = "启用原生应用安装界面",
                summary = "将 Flyme 定制安装页切换为 Android 原生安装界面",
                checked = prefs.getBoolean(PrefsKeys.ENABLE_NATIVE_INSTALLER, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.ENABLE_NATIVE_INSTALLER, it) },
            )
            SwitchSettingRow(
                title = "拦截系统更新检测",
                summary = "屏蔽系统更新检查与弹窗提示，防止误触发 OTA 升级",
                checked = prefs.getBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE, it) },
            )
            SwitchSettingRow(
                title = "捕获 OTA 更新包下载地址",
                summary = "检测到固件更新响应时在 Xposed 日志输出固件版本与下载链接",
                checked = prefs.getBoolean(PrefsKeys.CAPTURE_UPDATE_URL, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.CAPTURE_UPDATE_URL, it) },
                showDivider = false,
            )
        }
    }

    if (showHideAppsDialog) {
        var allApps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
        var query by remember { mutableStateOf("") }
        var workingSet by remember(hiddenApps) { mutableStateOf(hiddenApps) }

        LaunchedEffect(Unit) {
            allApps = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .distinct()
                    .map { pkg ->
                        val label = runCatching {
                            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                        }.getOrDefault(pkg)
                        LaunchableApp(label, pkg)
                    }
                    .sortedWith(compareByDescending<LaunchableApp> { it.packageName in hiddenApps }.thenBy { it.label })
            }
        }

        val filtered = remember(allApps, query) {
            if (query.isBlank()) allApps
            else allApps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }

        AlertDialog(
            onDismissRequest = { showHideAppsDialog = false },
            title = { Text("选择桌面隐藏的应用 (${workingSet.size})") },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("搜索应用名或包名") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = app.packageName in workingSet
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        workingSet = if (checked) workingSet - app.packageName else workingSet + app.packageName
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        workingSet = if (isChecked) workingSet + app.packageName else workingSet - app.packageName
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        prefs.putStringSet(PrefsKeys.LAUNCHER_HIDDEN_APPS, workingSet)
                        showHideAppsDialog = false
                        onShowMessage("已保存隐藏列表 (${workingSet.size} 个)，重启桌面生效")
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showHideAppsDialog = false }) { Text("取消") }
            },
        )
    }
}

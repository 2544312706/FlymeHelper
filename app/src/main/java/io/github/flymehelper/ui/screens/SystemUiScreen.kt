package io.github.flymehelper.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.ui.PrefsStore
import io.github.flymehelper.ui.components.InputSettingRow
import io.github.flymehelper.ui.components.SectionCard
import io.github.flymehelper.ui.components.SwitchSettingRow
import io.github.flymehelper.util.RootShell
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SystemUiScreen(
    prefs: PrefsStore,
    onShowMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    fun toggleBlacklist(key: String, checked: Boolean) {
        prefs.putBoolean(key, checked)
        prefs.raw()?.let { raw ->
            scope.launch { RootShell.syncIconBlacklist(raw) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SectionCard(
            title = "系统提示与交互增强",
            subtitle = "已剔除 Flyme 12.7 原生自带项，仅保留系统未提供的增强功能",
        ) {
            SwitchSettingRow(
                title = "隐藏开发者选项风险警告",
                summary = "屏蔽开启开发者选项后系统通知栏的常驻风险提示",
                checked = prefs.getBoolean(PrefsKeys.HIDE_DEVELOPER_WARNING, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_DEVELOPER_WARNING, it) },
            )
            SwitchSettingRow(
                title = "禁用全屏充电动画",
                summary = "插入充电器时不弹出全屏充电特效动画（保留拔线亮屏）",
                checked = prefs.getBoolean(PrefsKeys.DISABLE_CHARGE_ANIMATION, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.DISABLE_CHARGE_ANIMATION, it) },
            )
            InputSettingRow(
                title = "侧滑返回自定义震动时长 (ms)",
                summary = "留空则保持系统默认；推荐 20~50",
                value = prefs.getString(PrefsKeys.BACK_GESTURE_VIBRATE_MS, ""),
                placeholder = "例如：35",
                hint = "输入 1~200 之间的毫秒数；清空即可恢复默认",
                validator = { input ->
                    if (input.isBlank()) null
                    else {
                        val n = input.trim().toLongOrNull()
                        if (n == null || n !in 1L..200L) "请输入 1 到 200 之间的整数" else null
                    }
                },
                onValueSaved = { prefs.putString(PrefsKeys.BACK_GESTURE_VIBRATE_MS, it) },
                showDivider = false,
            )
        }

        SectionCard(
            title = "状态栏时间与运营商",
            subtitle = "自定义格式优先级高于下方快捷组合开关",
        ) {
            SwitchSettingRow(
                title = "显示秒数",
                summary = "在状态栏时间后追加秒数（同步设置 clock_seconds）",
                checked = prefs.getBoolean(PrefsKeys.CLOCK_SHOW_SECONDS, false),
                onCheckedChange = { checked ->
                    prefs.putBoolean(PrefsKeys.CLOCK_SHOW_SECONDS, checked)
                    scope.launch { RootShell.syncClockSeconds(checked) }
                },
            )
            SwitchSettingRow(
                title = "显示星期",
                summary = "在状态栏时间旁追加星期信息",
                checked = prefs.getBoolean(PrefsKeys.CLOCK_SHOW_WEEK, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.CLOCK_SHOW_WEEK, it) },
            )
            SwitchSettingRow(
                title = "显示中文时段",
                summary = "在时间前显示清晨/上午/中午/下午/傍晚/晚上/深夜",
                checked = prefs.getBoolean(PrefsKeys.CLOCK_SHOW_CHINESE_PERIOD, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.CLOCK_SHOW_CHINESE_PERIOD, it) },
            )
            SwitchSettingRow(
                title = "显示 AM / PM",
                summary = "在时间前显示英文上下午标记",
                checked = prefs.getBoolean(PrefsKeys.CLOCK_SHOW_AM_PM, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.CLOCK_SHOW_AM_PM, it) },
            )
            SwitchSettingRow(
                title = "星期使用英文格式",
                summary = "切换星期语言为英文缩写 (Mon, Tue...)",
                checked = prefs.getBoolean(PrefsKeys.CLOCK_USE_ENGLISH, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.CLOCK_USE_ENGLISH, it) },
            )
            InputSettingRow(
                title = "自定义 SimpleDateFormat 时间格式",
                summary = "如 MM-dd HH:mm:ss",
                value = prefs.getString(PrefsKeys.CLOCK_CUSTOM_FORMAT, ""),
                placeholder = "例如：HH:mm:ss EE",
                hint = "遵循 Java SimpleDateFormat 语法；留空使用上方组合选项",
                validator = { input ->
                    if (input.isBlank()) null
                    else runCatching {
                        SimpleDateFormat(input.trim(), Locale.SIMPLIFIED_CHINESE).format(Date())
                        null
                    }.getOrElse { "时间格式语法有误" }
                },
                onValueSaved = { fmt ->
                    prefs.putString(PrefsKeys.CLOCK_CUSTOM_FORMAT, fmt)
                    if (fmt.isNotEmpty()) {
                        val preview = runCatching {
                            SimpleDateFormat(fmt, Locale.SIMPLIFIED_CHINESE).format(Date())
                        }.getOrDefault("")
                        onShowMessage("已保存，预览效果：$preview")
                    }
                },
            )
            InputSettingRow(
                title = "自定义锁屏/状态栏运营商名称",
                summary = "留空则显示系统原始运营商名称",
                value = prefs.getString(PrefsKeys.CUSTOM_CARRIER_NAME, ""),
                placeholder = "例如：Flyme 12",
                onValueSaved = { prefs.putString(PrefsKeys.CUSTOM_CARRIER_NAME, it) },
                showDivider = false,
            )
        }

        SectionCard(
            title = "状态栏图标隐藏与细节",
            subtitle = "闹钟、HD、无卡、震动、实时网速请直接在系统设置「状态栏与通知」中配置",
        ) {
            SwitchSettingRow(
                title = "隐藏蓝牙图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_BLUETOOTH, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_BLUETOOTH, it) },
            )
            SwitchSettingRow(
                title = "隐藏定位图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_LOCATION, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_LOCATION, it) },
            )
            SwitchSettingRow(
                title = "隐藏热点图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_HOTSPOT, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_HOTSPOT, it) },
            )
            SwitchSettingRow(
                title = "隐藏 VPN 图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_VPN, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_VPN, it) },
            )
            SwitchSettingRow(
                title = "隐藏 USB 调试图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_USB_DEBUG, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_ICON_USB_DEBUG, it) },
            )
            SwitchSettingRow(
                title = "隐藏流量监控水滴图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_TRAFFIC_SAVER, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_ICON_TRAFFIC_SAVER, it) },
            )
            SwitchSettingRow(
                title = "隐藏 SIM 1 信号图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_SIM1, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_ICON_SIM1, it) },
            )
            SwitchSettingRow(
                title = "隐藏 SIM 2 信号图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_SIM2, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_ICON_SIM2, it) },
            )
            SwitchSettingRow(
                title = "隐藏 Wi-Fi 图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_WIFI, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_WIFI, it) },
            )
            SwitchSettingRow(
                title = "隐藏状态栏时钟",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_CLOCK, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_CLOCK, it) },
            )
            SwitchSettingRow(
                title = "隐藏电池图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_BATTERY, false),
                onCheckedChange = { toggleBlacklist(PrefsKeys.HIDE_ICON_BATTERY, it) },
            )
            SwitchSettingRow(
                title = "隐藏状态栏通知应用图标",
                checked = prefs.getBoolean(PrefsKeys.HIDE_ICON_NOTIFICATION_APP, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.HIDE_ICON_NOTIFICATION_APP, it) },
            )
            SwitchSettingRow(
                title = "电量百分比追加 % 符号",
                summary = "在精简图标外电量数字后强制补齐百分号",
                checked = prefs.getBoolean(PrefsKeys.BATTERY_PERCENT_SIMPLE, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.BATTERY_PERCENT_SIMPLE, it) },
                showDivider = false,
            )
        }
    }
}

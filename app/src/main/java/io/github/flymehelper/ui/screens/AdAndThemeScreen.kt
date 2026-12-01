package io.github.flymehelper.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.ui.PrefsStore
import io.github.flymehelper.ui.components.SectionCard
import io.github.flymehelper.ui.components.SwitchSettingRow

@Composable
fun AdAndThemeScreen(
    prefs: PrefsStore,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SectionCard(
            title = "广告屏蔽（DexKit 2.3 抗混淆）",
            subtitle = "首次进入目标 App 自动执行 DexKit 特征查找并按 APK 版本缓存，后续启动零开销",
        ) {
            SwitchSettingRow(
                title = "全局屏蔽魅族原生 & 聚合广告 SDK",
                summary = "跨应用拦截魅族内置广告底座、聚合广告与 WebView mzAd JS 桥接",
                checked = prefs.getBoolean(PrefsKeys.ENABLE_GLOBAL_AD_BLOCK, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.ENABLE_GLOBAL_AD_BLOCK, it) },
            )
            SwitchSettingRow(
                title = "Flyme 天气去广告与资讯流",
                summary = "屏蔽天气开屏、信息流资讯、预测文章与各详情页广告卡片",
                checked = prefs.getBoolean(PrefsKeys.ENABLE_WEATHER_AD_BLOCK, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.ENABLE_WEATHER_AD_BLOCK, it) },
            )
            SwitchSettingRow(
                title = "Flyme 浏览器去广告与推广",
                summary = "屏蔽浏览器开屏、自建插屏弹窗、搜索直达/结果广告、导航及信息流广告",
                checked = prefs.getBoolean(PrefsKeys.ENABLE_BROWSER_AD_BLOCK, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.ENABLE_BROWSER_AD_BLOCK, it) },
                showDivider = false,
            )
        }

        SectionCard(
            title = "个性化主题中心净化",
            subtitle = "针对 com.meizu.customizecenter 12.5+，仅屏蔽开屏/插屏/信息流广告",
        ) {
            SwitchSettingRow(
                title = "主题中心去广告",
                summary = "跳过主题中心开屏广告并拦截内置信息流、插屏与聚合广告",
                checked = prefs.getBoolean(PrefsKeys.ENABLE_THEME_CENTER_AD_BLOCK, false),
                onCheckedChange = { prefs.putBoolean(PrefsKeys.ENABLE_THEME_CENTER_AD_BLOCK, it) },
                showDivider = false,
            )
        }
    }
}

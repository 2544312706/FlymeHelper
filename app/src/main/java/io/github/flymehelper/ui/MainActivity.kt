package io.github.flymehelper.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.flymehelper.FlymeHelperApp
import io.github.flymehelper.ui.screens.AdAndThemeScreen
import io.github.flymehelper.ui.screens.HomeScreen
import io.github.flymehelper.ui.screens.SystemAndLauncherScreen
import io.github.flymehelper.ui.screens.SystemUiScreen
import io.github.flymehelper.ui.screens.ToolsScreen
import io.github.flymehelper.ui.theme.FlymeHelperTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FlymeHelperTheme {
                FlymeHelperRoot()
            }
        }
    }
}

private enum class NavTab(val label: String, val title: String, val icon: ImageVector) {
    HOME("概览", "Flyme 助手", Icons.Rounded.Home),
    SYSTEM_UI("状态栏", "SystemUI 定制", Icons.Rounded.PhoneAndroid),
    LAUNCHER("系统", "桌面与系统增强", Icons.Rounded.Dashboard),
    AD_THEME("净化", "去广告与主题", Icons.Rounded.Block),
    TOOLS("工具", "工具与设置", Icons.Rounded.Build),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlymeHelperRoot() {
    val service by FlymeHelperApp.xposedService.collectAsStateWithLifecycle()
    val rawPrefs = remember(service) { FlymeHelperApp.getActivePreferences() }
    val prefs = rememberPrefsStore(rawPrefs)

    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    val tabs = NavTab.entries
    val currentTab = tabs[selectedIndex]

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(currentTab.title) })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedIndex == idx,
                        onClick = { selectedIndex = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (currentTab) {
                NavTab.HOME -> HomeScreen(service = service, onShowMessage = showMessage)
                NavTab.SYSTEM_UI -> SystemUiScreen(prefs = prefs, onShowMessage = showMessage)
                NavTab.LAUNCHER -> SystemAndLauncherScreen(prefs = prefs, onShowMessage = showMessage)
                NavTab.AD_THEME -> AdAndThemeScreen(prefs = prefs)
                NavTab.TOOLS -> ToolsScreen(prefs = prefs, onShowMessage = showMessage)
            }
        }
    }
}

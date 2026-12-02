package io.github.flymehelper.xposed.hooks

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.util.DisplayMetrics
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import kotlin.math.min

class LauncherHook : FeatureHook {
    override val name = "FlymeLauncher"
    override val targetPackages = setOf("com.meizu.flyme.launcher")

    @Volatile
    private var appliedHighRowGrid = false

    override fun onHook(ctx: HookContext) {
        hookHideIconLabel(ctx)
        hookGridOverride(ctx)
        hookHideApps(ctx)
    }

    private fun hookHideIconLabel(ctx: HookContext) {
        // 1. Primary BubbleTextView alpha suppression on DISPLAY_WORKSPACE (0) -> icons, folder names & app pairs
        ctx.hookMethod(
            "com.android.launcher3.BubbleTextView",
            "setTextAlpha",
            Float::class.javaPrimitiveType!!,
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.LAUNCHER_HIDE_ICON_LABEL)) {
                val display = HookContext.getField<Int>(chain.thisObject, "mDisplay") ?: -1
                if (display == 0) {
                    return@hookMethod chain.proceed(arrayOf(0.0f))
                }
            }
            chain.proceed()
        }

        // 2. Suppress Flyme 13 canvas-drawn blue-point titles (which bypass TextView setText / mTextAlpha)
        ctx.hookMethod(
            "com.meizu.flyme.launcher.bubbletextview.bluepoint.BluePointHandler",
            "shouldDrawBluePoint",
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.LAUNCHER_HIDE_ICON_LABEL)) false else chain.proceed()
        }

        // 3. Suppress Flyme 13 canvas-drawn push badge titles
        ctx.hookMethod(
            "com.meizu.flyme.launcher.push.PushInfoHandler",
            "shouldDrawPushInfo",
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.LAUNCHER_HIDE_ICON_LABEL)) false else chain.proceed()
        }
    }

    private fun hookGridOverride(ctx: HookContext) {
        // 1. Apply custom grid columns/rows right before DeviceProfile builders execute
        ctx.hookMethod(
            "com.android.launcher3.InvariantDeviceProfile",
            "applyPartnerDeviceProfileOverrides",
            Context::class.java,
            DisplayMetrics::class.java,
        ) { chain ->
            val res = chain.proceed()
            val grid = parseGrid(ctx.getString(PrefsKeys.LAUNCHER_GRID_OVERRIDE))
            if (grid == null) {
                appliedHighRowGrid = false
                return@hookMethod res
            }
            val (cols, rows) = grid
            val idp = chain.thisObject ?: return@hookMethod res
            HookContext.setField(idp, "numColumns", cols)
            HookContext.setField(idp, "numRows", rows)
            HookContext.setField(idp, "numAllAppsColumns", cols)
            HookContext.setField(idp, "numDatabaseAllAppsColumns", cols)
            appliedHighRowGrid = rows > 6
            ctx.logI("Applied desktop grid override: ${cols}x${rows}")
            res
        }

        // 2. Auto-scale FlymeDeviceProfile fixed cell height when numRows > 6 to prevent negative edgeMarginPx
        ctx.hookMethod(
            "com.meizu.flyme.launcher.deviceprofile.FlymeDeviceProfile",
            "getWorkspaceGridCellHeight",
        ) { chain ->
            val origHeight = chain.proceed() as? Int ?: return@hookMethod null
            if (!appliedHighRowGrid) {
                val rawGrid = ctx.getString(PrefsKeys.LAUNCHER_GRID_OVERRIDE)
                val targetRows = if (rawGrid.isNotEmpty()) parseGrid(rawGrid)?.second ?: 0 else 0
                if (targetRows <= 6) return@hookMethod origHeight
            }
            val flymeDp = chain.thisObject ?: return@hookMethod origHeight
            val parentDp = HookContext.getField<Any>(flymeDp, "mParentDeviceProfile") ?: return@hookMethod origHeight
            val inv = HookContext.getField<Any>(parentDp, "inv") ?: return@hookMethod origHeight
            val numRows = HookContext.getField<Int>(inv, "numRows") ?: return@hookMethod origHeight
            if (numRows <= 6) return@hookMethod origHeight

            val heightPx = HookContext.getField<Int>(parentDp, "heightPx") ?: return@hookMethod origHeight
            val insets = HookContext.getField<Rect>(parentDp, "mInsets")
            val topInset = insets?.top ?: 0
            val hotseatBottom = (HookContext.callMethod(flymeDp, "getHotseatMarginBottom") as? Int) ?: (insets?.bottom ?: 0)
            val indicatorHeight = HookContext.getField<Int>(parentDp, "iconPageIndicatorHeightPx") ?: 0
            val reservedPx = (heightPx * 0.14f).toInt()
            val available = (heightPx - topInset - hotseatBottom - indicatorHeight - reservedPx).coerceAtLeast(numRows * 80)
            val fitted = available / numRows
            min(origHeight, fitted)
        }
    }

    private fun parseGrid(raw: String): Pair<Int, Int>? {
        val parts = raw.lowercase().split("x")
        if (parts.size != 2) return null
        val cols = parts[0].toIntOrNull() ?: return null
        val rows = parts[1].toIntOrNull() ?: return null
        if (cols !in 3..8 || rows !in 4..10) return null
        return cols to rows
    }

    private fun hookHideApps(ctx: HookContext) {
        // 1. All-apps drawer & widget picker filter
        ctx.hookMethod(
            "com.android.launcher3.AppFilter",
            "shouldShowApp",
            ComponentName::class.java,
        ) { chain ->
            val cn = chain.getArg(0) as? ComponentName
            if (cn != null) {
                val hidden = ctx.getStringSet(PrefsKeys.LAUNCHER_HIDDEN_APPS)
                if (cn.packageName in hidden) {
                    return@hookMethod false
                }
            }
            chain.proceed()
        }

        // 2. Lossless workspace / folder / hotseat / desktop-widget filtering (skips DB row without deleting it)
        val loaderCursorClass = ctx.findClassOrNull("com.android.launcher3.model.LoaderCursor")
        if (loaderCursorClass != null) {
            ctx.hookMethod(
                "com.meizu.flyme.launcher.model.FlymeLoaderTask",
                "onInterceptProcessItem",
                loaderCursorClass,
            ) { chain ->
                val cursor = chain.getArg(0)
                if (cursor != null) {
                    val hidden = ctx.getStringSet(PrefsKeys.LAUNCHER_HIDDEN_APPS)
                    if (hidden.isNotEmpty()) {
                        val pkg = extractPackageFromCursor(cursor)
                        if (pkg != null && pkg in hidden) {
                            return@hookMethod true
                        }
                    }
                }
                chain.proceed()
            }
        }

        // 3. Prevent auto-readding hidden apps in drawerless mode / after app update
        ctx.hookMethod(
            "com.meizu.flyme.launcher.apiwrapper.utils.FlymeApiWrapper",
            "getIconIsHidden",
            ApplicationInfo::class.java,
        ) { chain ->
            val info = chain.getArg(0) as? ApplicationInfo
            if (info != null) {
                val hidden = ctx.getStringSet(PrefsKeys.LAUNCHER_HIDDEN_APPS)
                if (info.packageName in hidden) {
                    return@hookMethod true
                }
            }
            chain.proceed()
        }
    }

    private fun extractPackageFromCursor(cursor: Any): String? {
        val itemType = HookContext.getField<Int>(cursor, "itemType") ?: return null
        return when (itemType) {
            0, 1, 6 -> {
                val intent = HookContext.callMethod(cursor, "parseIntent") as? Intent
                intent?.component?.packageName ?: intent?.`package`
            }
            4, 5 -> {
                val provider = HookContext.callMethod(cursor, "getAppWidgetProvider") as? String
                provider?.let { ComponentName.unflattenFromString(it)?.packageName }
            }
            else -> null
        }
    }
}

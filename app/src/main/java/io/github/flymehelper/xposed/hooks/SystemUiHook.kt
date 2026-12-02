package io.github.flymehelper.xposed.hooks

import android.app.NotificationManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.telephony.SubscriptionManager
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class SystemUiHook : FeatureHook {
    override val name = "SystemUI"
    override val targetPackages = setOf("com.android.systemui")

    private val hookedBackCallbackClasses = ConcurrentHashMap.newKeySet<String>()
    private val hookedNotifContainerClasses = ConcurrentHashMap.newKeySet<String>()
    private val clockFormatState = ThreadLocal.withInitial { ClockFormatState() }
    private val noOpRunnable = Runnable {}

    @Volatile
    private var statusBarNotifAreaRef: WeakReference<View>? = null

    override fun onHook(ctx: HookContext) {
        hookStatusBarIcons(ctx)
        hookMobileSimIcons(ctx)
        hookNotificationIcons(ctx)
        hookClock(ctx)
        hookCarrierText(ctx)
        hookDeveloperWarning(ctx)
        hookChargeAnimation(ctx)
        hookEdgeBackVibration(ctx)
        hookBatteryPercent(ctx)
    }

    private fun hookStatusBarIcons(ctx: HookContext) {
        // 1. Central Android 16 StatusBarIconControllerImpl#setIconVisibility(String, boolean)
        ctx.hookMethod(
            "com.android.systemui.statusbar.phone.ui.StatusBarIconControllerImpl",
            "setIconVisibility",
            String::class.java,
            Boolean::class.javaPrimitiveType!!,
        ) { chain ->
            val slot = chain.getArg(0) as? String
            val visible = chain.getArg(1) as? Boolean ?: true
            if (visible && slot != null && shouldHideSlot(ctx, slot)) {
                chain.proceed(arrayOf<Any>(slot, false))
            } else {
                chain.proceed()
            }
        }

        // 2. Data saver explicit hook
        ctx.hookMethod(
            "com.android.systemui.statusbar.phone.PhoneStatusBarPolicy",
            "onDataSaverChanged",
            Boolean::class.javaPrimitiveType!!,
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.HIDE_ICON_TRAFFIC_SAVER)) {
                chain.proceed(arrayOf(false))
            } else {
                chain.proceed()
            }
        }

        // 3. StatusBarIconView#set(StatusBarIcon) for USB debugging & fallback description match
        val statusBarIconClass = ctx.findClassOrNull("com.android.internal.statusbar.StatusBarIcon")
        if (statusBarIconClass != null) {
            ctx.hookMethod(
                "com.android.systemui.statusbar.StatusBarIconView",
                "set",
                statusBarIconClass,
            ) { chain ->
                val hideUsb = ctx.getBoolean(PrefsKeys.HIDE_ICON_USB_DEBUG)
                val hideTraffic = ctx.getBoolean(PrefsKeys.HIDE_ICON_TRAFFIC_SAVER)
                val hideHotspot = ctx.getBoolean(PrefsKeys.HIDE_ICON_HOTSPOT)
                val hideVpn = ctx.getBoolean(PrefsKeys.HIDE_ICON_VPN)
                if (hideUsb || hideTraffic || hideHotspot || hideVpn) {
                    val icon = chain.getArg(0)
                    if (icon != null) {
                        val desc = HookContext.getField<CharSequence>(icon, "contentDescription")
                        if (!desc.isNullOrEmpty()) {
                            val hide = (hideUsb && desc.contains("USB", ignoreCase = true)) ||
                                (hideTraffic && desc.contains("流量")) ||
                                (hideHotspot && desc.contains("热点")) ||
                                (hideVpn && desc.contains("VPN", ignoreCase = true))
                            if (hide) {
                                HookContext.setField(icon, "visible", false)
                            }
                        }
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun shouldHideSlot(ctx: HookContext, slot: String): Boolean = when (slot) {
        "hotspot" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_HOTSPOT)
        "bluetooth" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_BLUETOOTH)
        "vpn" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_VPN)
        "data_saver" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_TRAFFIC_SAVER)
        "location" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_LOCATION)
        "wifi", "dual_wifi" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_WIFI)
        "battery" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_BATTERY)
        "clock" -> ctx.getBoolean(PrefsKeys.HIDE_ICON_CLOCK)
        else -> false
    }

    private fun hookMobileSimIcons(ctx: HookContext) {
        ctx.hookMethod(
            "com.android.systemui.statusbar.phone.ui.StatusBarIconControllerImpl",
            "setNewMobileIconSubIds",
            List::class.java,
        ) { chain ->
            val hideSim1 = ctx.getBoolean(PrefsKeys.HIDE_ICON_SIM1)
            val hideSim2 = ctx.getBoolean(PrefsKeys.HIDE_ICON_SIM2)
            if (!hideSim1 && !hideSim2) {
                return@hookMethod chain.proceed()
            }
            @Suppress("UNCHECKED_CAST")
            val rawList = chain.getArg(0) as? List<Int> ?: return@hookMethod chain.proceed()
            val filtered = ArrayList<Int>(rawList.size)
            for (subId in rawList) {
                val slotIndex = SubscriptionManager.getSlotIndex(subId)
                if (hideSim1 && slotIndex == 0) continue
                if (hideSim2 && slotIndex == 1) continue
                filtered.add(subId)
            }
            chain.proceed(arrayOf(filtered))
        }
    }

    private fun hookNotificationIcons(ctx: HookContext) {
        val fragClass = "com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment"
        ctx.hookMethod(fragClass, "initNotificationIconArea") { chain ->
            val res = chain.proceed()
            val area = HookContext.getField<View>(chain.thisObject, "mNotificationIconAreaInner")
            if (area != null) {
                statusBarNotifAreaRef = WeakReference(area)
                if (hookedNotifContainerClasses.add(area.javaClass.name)) {
                    ctx.hookMethod(
                        area.javaClass.name,
                        "setVisibility",
                        Int::class.javaPrimitiveType!!,
                    ) { visChain ->
                        if (visChain.thisObject === statusBarNotifAreaRef?.get() &&
                            ctx.getBoolean(PrefsKeys.HIDE_ICON_NOTIFICATION_APP)
                        ) {
                            visChain.proceed(arrayOf<Any>(View.GONE))
                        } else {
                            visChain.proceed()
                        }
                    }
                }
                if (ctx.getBoolean(PrefsKeys.HIDE_ICON_NOTIFICATION_APP)) {
                    area.visibility = View.GONE
                }
            }
            res
        }
        ctx.hookMethod(
            fragClass,
            "showNotificationIconArea",
            Boolean::class.javaPrimitiveType!!,
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.HIDE_ICON_NOTIFICATION_APP)) {
                val area = HookContext.getField<View>(chain.thisObject, "mNotificationIconAreaInner")
                area?.visibility = View.GONE
                return@hookMethod null
            }
            chain.proceed()
        }
    }

    private fun hookClock(ctx: HookContext) {
        val clockClass = "com.android.systemui.statusbar.policy.Clock"

        fun needsSecondTick(): Boolean {
            if (ctx.getBoolean(PrefsKeys.CLOCK_SHOW_SECONDS)) return true
            val custom = ctx.getString(PrefsKeys.CLOCK_CUSTOM_FORMAT)
            return custom.contains('s')
        }

        ctx.hookMethod(clockClass, "updateShowSeconds") { chain ->
            if (needsSecondTick()) {
                HookContext.setField(chain.thisObject, "mShowSeconds", true)
            }
            chain.proceed()
        }

        ctx.hookMethod(clockClass, "onAttachedToWindow") { chain ->
            val needSec = needsSecondTick()
            if (needSec) {
                HookContext.setField(chain.thisObject, "mShowSeconds", true)
            }
            val res = chain.proceed()
            if (needSec) {
                HookContext.callMethod(chain.thisObject, "updateShowSeconds")
            }
            res
        }

        ctx.hookMethod(clockClass, "getSmallTime") { chain ->
            val original = chain.proceed()
            val customFmt = ctx.getString(PrefsKeys.CLOCK_CUSTOM_FORMAT)
            val showSec = ctx.getBoolean(PrefsKeys.CLOCK_SHOW_SECONDS)
            val showWeek = ctx.getBoolean(PrefsKeys.CLOCK_SHOW_WEEK)
            val showChinese = ctx.getBoolean(PrefsKeys.CLOCK_SHOW_CHINESE_PERIOD)
            val showAmPm = ctx.getBoolean(PrefsKeys.CLOCK_SHOW_AM_PM)
            val useEnglish = ctx.getBoolean(PrefsKeys.CLOCK_USE_ENGLISH)

            if (customFmt.isEmpty() && !showSec && !showWeek && !showChinese && !showAmPm && !useEnglish) {
                return@hookMethod original
            }

            val state = clockFormatState.get()!!
            val cal = state.syncNow(System.currentTimeMillis())
            val locale = if (useEnglish) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE

            if (customFmt.isNotEmpty()) {
                return@hookMethod runCatching {
                    state.format(customFmt, locale)
                }.getOrDefault(original)
            }

            val view = chain.thisObject as? TextView ?: return@hookMethod original
            val is24 = DateFormat.is24HourFormat(view.context)
            val sysShowSeconds = HookContext.getField<Boolean>(chain.thisObject, "mShowSeconds") == true
            val withSec = showSec || sysShowSeconds
            val pattern = when {
                is24 && withSec && showWeek -> "HH:mm:ss EE"
                is24 && withSec -> "HH:mm:ss"
                is24 && showWeek -> "HH:mm EE"
                is24 -> "HH:mm"
                withSec && showWeek -> "hh:mm:ss EE"
                withSec -> "hh:mm:ss"
                showWeek -> "hh:mm EE"
                else -> "hh:mm"
            }

            var formatted = state.format(pattern, locale)
            if (showChinese || showAmPm) {
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                if (showChinese) {
                    formatted = "${resolveChinesePeriod(hour)} $formatted"
                }
                if (showAmPm) {
                    val amPm = if (hour < 12) "AM" else "PM"
                    formatted = "$amPm $formatted"
                }
            }
            formatted
        }
    }

    private fun resolveChinesePeriod(hour: Int): String = when (hour) {
        in 0..4 -> "深夜"
        in 5..8 -> "清晨"
        in 9..10 -> "上午"
        in 11..12 -> "中午"
        in 13..16 -> "下午"
        in 17..18 -> "傍晚"
        else -> "晚上"
    }

    private class ClockFormatState {
        val date = Date()
        val calendar: Calendar = Calendar.getInstance()
        var timeZoneId: String = calendar.timeZone.id
        var timeZoneOffset: Int = calendar.timeZone.getOffset(System.currentTimeMillis())
        var lastPattern: String? = null
        var lastLocale: Locale? = null
        var lastFormat: SimpleDateFormat? = null

        fun syncNow(nowMs: Long): Calendar {
            date.time = nowMs
            val tz = TimeZone.getDefault()
            val offset = tz.getOffset(nowMs)
            if (tz.id != timeZoneId || offset != timeZoneOffset) {
                timeZoneId = tz.id
                timeZoneOffset = offset
                calendar.timeZone = tz
                lastFormat?.timeZone = tz
            }
            calendar.timeInMillis = nowMs
            return calendar
        }

        fun format(pattern: String, locale: Locale): String {
            val cached = lastFormat
            if (cached != null && pattern == lastPattern && locale == lastLocale) {
                return cached.format(date)
            }
            val sdf = SimpleDateFormat(pattern, locale).apply {
                timeZone = calendar.timeZone
            }
            lastPattern = pattern
            lastLocale = locale
            lastFormat = sdf
            return sdf.format(date)
        }
    }

    private fun hookCarrierText(ctx: HookContext) {
        ctx.hookAllConstructors("com.android.keyguard.CarrierTextManager\$CarrierTextCallbackInfo") { chain ->
            val custom = ctx.getString(PrefsKeys.CUSTOM_CARRIER_NAME)
            if (custom.isNotEmpty() && chain.args.isNotEmpty()) {
                val newArgs = chain.args.toTypedArray()
                newArgs[0] = custom
                chain.proceed(newArgs)
            } else {
                chain.proceed()
            }
        }
    }

    private fun hookDeveloperWarning(ctx: HookContext) {
        ctx.hookMethod(
            "com.flyme.developer.DeveloperSettingsController",
            "updateDeveloperNotification",
        ) { chain ->
            if (ctx.getBoolean(PrefsKeys.HIDE_DEVELOPER_WARNING)) {
                val nm = HookContext.getField<NotificationManager>(chain.thisObject, "mNotificationManager")
                runCatching { nm?.cancel(2147483646) }
                return@hookMethod null
            }
            chain.proceed()
        }
    }

    private fun hookChargeAnimation(ctx: HookContext) {
        val chargeClass = "com.flyme.keyguard.charging.ChargeAnimationController"
        for (methodName in listOf("loadCharingView", "startWireAnimation", "forcePlayAnimation")) {
            ctx.hookAllMethods(chargeClass, methodName) { chain ->
                if (ctx.getBoolean(PrefsKeys.DISABLE_CHARGE_ANIMATION)) null else chain.proceed()
            }
        }
        ctx.hookAllConstructors(chargeClass) { chain ->
            val res = chain.proceed()
            if (ctx.getBoolean(PrefsKeys.DISABLE_CHARGE_ANIMATION)) {
                HookContext.setField(chain.thisObject, "mStartAnimation", noOpRunnable)
            }
            res
        }
    }

    private fun hookEdgeBackVibration(ctx: HookContext) {
        fun attachTriggerBackHook(callbackClass: Class<*>) {
            if (!hookedBackCallbackClasses.add(callbackClass.name)) return
            ctx.hookAllMethods(callbackClass, "triggerBack") { chain ->
                val rawMs = ctx.getString(PrefsKeys.BACK_GESTURE_VIBRATE_MS)
                val duration = rawMs.toLongOrNull()
                if (duration != null && duration in 1L..200L) {
                    val outer = HookContext.getField<Any>(chain.thisObject, "this\$0")
                    val intercepted = outer?.let { HookContext.getField<Boolean>(it, "mInterceptBack") } ?: false
                    if (!intercepted) {
                        if (outer != null) {
                            HookContext.setField(outer, "mEdgeBackVibrateFeedBack", false)
                        }
                        val vibrator = outer?.let { HookContext.getField<Vibrator>(it, "mVibrator") }
                        vibrator?.vibrate(
                            VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE),
                        )
                    }
                }
                chain.proceed()
            }
        }

        ctx.hookAllConstructors("com.android.systemui.navigationbar.gestural.EdgeBackGestureHandler") { chain ->
            val res = chain.proceed()
            val callback = HookContext.getField<Any>(chain.thisObject, "mBackCallback")
            if (callback != null) {
                attachTriggerBackHook(callback.javaClass)
            }
            res
        }
    }

    private fun hookBatteryPercent(ctx: HookContext) {
        ctx.hookMethod(
            "com.flyme.statusbar.battery.FlymeBatteryMeterView",
            "initBattery",
        ) { chain ->
            val res = chain.proceed()
            if (ctx.getBoolean(PrefsKeys.BATTERY_PERCENT_SIMPLE)) {
                HookContext.setField(chain.thisObject, "mBatteryFormatString", "%d%%")
            }
            res
        }
    }
}

package io.github.flymehelper.config

object PrefsKeys {
    const val PREF_GROUP = "flyme_helper_config"

    // --- Recommended Xposed Scope ---
    val RECOMMENDED_SCOPES = listOf(
        "com.android.systemui",
        "com.android.packageinstaller",
        "com.meizu.flyme.launcher",
        "com.meizu.flyme.update",
        "com.meizu.flyme.weather",
        "com.android.browser",
        "com.meizu.customizecenter",
    )

    // --- SystemUI: Status bar icons (only items without native Flyme 12.7 switches) ---
    const val HIDE_ICON_BLUETOOTH = "hide_icon_bluetooth"
    const val HIDE_ICON_HOTSPOT = "hide_icon_hotspot"
    const val HIDE_ICON_TRAFFIC_SAVER = "hide_icon_save"
    const val HIDE_ICON_USB_DEBUG = "hide_icon_debug"
    const val HIDE_ICON_WIFI = "hide_status_bar_wifi_icon"
    const val HIDE_ICON_VPN = "hide_status_bar_vpn_icon"
    const val HIDE_ICON_LOCATION = "hide_status_bar_location_icon"
    const val HIDE_ICON_CLOCK = "hide_status_bar_clock_icon"
    const val HIDE_ICON_BATTERY = "hide_status_bar_battery_icon"
    const val HIDE_ICON_NOTIFICATION_APP = "hide_status_bar_app_icon"
    const val HIDE_ICON_SIM1 = "hide_status_bar_sim1_icon"
    const val HIDE_ICON_SIM2 = "hide_status_bar_sim2_icon"
    const val BATTERY_PERCENT_SIMPLE = "show_icon_battery_percentage"

    // --- SystemUI: Clock & Carrier ---
    const val CLOCK_SHOW_SECONDS = "show_status_bar_time_second_icon"
    const val CLOCK_SHOW_WEEK = "hide_status_bar_time_week_icon"
    const val CLOCK_SHOW_CHINESE_PERIOD = "hide_status_bar_time_chinese_icon"
    const val CLOCK_SHOW_AM_PM = "show_status_bar_time_am_pm"
    const val CLOCK_USE_ENGLISH = "hide_status_bar_time_eng_icon"
    const val CLOCK_CUSTOM_FORMAT = "status_bar_custom_time"
    const val CUSTOM_CARRIER_NAME = "status_bar_custom_carrier_name"

    // --- SystemUI: System Prompts & Interactions ---
    const val DISABLE_CHARGE_ANIMATION = "disable_charge_animation"
    const val HIDE_DEVELOPER_WARNING = "hideDepWarn"
    const val BACK_GESTURE_VIBRATE_MS = "enable_back_vibrator_value"

    // --- Launcher ---
    const val LAUNCHER_HIDE_ICON_LABEL = "hide_icon_label"
    const val LAUNCHER_GRID_OVERRIDE = "launcher_grid_override" // "", "4x5", "5x5", "5x6", "6x5"
    const val LAUNCHER_HIDDEN_APPS = "hide_app_list" // StringSet of package names

    // --- System Enhance & Installer ---
    const val ENABLE_NATIVE_INSTALLER = "enableCTS"
    const val BLOCK_SYSTEM_UPDATE = "block_system_update"
    const val CAPTURE_UPDATE_URL = "capture_update_url"

    // --- AdBlock ---
    const val ENABLE_GLOBAL_AD_BLOCK = "EnableBlockAD"
    const val ENABLE_WEATHER_AD_BLOCK = "enable_weather_ad_block"
    const val ENABLE_BROWSER_AD_BLOCK = "enable_browser_ad_block"

    // --- Theme Center (Ad-free UI only) ---
    const val ENABLE_THEME_CENTER_AD_BLOCK = "enable_theme_center_ad_block"

    // --- App Settings ---
    const val HIDE_MODULE_LAUNCHER_ICON = "hide_module_launcher_icon"
}

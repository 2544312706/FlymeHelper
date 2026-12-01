package io.github.flymehelper

import android.app.Application
import android.content.SharedPreferences
import io.github.flymehelper.config.PrefsKeys
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FlymeHelperApp : Application(), XposedServiceHelper.OnServiceListener {

    companion object {
        private val _xposedService = MutableStateFlow<XposedService?>(null)
        val xposedService: StateFlow<XposedService?> = _xposedService.asStateFlow()

        @Volatile
        private var localFallbackPrefs: SharedPreferences? = null

        fun getActivePreferences(): SharedPreferences? {
            val service = _xposedService.value
            if (service != null) {
                return runCatching {
                    service.getRemotePreferences(PrefsKeys.PREF_GROUP)
                }.getOrNull() ?: localFallbackPrefs
            }
            return localFallbackPrefs
        }
    }

    override fun onCreate() {
        super.onCreate()
        localFallbackPrefs = getSharedPreferences(PrefsKeys.PREF_GROUP, MODE_PRIVATE)
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        _xposedService.value = service
    }

    override fun onServiceDied(service: XposedService) {
        if (_xposedService.value === service) {
            _xposedService.value = null
        }
    }
}

package com.anandu.windsor.auto

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Entry point for Android Auto. The car screen shows the car's status and a map of fast chargers
 * near it; it sends no commands, because commands need a fingerprint and you are in the car anyway.
 */
class WindsorCarAppService : CarAppService() {
    /**
     * Only Google's own Android Auto host (and the desktop test head unit) may bind to this
     * service. A debuggable build accepts any host, to make testing easy.
     */
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = WindsorSession()
}

class WindsorSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = StatusScreen(carContext)
}

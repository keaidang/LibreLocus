package io.github.keaidang.librelocus.service

import android.content.Context
import android.content.Intent
import io.github.keaidang.librelocus.data.repository.SpoofingServiceController

class SpoofingServiceControllerImpl : SpoofingServiceController {
    override val isRunning: Boolean
        get() = SpoofingService.isRunning

    override fun startForeground(context: Context, lat: Double, lng: Double) {
        try {
            context.startForegroundService(
                Intent(context, SpoofingService::class.java).apply {
                    action = SpoofingService.ACTION_START
                    putExtra(SpoofingService.EXTRA_LAT, lat)
                    putExtra(SpoofingService.EXTRA_LNG, lng)
                }
            )
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    override fun stop(context: Context) {
        try {
            context.stopService(Intent(context, SpoofingService::class.java))
        } catch (_: Throwable) {
        }
    }

    override val isFloatingJoystickShowing: Boolean
        get() = FloatingJoystickService.isShowing

    override fun setFloatingJoystickVisible(context: Context, visible: Boolean) {
        val intent = Intent(context, FloatingJoystickService::class.java)
        if (visible) context.startService(intent) else context.stopService(intent)
    }
}

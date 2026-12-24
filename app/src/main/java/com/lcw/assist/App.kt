package com.lcw.assist

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.lcw.assist.net.pinnedHttp
import com.lcw.assist.service.CaptureService
import com.lcw.assist.session.AssistLink
import com.lcw.assist.session.Session
import com.lcw.assist.update.ServerUpdateSource
import com.lcw.assist.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    internal val updates by lazy {
        UpdateManager(this, ServerUpdateSource(),
            hasConsent = { AssistLink.prefs.agreed },
            idle = { AssistLink.session == Session.IDLE && !CaptureService.active })
    }

    fun withdrawConsent() {
        AssistLink.withdrawConsent()
        updates.stopForPrivacy()
    }

    override fun onCreate() {
        super.onCreate()
        app = this
        AssistLink.setup(this)
        // 只预热本地证书与连接池，首次请求仍需用户同意。
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { pinnedHttp } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CH_LINK,
                    getString(R.string.link_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = getString(R.string.link_channel_desc)
                    enableVibration(true)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CH_STATUS,
                    getString(R.string.status_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.status_channel_desc)
                    setShowBadge(false)
                }
            )
        }
    }

    companion object {
        const val CH_LINK = "assist_link"
        const val CH_STATUS = "assist_status"
        lateinit var app: App
            private set
    }
}

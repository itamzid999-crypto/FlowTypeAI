package com.flowtype.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.flowtype.ai.ai.AiCleanupEngine
import com.flowtype.ai.data.local.PreferencesRepository

class FlowTypeApp : Application() {

    lateinit var preferencesRepository: PreferencesRepository
        private set

    lateinit var aiCleanupEngine: AiCleanupEngine
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PreferencesRepository(this)
        aiCleanupEngine = AiCleanupEngine()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                OVERLAY_CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val OVERLAY_CHANNEL_ID = "flowtype_overlay_channel"
    }
}

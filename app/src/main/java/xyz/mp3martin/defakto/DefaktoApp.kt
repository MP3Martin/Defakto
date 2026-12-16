package xyz.mp3martin.defakto

import android.app.Application
import xyz.mp3martin.defakto.work.NotificationChannels

class DefaktoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
    }
}

package com.chipsandmayo.midnightpositions

import android.app.Application
import com.chipsandmayo.midnightpositions.capture.AlarmScheduler
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.PositionRepository
import org.osmdroid.config.Configuration

class MidnightApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        PositionRepository.init(this)
        Configuration.getInstance().apply {
            load(this@MidnightApp, getSharedPreferences("osmdroid", MODE_PRIVATE))
            // identifies the app to the map tile server, as its usage policy requires
            userAgentValue = "MidnightPositions/${BuildConfig.VERSION_NAME} (+https://github.com/chipsandmayo/MidnightPositions)"
        }
        AlarmScheduler.scheduleNext(this)
    }
}

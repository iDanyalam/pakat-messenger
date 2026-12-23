package com.pakat.messenger

import android.app.Application
import com.pakat.messenger.data.Graph
import com.pakat.messenger.sms.Notifier
import com.pakat.messenger.ui.UiSettings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        UiSettings.init(this)
        Notifier.ensureChannels(this)
    }
}

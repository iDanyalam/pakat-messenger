package com.smsfirewall

import android.app.Application
import com.smsfirewall.data.Graph
import com.smsfirewall.sms.Notifier
import com.smsfirewall.ui.UiSettings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        UiSettings.init(this)
        Notifier.ensureChannels(this)
    }
}

package com.reading.platform.app

import android.app.Application
import com.reading.platform.app.data.Session

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
        if (BuildConfig.DEBUG) {
            android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        }
    }
}

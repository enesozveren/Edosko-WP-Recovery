package com.edosko.wp

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.edosko.wp.util.LocaleHelper

class EdoskoWpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LocaleHelper.applyStoredLocale(this)
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
    }
}

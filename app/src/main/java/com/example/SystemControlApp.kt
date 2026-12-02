package com.example

import android.app.Application
import com.example.data.AppRepository
import com.example.data.SettingsDataStore
import com.example.data.SystemRepository
import com.example.shizuku.ShizukuManager

class SystemControlApp : Application() {

    lateinit var settingsDataStore: SettingsDataStore
        private set
    lateinit var systemRepository: SystemRepository
        private set
    lateinit var appRepository: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        ShizukuManager.init()
        settingsDataStore = SettingsDataStore(this)
        systemRepository = SystemRepository(this)
        appRepository = AppRepository(this, settingsDataStore)
    }
}

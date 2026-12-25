package com.audiobook.player

import android.app.Application
import com.audiobook.player.di.AppContainer

class AudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

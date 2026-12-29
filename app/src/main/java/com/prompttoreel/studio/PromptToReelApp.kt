package com.prompttoreel.studio

import android.app.Application
import com.prompttoreel.studio.di.AppContainer

class PromptToReelApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

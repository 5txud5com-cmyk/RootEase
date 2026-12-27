package io.rootease

import android.app.Application
import android.util.Log
import com.topjohnwu.superuser.Shell
import io.rootease.di.AppContainer

class RootEaseApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        // Инициализируем libsu 6.x в смешанном режиме (root при наличии, без падения без root)
        Shell.enableVerboseLogging = true
        Log.i("RootEaseStartup", "Application started; initializing libsu")
        Shell.enableLegacyStderrRedirection = true
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setTimeout(15)
        )

        container = AppContainer(this)
        Log.i("RootEaseStartup", "Starting root authorization")
        container.bootstrapAsync()
    }
}

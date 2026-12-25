package io.rootease

import android.app.Application
import com.topjohnwu.superuser.Shell
import io.rootease.di.AppContainer

class RootEaseApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()

        // Инициализируем libsu в смешанном режиме (root при наличии, без падения без root)
        Shell.enableVerboseLogging = BuildConfig.DEBUG
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_REDIRECT_STDERR)
                .setTimeout(15)
        )

        container = AppContainer(this)
        container.bootstrapAsync()
    }
}

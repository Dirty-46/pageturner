package app.pageturner

import android.app.Application

/** Läuft beim Start der App, noch vor jeder Activity oder jedem Dienst. */
class PageTurnerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
    }
}

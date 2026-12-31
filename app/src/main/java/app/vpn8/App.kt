package app.vpn8

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // TV 8.10 ran Aether 2.8.8 in files/aether: hand that account to 2.8.8, so 2.5.0 starts clean.
        val once = getSharedPreferences("migrate", MODE_PRIVATE)
        if (!once.getBoolean("aether288_dir", false)) {
            val old = java.io.File(filesDir, "aether")
            val new = java.io.File(filesDir, "aether288")
            if (old.exists() && !new.exists()) old.renameTo(new)
            once.edit().putBoolean("aether288_dir", true).apply()
        }
        SettingsStore.init(this)
        // A fresh process means the VPN is off: make the widget and the icon shortcut say so.
        VpnWidget.refresh(this)
        VpnShortcuts.update(this)
    }
}

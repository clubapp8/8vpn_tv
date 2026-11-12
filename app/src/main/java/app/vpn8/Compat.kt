package app.vpn8

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.SystemClock
import java.util.concurrent.TimeUnit

/**
 * Helpers that let one code base run from Android 5.0 (API 21) up to the newest release.
 * Every call that needs a newer API than 21 is wrapped here, so the rest of the app stays clean.
 */
object Compat {
    // ---------------------------------------------------------------- network

    /** True when the phone has a usable network (ConnectivityManager.activeNetwork needs API 23). */
    @Suppress("DEPRECATION")
    fun hasNetwork(cm: ConnectivityManager): Boolean =
        if (Build.VERSION.SDK_INT >= 23) cm.activeNetwork != null else cm.activeNetworkInfo?.isConnected == true

    /** The default network, or null when it cannot be told (API < 23). */
    fun activeNetwork(cm: ConnectivityManager): Network? =
        if (Build.VERSION.SDK_INT >= 23) cm.activeNetwork else null

    /**
     * registerDefaultNetworkCallback needs API 24. Older systems get a request for every real
     * (non-VPN) network that has Internet, and [isDefault] filters the callbacks down to the active one.
     */
    fun registerDefault(cm: ConnectivityManager, cb: ConnectivityManager.NetworkCallback) {
        if (Build.VERSION.SDK_INT >= 24) {
            cm.registerDefaultNetworkCallback(cb)
        } else {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(req, cb)
        }
    }

    /** On API >= 24 every callback of registerDefault is already about the default network. */
    @Suppress("DEPRECATION")
    fun isDefault(cm: ConnectivityManager, network: Network): Boolean {
        if (Build.VERSION.SDK_INT >= 24) return true
        val active = cm.activeNetworkInfo ?: return false
        val n = cm.getNetworkInfo(network) ?: return false
        return active.type == n.type
    }

    // ---------------------------------------------------------------- Process (Java 8 methods need API 26)

    fun isAlive(p: Process): Boolean {
        if (Build.VERSION.SDK_INT >= 26) return p.isAlive
        return try { p.exitValue(); false } catch (_: IllegalThreadStateException) { true }
    }

    /** Waits up to [ms] for the process to exit. True = it exited. */
    fun waitFor(p: Process, ms: Long): Boolean {
        if (Build.VERSION.SDK_INT >= 26) return p.waitFor(ms, TimeUnit.MILLISECONDS)
        val end = SystemClock.elapsedRealtime() + ms
        while (isAlive(p)) {
            if (SystemClock.elapsedRealtime() >= end) return false
            Thread.sleep(50)
        }
        return true
    }

    /** destroyForcibly needs API 26; on older systems destroy() already sends SIGKILL. */
    fun kill(p: Process) {
        if (Build.VERSION.SDK_INT >= 26) p.destroyForcibly() else p.destroy()
    }

    // ---------------------------------------------------------------- misc

    /** PendingIntent.FLAG_IMMUTABLE exists from API 23. */
    val immutableFlag: Int get() = if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0

    /** Doze / battery-optimization whitelist only exists from API 23; before that nothing restricts the app. */
    fun ignoresBatteryOptimizations(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 23) return true
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }
}

/** Android TV / leanback detection. The TV build always counts as TV; other builds check the device. */
object Tv {
    fun isTv(ctx: Context): Boolean {
        if (BuildConfig.TV) return true
        val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
        return ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
}

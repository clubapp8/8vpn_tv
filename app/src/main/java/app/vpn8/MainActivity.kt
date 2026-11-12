package app.vpn8

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(LocaleHelper.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val s by SettingsStore.flow.collectAsStateWithLifecycle()
            val dark = isDark(s)
            DisposableEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(transparent, transparent) { dark },
                    navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { dark }
                )
                onDispose { }
            }
            AppTheme(s, dark) { Root(onLanguageChanged = { recreate() }) }
        }
    }
}

@Composable
private fun Root(onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    val tv = remember { Tv.isTv(ctx) }
    var screen by rememberSaveable { mutableIntStateOf(HOME) }
    // Where the Logs screen returns to: Settings when it was opened from there, otherwise Home.
    var logsBack by rememberSaveable { mutableIntStateOf(HOME) }

    // Google Play: prominent in-app disclosure + affirmative consent before the VPN is ever used.
    val consentPrefs = remember { ctx.getSharedPreferences("consent", Context.MODE_PRIVATE) }
    var needConsent by remember { mutableStateOf(BuildConfig.TV && !consentPrefs.getBoolean("vpn_disclosure", false)) }
    if (needConsent) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.disclosure_title)) },
            text = { Text(stringResource(R.string.disclosure_text)) },
            confirmButton = {
                TextButton(onClick = {
                    consentPrefs.edit().putBoolean("vpn_disclosure", true).apply()
                    needConsent = false
                }) { Text(stringResource(R.string.disclosure_accept)) }
            },
            dismissButton = {
                TextButton(onClick = { (ctx as? android.app.Activity)?.finish() }) { Text(stringResource(R.string.disclosure_decline)) }
            }
        )
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = screen != HOME) {
        screen = if (screen == SPLIT || screen == ABOUT) SETTINGS else if (screen == LOGS) logsBack else HOME
    }

    val glow = LocalExtra.current.a
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(glow.copy(alpha = 0.10f), Color.Transparent), endY = 900f)
            )
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(if (tv) Modifier.widthIn(max = 760.dp).fillMaxSize().padding(vertical = 14.dp) else Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = screen,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                label = "nav"
            ) { sc ->
                when (sc) {
                    HOME -> HomeScreen(openSettings = { screen = SETTINGS }, openLogs = { logsBack = HOME; screen = LOGS })
                    SETTINGS -> SettingsScreen(
                        back = { screen = HOME }, openLogs = { logsBack = SETTINGS; screen = LOGS }, openAbout = { screen = ABOUT },
                        openSplit = { screen = SPLIT }, onLanguageChanged = onLanguageChanged
                    )
                    LOGS -> LogsScreen(back = { screen = logsBack })
                    ABOUT -> AboutScreen(back = { screen = SETTINGS })
                    SPLIT -> SplitScreen(back = { screen = SETTINGS })
                }
            }
            }
            }
        }
    }
}

private const val HOME = 0
private const val SETTINGS = 1
private const val LOGS = 2
private const val ABOUT = 3
private const val SPLIT = 4

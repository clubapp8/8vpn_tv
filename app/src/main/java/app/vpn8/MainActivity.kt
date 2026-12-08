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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
            val tv = remember { isTelevision(this@MainActivity) }
            val d = LocalDensity.current
            // TV is read from the couch: text a little larger, everything else keeps its size.
            val density = if (tv) Density(d.density, d.fontScale * 1.15f) else d
            CompositionLocalProvider(LocalIsTv provides tv, LocalDensity provides density) {
                AppTheme(s, dark) { Root(onLanguageChanged = { recreate() }) }
            }
        }
    }
}

@Composable
private fun Root(onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    var screen by rememberSaveable { mutableIntStateOf(HOME) }
    // Where the Logs screen returns to: Settings when it was opened from there, otherwise Home.
    var logsBack by rememberSaveable { mutableIntStateOf(HOME) }
    // Where the Firefox account screen returns to: Settings when it was opened from there, otherwise Home.
    var fxBack by rememberSaveable { mutableIntStateOf(HOME) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = screen != HOME) {
        screen = if (screen == SPLIT || screen == ABOUT) SETTINGS else if (screen == LOGS) logsBack else if (screen == FXACCOUNT) fxBack else HOME
    }

    val glow = LocalExtra.current.a
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(glow.copy(alpha = 0.10f), Color.Transparent), endY = 900f)
            )
        ) {
            val tv = LocalIsTv.current
            // TV: keep clear of the screen edges (overscan). Home is two panes and uses the full width;
            // the other pages are lists, so they are centred in a column instead of stretched over 16:9.
            val frame = if (tv) Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 16.dp) else Modifier.fillMaxSize()
            Box(frame, contentAlignment = Alignment.TopCenter) {
            AnimatedContent(
                targetState = screen,
                modifier = if (tv && screen != HOME) Modifier.fillMaxHeight().widthIn(max = 720.dp) else Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                label = "nav"
            ) { sc ->
                when (sc) {
                    HOME -> HomeScreen(
                        openSettings = { screen = SETTINGS }, openLogs = { logsBack = HOME; screen = LOGS },
                        openFxAccount = { fxBack = HOME; screen = FXACCOUNT }
                    )
                    SETTINGS -> SettingsScreen(
                        back = { screen = HOME }, openLogs = { logsBack = SETTINGS; screen = LOGS }, openAbout = { screen = ABOUT },
                        openSplit = { screen = SPLIT }, openFxAccount = { fxBack = SETTINGS; screen = FXACCOUNT },
                        onLanguageChanged = onLanguageChanged
                    )
                    LOGS -> LogsScreen(back = { screen = logsBack })
                    ABOUT -> AboutScreen(back = { screen = SETTINGS })
                    SPLIT -> SplitScreen(back = { screen = SETTINGS })
                    FXACCOUNT -> FxAccountScreen(back = { screen = fxBack })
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
private const val FXACCOUNT = 5

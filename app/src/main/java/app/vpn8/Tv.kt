package app.vpn8

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme

/**
 * True on Android TV / Google TV boxes. The same universal APK runs on phones and TVs:
 * this flag only switches the layout (two panes, bigger text) and the D-pad focus highlight.
 */
fun isTelevision(ctx: Context): Boolean {
    val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    val pm = ctx.packageManager
    return pm.hasSystemFeature("android.software.leanback") || pm.hasSystemFeature("android.hardware.type.television")
}

val LocalIsTv = staticCompositionLocalOf { false }

/**
 * Visible D-pad focus: a bright ring (no zoom: parents clip, so a zoom would be cut off) around the focused item.
 * Must be placed BEFORE `.clickable(...)` in the modifier chain so it sees that node's focus.
 * Touch input never shows it, so phones look exactly as before.
 */
fun Modifier.tvFocus(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ring = MaterialTheme.colorScheme.primary
    this
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(3.dp, ring, shape) else Modifier)
}

/** Opens a link, and does nothing (instead of crashing) when the TV has no browser installed. */
fun UriHandler.openSafe(url: String) {
    runCatching { openUri(url) }
}

/** Fixed small text sizes grow by 3sp on TV (on top of the 1.15 font scale) so they read from the couch. */
@Composable
fun tvSize(sp: Int): TextUnit = if (LocalIsTv.current) (sp + 3).sp else sp.sp

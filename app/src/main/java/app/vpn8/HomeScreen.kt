@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.vpn8

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun up(f: (Settings) -> Settings) = SettingsStore.update(f)


private fun fmtRate(b: Long): String = when {
    b < 0 -> "—"
    b >= 1_048_576 -> String.format(Locale.US, "%.1f MB/s", b / 1_048_576.0)
    b >= 1024 -> String.format(Locale.US, "%.0f KB/s", b / 1024.0)
    else -> "$b B/s"
}

@Composable
fun HomeScreen(openSettings: () -> Unit, openLogs: () -> Unit, openFxAccount: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val s by SettingsStore.flow.collectAsStateWithLifecycle()
    val st by Engine.status.collectAsStateWithLifecycle()
    val ping by Engine.pingMs.collectAsStateWithLifecycle()
    val rx by Engine.rxBps.collectAsStateWithLifecycle()
    val tx by Engine.txBps.collectAsStateWithLifecycle()
    val exit by Engine.exitInfo.collectAsStateWithLifecycle()
    val exitCc by Engine.exitCountry.collectAsStateWithLifecycle()
    val speed by Engine.speedBps.collectAsStateWithLifecycle()
    val logs by Engine.logs.collectAsStateWithLifecycle()

    val idle = st.phase == Phase.IDLE
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    val fxHas by Fx.hasAccount.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { Fx.refresh(ctx) }

    // The result goes into the Ping box of the stats card above; no separate text next to the button.
    fun runPing() {
        if (testing || st.phase != Phase.CONNECTED) return
        testing = true
        val port = ArgBuilder.exitPort(s)
        scope.launch {
            val ms: Long? = withContext(Dispatchers.IO) {
                Socks.httpGet(port, "cp.cloudflare.com", "/generate_204", 8000)?.first
            }
            if (ms != null) Engine.pingMs.value = ms.toInt()
            testing = false
        }
    }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) TunnelService.start(ctx)
    }

    fun toggle() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (idle && s.route.usesFirefox && !fxHas) {
            // Firefox VPN needs a Firefox Account: send the person to sign in or create one.
            openFxAccount()
        } else if (idle) {
            val i = if (s.vpnMode) VpnService.prepare(ctx) else null
            if (i != null) {
                // Some TV firmwares ship without the system VPN permission dialog.
                try { vpnLauncher.launch(i) } catch (e: ActivityNotFoundException) {
                    Toast.makeText(ctx, R.string.tv_no_vpn_dialog, Toast.LENGTH_LONG).show()
                }
            } else TunnelService.start(ctx)
        } else if (st.phase != Phase.STOPPING) {
            TunnelService.stop(ctx)
        }
    }

    val c = MaterialTheme.colorScheme
    val x = LocalExtra.current
    val title = when (st.phase) {
        Phase.IDLE -> R.string.disconnected
        Phase.CONNECTING -> R.string.connecting
        Phase.CONNECTED -> R.string.connected
        Phase.RECONNECTING -> R.string.reconnecting
        Phase.STOPPING -> R.string.stopping
    }
    val statusColor = when (st.phase) {
        Phase.CONNECTED -> x.a
        Phase.IDLE -> c.onSurfaceVariant
        else -> x.busy
    }
    val live = st.phase == Phase.CONNECTED

    var panelOpen by remember { mutableStateOf(false) }
    // Connected: the core tabs are locked, but the Firefox tab still opens the account button.
    var fxPeek by remember { mutableStateOf(false) }
    LaunchedEffect(idle) { if (idle) fxPeek = false }
    val panelShown = panelOpen && idle

    val tv = LocalIsTv.current
    val connectFocus = remember { FocusRequester() }
    // TV: the remote has no pointer, so the big connect button takes focus right away.
    if (tv) LaunchedEffect(Unit) { runCatching { connectFocus.requestFocus() } }

    // Custom SNI on the home screen: an on/off switch (off = Auto, the default; on = Custom only),
    // with the name box right under it while it is on.
    val showSni = s.route.family == Family.AETHER && (s.protocol == Protocol.MASQUE || s.protocol == Protocol.GOOL || s.protocol == Protocol.MIM)

    val topBar: @Composable () -> Unit = {
        // ---- Top bar
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoMark(36.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.app_name), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            // Sends the app to the background (the VPN keeps running) so the TV home screen comes up.
            IconBtn(Ico.HOME, { (ctx as? Activity)?.moveTaskToBack(true) })
            Spacer(Modifier.width(8.dp))
            IconBtn(Ico.LOGS, openLogs)
            Spacer(Modifier.width(8.dp))
            IconBtn(Ico.SETTINGS, openSettings)
        }

    }
    val hero: @Composable () -> Unit = {
        // ---- Hero: connect button + status
        Spacer(Modifier.height(8.dp))
        ConnectButton(st.phase, ::toggle, if (tv) 130.dp else 158.dp, Modifier.focusRequester(connectFocus))
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(statusColor.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = statusColor)
            // Country flag of the exit IP, shown next to "Connected" (like the Windows app).
            val flagCc = if (live) exitCc else null
            if (flagCc != null) {
                Spacer(Modifier.width(8.dp))
                CountryFlag(flagCc)
            }
        }
        Spacer(Modifier.height(8.dp))
        val showAttempt = st.phase == Phase.RECONNECTING || (st.phase == Phase.CONNECTING && st.attempt > 1)
        if (showAttempt) {
            Text(stringResource(R.string.attempt_of, st.attempt, s.tries()), style = MaterialTheme.typography.bodySmall, color = x.busy)
        } else if (idle && st.error != null) {
            Text(st.error!!, style = MaterialTheme.typography.bodySmall, color = c.error, textAlign = TextAlign.Center)
        } else if (idle) {
            Text(stringResource(if (tv) R.string.tv_press_to_connect else R.string.tap_to_connect), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        } else if (live) {
            Text(
                s.activeLabel() + (exit?.let { "  ·  $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center
            )
        }
        val fxQuota by Engine.fxQuota.collectAsStateWithLifecycle()
        if (live && s.route.usesFirefox && fxQuota != null) {
            Text(
                stringResource(R.string.fx_data_left, fxQuota!!), style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
            )
        }
        val reason by Engine.lastReason.collectAsStateWithLifecycle()
        reason?.let {
            Text(
                stringResource(R.string.last_drop, it), style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
            )
        }
        // Which Aether core runs: two buttons side by side, right above SNI.
        if (s.route.family == Family.AETHER) {
            Spacer(Modifier.height(12.dp))
            Segmented(
                listOf(AETHER_250 to "Aether $AETHER_250", AETHER_288 to "Aether $AETHER_288"),
                s.aetherVer, idle
            ) { v -> up { it.copy(aetherVer = v) } }
        }
        if (s.route.usesLantern) {
            Spacer(Modifier.height(12.dp))
            LanternLocationButton(enabled = st.phase != Phase.STOPPING, idle = idle) {
                if (!idle) TunnelService.selectLantern(ctx)
            }
            LanternUsageBar()
        }
        if (showSni) {
            val customOn = s.sniMode == "custom"
            val good = Sni.names(s.sniList)
            val bad = Sni.invalid(s.sniList)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().alpha(if (idle) 1f else 0.5f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow(stringResource(R.string.sni_dialog_title), customOn) { on ->
                    if (idle) up {
                        if (on) it.copy(sniMode = "custom", sniList = if (Sni.names(it.sniList).isEmpty()) Settings().sniList else it.sniList)
                        else it.copy(sniMode = "auto")
                    }
                }
                if (customOn) {
                    TextRow(
                        stringResource(R.string.sni_list_line), s.sniList, stringResource(R.string.sni_list_hint),
                        isError = s.sniList.isNotBlank() && bad.isNotEmpty()
                    ) { v -> if (idle) up { it.copy(sniList = v) } }
                    when {
                        bad.isNotEmpty() -> Hint(stringResource(R.string.sni_invalid, bad.joinToString(", ")), error = true)
                        good.isEmpty() -> Hint(stringResource(R.string.sni_empty), error = true)
                        good.size == 1 -> Hint(stringResource(R.string.sni_one_note))
                        else -> Hint(stringResource(R.string.sni_many_note, good.size))
                    }
                } else if (s.sniMode == "auto") {
                    Hint(stringResource(R.string.sni_auto_note))
                }
            }
        }

    }
    val details: @Composable () -> Unit = {
        // ---- Stats
        Spacer(Modifier.height(18.dp))
        AppCard {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 16.dp)) {
                Stat(Ico.BOLT, stringResource(R.string.ping), ping?.let { stringResource(R.string.ms_fmt, it) } ?: "—", Modifier.weight(1f))
                Stat(Ico.DOWN, stringResource(R.string.download), if (s.vpnMode && live) fmtRate(rx) else "—", Modifier.weight(1f))
                Stat(Ico.UP, stringResource(R.string.upload), if (s.vpnMode && live) fmtRate(tx) else "—", Modifier.weight(1f))
                Stat(Ico.GLOBE, stringResource(R.string.link_speed), if (live) speed?.let { fmtRate(it) } ?: "…" else "—", Modifier.weight(1f))
            }
        }
        if (!s.vpnMode) {
            Spacer(Modifier.height(10.dp))
            AppCard {
                Text(
                    stringResource(R.string.proxy_info, "127.0.0.1:${s.socksPort}") +
                        if (s.httpActive) "   " + stringResource(R.string.http_info, "127.0.0.1:${if (s.route.usesFirefox || s.route.usesLantern) s.socksPort else s.httpPort}") else "",
                    modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace
                )
            }
        }

        // ---- Actions: only while connected, so there are no dead buttons
        if (live) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TonalPill(Ico.BOLT, if (testing) stringResource(R.string.ping_testing) else stringResource(R.string.ping_test), enabled = !testing) { runPing() }
                if (s.route.family == Family.AETHER) {
                    TonalPill(Ico.REFRESH, stringResource(R.string.rescan)) { TunnelService.rescan(ctx) }
                }
            }
        }

        // ---- Firefox needs an account: say so, with the sign-up links
        if (s.route.usesFirefox && !fxHas) {
            Spacer(Modifier.height(14.dp))
            FxNoAccountCard(openFxAccount)
        }

        // ---- Connection setup: mode, core, collapsible options
        Spacer(Modifier.height(14.dp))
        AppCard(Modifier.animateContentSize()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(
                    listOf(
                        Family.AETHER to stringResource(R.string.core_aether),
                        Family.FIREFOX to stringResource(R.string.core_firefox),
                        Family.LANTERN to stringResource(R.string.core_lantern)
                    ),
                    if (!idle && fxPeek) Family.FIREFOX else s.route.family, idle,
                    // While connected only two tabs work: Firefox (shows the account button) and the
                    // route that is connected right now (leaves the Firefox view again).
                    alwaysEnabled = setOf(Family.FIREFOX, s.route.family)
                ) { fam ->
                    if (!idle) {
                        if (fam == Family.FIREFOX && s.route.family != Family.FIREFOX) fxPeek = !fxPeek
                        else if (fam == s.route.family) fxPeek = false
                    } else if (s.route.family != fam) up {
                        it.copy(route = when (fam) { Family.FIREFOX -> Route.FIREFOX; Family.LANTERN -> Route.LANTERN; else -> Route.AETHER })
                    }
                }
                val summary = s.activeLabel()
                val chevron by animateFloatAsState(if (panelShown) 180f else 0f, label = "chev")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surfaceContainerHigh)
                        .tvFocus(RoundedCornerShape(14.dp)).clickable(enabled = idle) { panelOpen = !panelOpen }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        summary, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (!idle) Icon8(Ico.LOCK, c.onSurfaceVariant, 18.dp)
                    else Icon8(Ico.CHEVRON, c.onSurfaceVariant, 20.dp, Modifier.rotate(chevron))
                }
                if (!idle) Hint(stringResource(R.string.locked_hint))
                // Connected: the options above are locked, but adding a Firefox account must stay possible
                // (Mozilla is filtered on many networks, so the account is made while another core is on).
                // It shows when Firefox is the route, or when the person taps the Firefox tab.
                if (!idle && (s.route.usesFirefox || fxPeek)) FxAccountRow(openFxAccount)
                if (panelShown) {
                    Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FamilyPanel(s.route.family, s, idle, openFxAccount)
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            AppCard(Modifier.clip(RoundedCornerShape(22.dp)).tvFocus(RoundedCornerShape(22.dp)).clickable(onClick = openLogs)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    logs.takeLast(2).forEach {
                        Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = tvSize(11), fontFamily = FontFamily.Monospace, color = c.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (tv) {
        // TV layout: title bar on top, then connect button on the left and the details on the right.
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
            topBar()
            Row(
                Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(
                    Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) { hero() }
                Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState())) { details() }
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            topBar()
            hero()
            details()
        }
    }
}

@Composable
private fun Stat(ico: Ico, label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon8(ico, LocalExtra.current.a, 18.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            value, fontSize = tvSize(14), fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FamilyPanel(fam: Family, s: Settings, enabled: Boolean, openFxAccount: () -> Unit) {
    when (fam) {
        Family.AETHER -> {
            Field(stringResource(R.string.route)) {
                Chips(
                    listOf(Route.AETHER to "Aether", Route.AETHER_FIREFOX to "Aether → Firefox"),
                    s.route, enabled
                ) { v -> up { it.copy(route = v) } }
            }
            // Firefox as the exit: the server choice (Auto / Fast / a country) and the account.
            if (s.route == Route.AETHER_FIREFOX) {
                FxServerFields(s, enabled)
                FxAccountRow(openFxAccount)
            }
            Field(stringResource(R.string.protocol)) {
                Chips(Protocol.values().map { it to it.label }, s.protocol, enabled) { v -> up { it.copy(protocol = v) } }
            }
            if (s.protocol == Protocol.MASQUE || s.protocol == Protocol.GOOL || s.protocol == Protocol.MIM) {
                Field(stringResource(R.string.transport)) {
                    Chips(listOf("h3" to "HTTP/3 (QUIC)", "h2" to "HTTP/2 (TCP)"), s.carrier, enabled) { v -> up { it.copy(carrier = v) } }
                }
            }
        }
        Family.LANTERN -> {
            LanternLocationButton(enabled = enabled, idle = enabled, inPanel = true) {}
            LanternRoutingChips(enabled = enabled) {}
            Text(stringResource(R.string.lantern_hint), style = MaterialTheme.typography.bodySmall)
        }
        // Psiphon / Tor are no longer offered in the UI.
        Family.PSIPHON, Family.TOR -> Unit
        Family.FIREFOX -> {
            FxServerFields(s, enabled)
            FxAccountRow(openFxAccount)
        }
    }
}

/** Big round power button with soft expanding rings while the link is up or being set up. */
@Composable
fun ConnectButton(phase: Phase, onClick: () -> Unit, diameter: Dp = 158.dp, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val x = LocalExtra.current
    val live = phase == Phase.CONNECTED
    val busy = phase == Phase.CONNECTING || phase == Phase.RECONNECTING || phase == Phase.STOPPING

    val inf = rememberInfiniteTransition(label = "hero")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "rings")
    val breathe by inf.animateFloat(
        0.95f, 1.04f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe"
    )
    val glow by animateFloatAsState(if (live) 1f else if (busy) 0.75f else 0f, tween(500), label = "glow")
    val liveA by animateFloatAsState(if (live) 1f else 0f, tween(450), label = "liveA")
    val busyA by animateFloatAsState(if (busy) 1f else 0f, tween(300), label = "busyA")
    val ring = if (busy) x.busy else x.a
    val fg by animateColorAsState(
        when { live -> Color.White; busy -> Color(0xFF2B1E00); else -> c.onSurfaceVariant }, label = "fg"
    )

    Box(Modifier.size(diameter * 1.5f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (glow > 0.01f) {
                val outer = this.size.minDimension / 2f
                val core = outer / 1.5f
                drawCircle(
                    Brush.radialGradient(listOf(ring.copy(alpha = 0.26f * glow), Color.Transparent), radius = outer),
                    radius = outer
                )
                for (i in 0 until 3) {
                    val p = (t + i / 3f) % 1f
                    drawCircle(
                        color = ring.copy(alpha = (1f - p) * 0.30f * glow),
                        radius = core + (outer - core) * p,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
        }
        Box(
            Modifier.size(diameter).scale(if (busy) breathe else 1f).clip(CircleShape)
                .background(c.surfaceContainerHigh).border(1.dp, c.outlineVariant, CircleShape)
                .then(modifier).tvFocus(CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.fillMaxSize().alpha(liveA).background(x.gradient))
            Box(Modifier.fillMaxSize().alpha(busyA).background(x.busy))
            Icon8(Ico.POWER, fg, diameter * 0.40f, strokeW = 2.3f)
        }
    }
}

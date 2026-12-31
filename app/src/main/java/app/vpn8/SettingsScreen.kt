package app.vpn8

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

private fun up(f: (Settings) -> Settings) = SettingsStore.update(f)

@Composable
fun SettingsScreen(
    back: () -> Unit,
    openLogs: () -> Unit,
    openAbout: () -> Unit,
    openSplit: () -> Unit,
    openFxAccount: () -> Unit,
    onLanguageChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val s by SettingsStore.flow.collectAsStateWithLifecycle()
    val st by Engine.status.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // One section open at a time; tap the header again to close it.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    fun toggle(id: String) { open = if (open == id) null else id }
    val idle = st.phase == Phase.IDLE

    Page(stringResource(R.string.settings), back, actions = {
        IconBtn(Ico.LOGS, openLogs)
        IconBtn(Ico.INFO, openAbout)
    }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Banner(stringResource(R.string.restart_note))

            // ---- General
            CollapsibleGroup(
                stringResource(R.string.sec_general), open == "general", { toggle("general") },
                subtitle = stringResource(if (s.vpnMode) R.string.mode_vpn else R.string.mode_proxy) + "  ·  " +
                    (if (s.language == "fa") "فارسی" else "English")
            ) {
                Field(stringResource(R.string.language)) {
                    Chips(listOf("en" to "English", "fa" to "فارسی"), s.language) { v ->
                        if (v != s.language) { up { it.copy(language = v) }; onLanguageChanged() }
                    }
                }
                Field(stringResource(R.string.theme)) {
                    Chips(
                        listOf("system" to stringResource(R.string.theme_system), "dark" to stringResource(R.string.theme_dark), "light" to stringResource(R.string.theme_light)),
                        s.theme
                    ) { v -> up { it.copy(theme = v) } }
                }
                if (Build.VERSION.SDK_INT >= 31) SwitchRow(stringResource(R.string.dynamic_color), s.dynamicColor) { v -> up { it.copy(dynamicColor = v) } }
                Field(stringResource(R.string.default_mode)) {
                    Chips(listOf(true to stringResource(R.string.mode_vpn), false to stringResource(R.string.mode_proxy)), s.vpnMode, enabled = idle) { v -> up { it.copy(vpnMode = v) } }
                    if (!idle) Hint(stringResource(R.string.locked_hint))
                }
                Field(stringResource(R.string.tun_engine)) {
                    Chips(listOf("singbox" to "sing-box", "hev" to "hev-socks5-tunnel", "hev-tcp" to "hev (TCP only)"), s.tunEngine) { v -> up { it.copy(tunEngine = v) } }
                }
                SwitchRow(stringResource(R.string.auto_start), s.autoStart) { v -> up { it.copy(autoStart = v) } }
                ActionRow(Ico.BOLT, stringResource(R.string.tile_add)) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        val sb = ctx.getSystemService(android.app.StatusBarManager::class.java)
                        sb.requestAddTileService(
                            android.content.ComponentName(ctx, QsTile::class.java),
                            ctx.getString(R.string.app_name),
                            android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_stat),
                            ctx.mainExecutor
                        ) { }
                    } else {
                        Toast.makeText(ctx, ctx.getString(R.string.tile_add_hint), Toast.LENGTH_LONG).show()
                    }
                }
                SwitchRow(stringResource(R.string.keep_awake), s.keepAwake) { v -> up { it.copy(keepAwake = v) } }
                val batteryOk = ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
                ActionRow(Ico.BOLT, stringResource(if (batteryOk) R.string.battery_row_ok else R.string.battery_row_ask)) {
                    if (batteryOk) {
                        Toast.makeText(ctx, ctx.getString(R.string.battery_already), Toast.LENGTH_SHORT).show()
                    } else {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            }

            // ---- Split tunneling (its own section)
            CollapsibleGroup(
                stringResource(R.string.sec_split), open == "split", { toggle("split") },
                subtitle = when (s.splitMode) {
                    "include" -> stringResource(R.string.split_include) + "  ·  " + stringResource(R.string.split_summary, s.splitApps.size)
                    "exclude" -> stringResource(R.string.split_exclude) + "  ·  " + stringResource(R.string.split_summary, s.splitApps.size)
                    else -> stringResource(R.string.split_off)
                }
            ) {
                Field(stringResource(R.string.split_tunnel)) {
                    Chips(
                        listOf("off" to stringResource(R.string.split_off), "include" to stringResource(R.string.split_include), "exclude" to stringResource(R.string.split_exclude)),
                        s.splitMode
                    ) { v -> up { it.copy(splitMode = v) } }
                }
                if (s.splitMode != "off") {
                    ActionRow(Ico.SETTINGS, stringResource(R.string.split_summary, s.splitApps.size), onClick = openSplit)
                }
                if (!s.vpnMode) Hint(stringResource(R.string.split_vpn_only))
            }

            // ---- Core and protocol
            CollapsibleGroup(
                stringResource(R.string.sec_core), open == "core", { toggle("core") },
                subtitle = s.activeLabel()
            ) {
                Field(stringResource(R.string.protocol)) {
                    Chips(Protocol.values().map { it to it.label }, s.protocol) { v -> up { it.copy(protocol = v) } }
                }
                Field(stringResource(R.string.transport)) {
                    Chips(listOf("h3" to "HTTP/3 (QUIC)", "h2" to "HTTP/2 (TCP)"), s.carrier) { v -> up { it.copy(carrier = v) } }
                }
                if (s.protocol == Protocol.MASQUE || s.protocol == Protocol.GOOL || s.protocol == Protocol.MIM) {
                    Field(stringResource(R.string.sni_mode)) {
                        Chips(
                            listOf("auto" to stringResource(R.string.sni_auto), "base" to stringResource(R.string.sni_base), "custom" to stringResource(R.string.sni_custom)),
                            s.sniMode
                        ) { v -> up { it.copy(sniMode = v) } }
                    }
                    when (s.sniMode) {
                        "custom" -> {
                            val bad = Sni.invalid(s.sniList)
                            val good = Sni.names(s.sniList)
                            TextRow(
                                stringResource(R.string.sni_list), s.sniList, stringResource(R.string.sni_list_hint),
                                singleLine = false, isError = bad.isNotEmpty() || good.isEmpty(),
                                minHeight = 110.dp, maxHeight = 220.dp
                            ) { v -> up { it.copy(sniList = v) } }
                            when {
                                good.isEmpty() -> Hint(stringResource(R.string.sni_empty), error = true)
                                bad.isNotEmpty() -> Hint(stringResource(R.string.sni_invalid, bad.joinToString(", ")), error = true)
                                good.size == 1 -> Hint(stringResource(R.string.sni_one_note))
                                else -> Hint(stringResource(R.string.sni_many_note, good.size))
                            }
                        }
                        "base" -> Hint(stringResource(R.string.sni_base_note))
                        else -> Hint(stringResource(R.string.sni_auto_note))
                    }
                }
                Field(stringResource(R.string.scan_level)) {
                    Chips(listOf("turbo", "balanced", "thorough", "verified", "ironclad").map { it to it }, s.scan) { v -> up { it.copy(scan = v) } }
                }
                Field(stringResource(R.string.noize)) {
                    Chips(
                        listOf("default" to stringResource(R.string.noize_default)) + listOf("off", "light", "firewall", "balanced", "gfw", "aggressive").map { it to it },
                        s.noize
                    ) { v -> up { it.copy(noize = v) } }
                }
                Field(stringResource(R.string.ip_version)) {
                    Chips(listOf("4" to "IPv4", "6" to "IPv6", "dual" to "IPv4 + IPv6"), s.ipVersion) { v -> up { it.copy(ipVersion = v) } }
                }
                SwitchRow(stringResource(R.string.quick_reconnect), s.quickReconnect) { v -> up { it.copy(quickReconnect = v) } }
                SwitchRow(stringResource(R.string.fresh_after_drop), s.freshAfterDrop) { v -> up { it.copy(freshAfterDrop = v) } }
                NumberRow(stringResource(R.string.max_tries), s.maxTries) { v -> up { it.copy(maxTries = v) } }
                NumberRow(stringResource(R.string.retry_delay), s.retryDelayMs) { v -> up { it.copy(retryDelayMs = v) } }
                NumberRow(stringResource(R.string.ping_fails), s.pingFails) { v -> up { it.copy(pingFails = v) } }
                NumberRow(stringResource(R.string.ping_interval), s.pingIntervalSec) { v -> up { it.copy(pingIntervalSec = v) } }
                TextRow(
                    stringResource(if (s.protocol == Protocol.GOOL || s.protocol == Protocol.GOOL_CLASSIC || s.protocol == Protocol.MIM) R.string.endpoint_outer else R.string.endpoint),
                    s.endpoint, stringResource(R.string.endpoint_hint), isError = !Endpoints.valid(s.endpoint)
                ) { v -> up { it.copy(endpoint = v.trim()) } }
                if (s.protocol == Protocol.GOOL || s.protocol == Protocol.GOOL_CLASSIC || s.protocol == Protocol.MIM) {
                    TextRow(stringResource(R.string.endpoint_inner), s.endpoint2, stringResource(R.string.endpoint_hint), isError = !Endpoints.valid(s.endpoint2)) { v -> up { it.copy(endpoint2 = v.trim()) } }
                }
                if (!Endpoints.valid(s.endpoint) || !Endpoints.valid(s.endpoint2)) {
                    Hint(stringResource(R.string.endpoint_invalid), error = true)
                } else {
                    Hint(stringResource(R.string.endpoint_note))
                }
                TextRow(stringResource(R.string.upstream), s.upstream, stringResource(R.string.upstream_hint)) { v -> up { it.copy(upstream = v) } }
            }

            // ---- Routing
            CollapsibleGroup(stringResource(R.string.sec_routing), open == "routing", { toggle("routing") }) {
                TextRow(stringResource(R.string.route_block), s.routeBlock, stringResource(R.string.route_hint)) { v -> up { it.copy(routeBlock = v) } }
                TextRow(stringResource(R.string.route_direct), s.routeDirect, stringResource(R.string.route_hint)) { v -> up { it.copy(routeDirect = v) } }
                TextRow(stringResource(R.string.dns), s.dns, stringResource(R.string.dns_hint)) { v -> up { it.copy(dns = v) } }
            }

            // ---- Firefox VPN
            CollapsibleGroup(
                stringResource(R.string.sec_firefox), open == "firefox", { toggle("firefox") },
                subtitle = Route.FIREFOX.let { s.copy(route = it).activeLabel() }
            ) {
                FxAccountRow(openFxAccount)
                FxServerFields(s, idle)
                Field(stringResource(R.string.fx_transport)) {
                    Chips(listOf("h2" to "HTTP/2 (TCP)", "h3" to "HTTP/3 (QUIC)"), s.fxTransport, idle) { v -> up { it.copy(fxTransport = v) } }
                }
                Field(stringResource(R.string.ip_version)) {
                    Chips(listOf("auto" to "Auto", "ipv4" to "IPv4", "ipv6" to "IPv6"), s.fxIpVersion, idle) { v -> up { it.copy(fxIpVersion = v) } }
                }
                NumberRow(stringResource(R.string.fx_ping_fails), s.fxPingFails) { v -> up { it.copy(fxPingFails = v) } }
                SwitchRow(stringResource(R.string.fx_fallback), s.fxFallback) { v -> up { it.copy(fxFallback = v) } }
                Hint(stringResource(R.string.fx_fallback_note))
                Hint(stringResource(R.string.fx_core_credit))
                if (!idle) Hint(stringResource(R.string.locked_hint))
                Hint(stringResource(R.string.fx_http_note))
            }

            // ---- Lantern
            CollapsibleGroup(stringResource(R.string.core_lantern), open == "lantern", { toggle("lantern") }) {
                val profile = LanternProfile.MAIN
                LanternAccountPanel(idle, profile)
                LanternUsageBar(profile)
                LanternLocationButton(enabled = st.phase != Phase.STOPPING, idle = idle, inPanel = true, profile = profile) {
                    if (!idle && s.route.usesLantern) TunnelService.selectLantern(ctx)
                }
                LanternPanel(profile, enabled = st.phase != Phase.STOPPING) {
                    if (!idle && s.route.usesLantern) Toast.makeText(ctx, R.string.restart_note, Toast.LENGTH_SHORT).show()
                }
                LanternRecreateButton(idle, profile)
            }

            // ---- Proxy ports (SOCKS5 / HTTP, this phone only)
            val exitPort = ArgBuilder.exitPort(s)
            CollapsibleGroup(
                stringResource(R.string.sec_share), open == "share", { toggle("share") },
                subtitle = stringResource(R.string.proxy_info, "127.0.0.1:$exitPort") +
                    if (s.httpActive) "  ·  " + stringResource(R.string.http_info, "127.0.0.1:${s.httpPort}") else ""
            ) {
                // SOCKS5 (always running: the app itself uses it)
                PortRow(stringResource(R.string.socks_port), s.socksPort, if (s.httpActive) s.httpPort else -1, stringResource(R.string.port_invalid)) { v -> up { it.copy(socksPort = v) } }

                // HTTP proxy
                SwitchRow(stringResource(R.string.http_proxy), s.httpEnabled) { v -> up { it.copy(httpEnabled = v) } }
                if (s.httpActive) {
                    PortRow(stringResource(R.string.http_port), s.httpPort, s.socksPort, stringResource(R.string.port_invalid)) { v -> up { it.copy(httpPort = v) } }
                }
                Hint(stringResource(R.string.ports_note))
            }

            // ---- Advanced
            CollapsibleGroup(stringResource(R.string.sec_advanced), open == "advanced", { toggle("advanced") }) {
                Field(stringResource(R.string.perf_profile)) {
                    Chips(listOf("auto" to "Auto", "low" to "Low", "medium" to "Medium", "high" to "High"), s.perf) { v -> up { it.copy(perf = v) } }
                }
                TextRow(stringResource(R.string.extra_args), s.extraArgs, stringResource(R.string.extra_args_hint)) { v -> up { it.copy(extraArgs = v) } }
                NumberRow(stringResource(R.string.tun_mtu), s.tunMtu) { v -> up { it.copy(tunMtu = v) } }
                NumberRow(stringResource(R.string.tcp_buffer), s.tcpBufferKb) { v -> up { it.copy(tcpBufferKb = v) } }
                Hint(stringResource(R.string.tunnel_note))
                ActionRow(Ico.LOGS, stringResource(R.string.open_logs), onClick = openLogs)
            }

            // ---- Clear cache (its own section)
            CollapsibleGroup(
                stringResource(R.string.sec_cache), open == "cache", { toggle("cache") },
                subtitle = stringResource(R.string.clear_cache), danger = true
            ) {
                Hint(stringResource(R.string.clear_cache_warn))
                ActionRow(Ico.TRASH, stringResource(R.string.clear_cache), enabled = idle, danger = true) { confirmClear = true }
                if (!idle) Hint(stringResource(R.string.locked_hint))
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(R.string.clear_cache), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.clear_cache_warn)) },
            confirmButton = {
                TextButton(onClick = {
                    File(ctx.filesDir, "aether").deleteRecursively()
                    File(ctx.filesDir, "aether288").deleteRecursively()
                    ctx.cacheDir.deleteRecursively()
                    confirmClear = false
                    Toast.makeText(ctx, R.string.cleared, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

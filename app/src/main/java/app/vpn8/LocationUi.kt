package app.vpn8

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp

internal fun countryName(cc: String, fallback: String = cc): String =
    if (cc.length == 2) PsiphonRegions.name(cc, SettingsStore.current.language) else fallback

/** The small location button under the connect button (Psiphon, Firefox and OpenRung look the same). */
@Composable
internal fun LocationPill(cc: String, text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.alpha(if (enabled) 1f else 0.5f).clip(RoundedCornerShape(14.dp)).background(c.surfaceContainerHigh)
            .tvFocus(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (cc.length == 2) CountryFlag(cc) else Icon8(Ico.GLOBE, c.onSurfaceVariant, 20.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium)
        Icon8(Ico.CHEVRON, c.onSurfaceVariant, 18.dp, Modifier.rotate(-90f))
    }
}

@Composable
internal fun Header(text: String) = Text(
    text, Modifier.padding(top = 14.dp, bottom = 4.dp),
    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
)

@Composable
internal fun PickRow(cc: String, name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (cc.length == 2) CountryFlag(cc) else Icon8(Ico.GLOBE, MaterialTheme.colorScheme.onSurfaceVariant, 20.dp)
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (selected) Icon8(Ico.CHECK, MaterialTheme.colorScheme.primary, 20.dp)
    }
}

@Composable
internal fun SubRow(name: String, info: String, selected: Boolean, cc: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(start = 36.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cc.length == 2) {
            CountryFlag(cc)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            if (info.isNotEmpty()) Text(
                info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) Icon8(Ico.CHECK, MaterialTheme.colorScheme.primary, 20.dp)
    }
}

package com.nuvio.tv.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.PanelEyebrow
import com.nuvio.tv.ui.components.marquee.MarqueeGlassTextButton
import com.nuvio.tv.ui.components.marquee.MarqueeSidePanelDialog
import com.nuvio.tv.ui.theme.NuvioTheme

private data class Destination(val why: Int, val hosts: String)

/** Only features that are switched on or used contact these; addons you add reach their own servers. */
private val DESTINATIONS = listOf(
    Destination(R.string.privacy_posters, "api.themoviedb.org, image.tmdb.org"),
    Destination(R.string.privacy_sports, "site.api.espn.com, a.espncdn.com"),
    Destination(R.string.privacy_catalogs, "v3-cinemeta.strem.io"),
    Destination(R.string.privacy_subtitles, "opensubtitles-v3.strem.io, trac.opensubtitles.org"),
    Destination(R.string.privacy_skip, "theintrodb.org"),
    Destination(R.string.privacy_ratings, "api.mdblist.com"),
    Destination(R.string.privacy_tracking, "api.simkl.com"),
    Destination(R.string.privacy_live, "raw.githubusercontent.com, i.mjh.nz, iptv-org.github.io, open-epg.com, free-epg.de"),
    Destination(R.string.privacy_updates, "api.github.com, github.com"),
    Destination(R.string.privacy_dns, "dns.google, cloudflare-dns.com, dns.quad9.net"),
    Destination(R.string.privacy_connectivity, "connectivitycheck.gstatic.com, cp.cloudflare.com")
)

/** "Privacy": every address the app can contact, and what for. */
@Composable
internal fun PrivacyDialog(onDismiss: () -> Unit) {
    val marquee = NuvioTheme.marquee
    val focus = remember { FocusRequester() }
    MarqueeSidePanelDialog(
        onDismissRequest = onDismiss,
        width = 520.dp,
        insetVertical = marquee.collections.sidePanelInset,
        initialFocus = focus
    ) {
        PanelEyebrow(text = stringResource(R.string.privacy_eyebrow))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.privacy_intro), style = NuvioTheme.textStyles.settingsNote, color = marquee.onImage2)
            DESTINATIONS.forEach { d ->
                Column {
                    Text(
                        stringResource(d.why),
                        style = NuvioTheme.textStyles.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = marquee.onImage2
                    )
                    Text(d.hosts, style = NuvioTheme.textStyles.settingsNote, color = marquee.onImage2)
                }
            }
            Text(stringResource(R.string.privacy_outro), style = NuvioTheme.textStyles.settingsNote, color = marquee.onImage2)
        }
        MarqueeGlassTextButton(
            label = stringResource(R.string.privacy_close),
            onClick = onDismiss,
            modifier = Modifier.padding(top = 12.dp).focusRequester(focus)
        )
    }
}

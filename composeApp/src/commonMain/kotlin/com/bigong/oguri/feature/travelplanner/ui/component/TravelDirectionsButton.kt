package com.bigong.oguri.feature.travelplanner.ui.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.Neutral100
import com.bigong.oguri.core.designsystem.Neutral40
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.util.extension.noRippleClickable
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import oguri.composeapp.generated.resources.Res
import oguri.composeapp.generated.resources.travel_directions
import oguri.composeapp.generated.resources.travel_directions_compact
import oguri.composeapp.generated.resources.travel_directions_unavailable
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TravelDirectionsButton(
    placeId: String?,
    destination: String?,
    enabled: Boolean = true,
    compact: Boolean = false,
    outlined: Boolean = false,
    modifier: Modifier = Modifier,
    onOpened: () -> Unit,
    card: (@Composable (Modifier, @Composable () -> Unit) -> Unit)? = null,
) {
    val url = remember(placeId, destination) { googleMapsPlaceUrl(placeId, destination) } ?: return
    val uriHandler = LocalUriHandler.current
    var failed by remember(url) { mutableStateOf(false) }
    val openPlace: () -> Unit = {
        failed = runCatching { uriHandler.openUri(url) }.isFailure
        if (!failed) onOpened()
    }
    val content: @Composable () -> Unit = {
        Text(
            text = stringResource(if (compact) Res.string.travel_directions_compact else Res.string.travel_directions),
            style = when {
                outlined -> OguriTheme.typography.cardTitle
                compact -> OguriTheme.typography.labelLarge
                else -> OguriTheme.typography.labelMedium
            },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            card != null -> card(
                modifier.semantics { role = Role.Button }.noRippleClickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = openPlace,
                ),
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalContentColor provides if (enabled) Neutral100 else Neutral40, content = content)
                }
            }
            outlined -> TravelOutlineButton(onClick = openPlace, enabled = enabled, modifier = modifier, content = content)
            else -> TravelTextButton(onClick = openPlace, enabled = enabled, modifier = modifier, content = content)
        }
        if (failed) {
            Text(
                stringResource(Res.string.travel_directions_unavailable),
                style = OguriTheme.typography.caption,
                color = OguriTheme.colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

internal fun googleMapsPlaceUrl(placeId: String?, destination: String?): String? {
    val googlePlaceId = placeId?.takeIf { it.isNotBlank() }
    val query = destination?.takeIf { it.isNotBlank() } ?: googlePlaceId?.let { "place_id:$it" } ?: return null
    return URLBuilder()
        .apply {
            takeFrom("https://www.google.com/maps/search/")
            parameters.append("api", "1")
            parameters.append("query", query)
            if (googlePlaceId != null) parameters.append("query_place_id", googlePlaceId)
        }.buildString()
}

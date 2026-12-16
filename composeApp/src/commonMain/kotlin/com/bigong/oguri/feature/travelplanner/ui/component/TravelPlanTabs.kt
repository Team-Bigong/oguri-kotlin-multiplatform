package com.bigong.oguri.feature.travelplanner.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.Neutral100
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.feature.travelplanner.ui.model.TravelPlanTab
import oguri.composeapp.generated.resources.Res
import oguri.composeapp.generated.resources.ledger_title
import oguri.composeapp.generated.resources.travel_tab_itinerary
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TravelPlanTabs(
    selected: TravelPlanTab,
    enabled: Boolean,
    onSelect: (TravelPlanTab) -> Unit,
) {
    val colors = OguriTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 20.dp)) {
            TravelPlanTab.entries.forEach { tab ->
                val isSelected = tab == selected
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).selectable(
                        selected = isSelected,
                        interactionSource = null,
                        indication = null,
                        enabled = enabled,
                        role = Role.Tab,
                        onClick = { onSelect(tab) },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(
                            when (tab) {
                                TravelPlanTab.ITINERARY -> Res.string.travel_tab_itinerary
                                TravelPlanTab.LEDGER -> Res.string.ledger_title
                            },
                        ),
                        style = OguriTheme.typography.labelLarge,
                        color = if (isSelected) Neutral100 else colors.textTertiary,
                    )
                    if (isSelected) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(colors.mint))
                    }
                }
            }
        }
        HorizontalDivider(color = colors.borderSubtle)
    }
}

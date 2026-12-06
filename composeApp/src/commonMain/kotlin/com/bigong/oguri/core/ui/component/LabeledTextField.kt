package com.bigong.oguri.core.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.Neutral50
import com.bigong.oguri.core.designsystem.Neutral90
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.designsystem.Orange60
import com.bigong.oguri.core.designsystem.Orange70

@Composable
fun LabeledTextField(
    labelText: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholderText: String,
    modifier: Modifier = Modifier,
    unitText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    warningText: String? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = labelText,
            style = OguriTheme.typography.labelMedium,
            color = Neutral50,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = OguriTheme.typography.bodyLarge.copy(color = Neutral90),
            keyboardOptions = keyboardOptions,
            cursorBrush = SolidColor(Neutral90),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = labelText
                        if (warningText != null) error(warningText)
                    },
            decorationBox = { innerTextField ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .border(
                                width = 1.dp,
                                color = if (warningText == null) Neutral90 else Orange60,
                                shape = RoundedCornerShape(8.dp),
                            ).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholderText.isNotEmpty()) {
                            Text(
                                text = placeholderText,
                                style = OguriTheme.typography.bodyLarge,
                                color = Neutral50,
                            )
                        }
                        innerTextField()
                    }
                    if (unitText != null) {
                        Text(
                            text = unitText,
                            style = OguriTheme.typography.labelLarge,
                            color = Neutral90,
                        )
                    }
                }
            },
        )
        if (warningText != null) {
            Text(
                text = warningText,
                style = OguriTheme.typography.bodyMedium,
                color = Orange70,
                modifier = Modifier.padding(start = 2.dp, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

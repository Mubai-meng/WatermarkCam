package com.engcamera.camera

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.engcamera.data.FrameRatio
import com.engcamera.i18n.I18n

/** 比例按实际持机方向显示，预览坐标系始终跟随竖屏 Activity。 */
@Composable
internal fun FrameRatioMenu(
    selected: FrameRatio,
    rotation: Int,
    enabled: Boolean,
    onSelect: (FrameRatio) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    var expanded by remember(enabled) { mutableStateOf(false) }
    val title = I18n.t("画面比例")
    fun label(ratio: FrameRatio) =
        if (rotation % 180 == 0) ratio.label else ratio.landscapeLabel

    Box(modifier) {
        SettingsFeatureCard(
            label = title,
            value = label(selected),
            active = selected != FrameRatio.STANDARD,
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = tc.sheetBg,
        ) {
            Text(
                title,
                fontSize = fixedSp(12.5f),
                color = tc.subInk,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            FrameRatio.entries.forEach { ratio ->
                val active = ratio == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            label(ratio),
                            fontSize = fixedSp(14f),
                            color = if (active) tc.sheetBlue else tc.ink,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = {
                        if (active) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = tc.sheetBlue)
                        }
                    },
                    modifier = Modifier.semantics { this.selected = active },
                    onClick = {
                        expanded = false
                        onSelect(ratio)
                    },
                )
            }
        }
    }
}

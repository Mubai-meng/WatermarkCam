package com.engcamera.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.engcamera.data.OfficialWatermarkStyle
import com.engcamera.i18n.I18n

/**
 * 右下角官方水印（v0.6.88，对齐今日水印相机设置页）：
 * - 选择样式：不显示（个人拍照）/ 不显示（团队拍照）/ 官方水印（今日水印 · 相机真实可验）
 * - 照片防伪码：固定开启、不可关闭（说明文案同步今日水印相机）
 */
@Composable
internal fun OfficialWatermarkDialog(
    selected: OfficialWatermarkStyle,
    onSelect: (OfficialWatermarkStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val tc = todayColors()
        Surface(Modifier.fillMaxSize(), color = tc.sheetBg) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(start = 4.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = I18n.t("返回"),
                            tint = tc.ink,
                        )
                    }
                    Text(
                        I18n.t("右下角官方水印"),
                        fontSize = fixedSp(20f),
                        fontWeight = FontWeight.Bold,
                        color = tc.ink,
                    )
                }
                HorizontalDivider(color = tc.divider)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        I18n.t("选择样式"),
                        fontSize = fixedSp(14f),
                        color = tc.subInk,
                        modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 12.dp),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(25.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OfficialStyleCard(
                            selected = selected == OfficialWatermarkStyle.OFF_PERSONAL,
                            onClick = { onSelect(OfficialWatermarkStyle.OFF_PERSONAL) },
                            modifier = Modifier.weight(1f),
                            badge = { VipBadge() },
                        ) {
                            Icon(
                                Icons.Default.Block,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                I18n.t("不显示"),
                                color = Color.White,
                                fontSize = fixedSp(15f),
                                lineHeight = fixedSp(20f),
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                I18n.t("（个人拍照）"),
                                color = Color.White,
                                fontSize = fixedSp(13f),
                                lineHeight = fixedSp(17f),
                            )
                        }
                        OfficialStyleCard(
                            selected = selected == OfficialWatermarkStyle.OFF_TEAM,
                            onClick = { onSelect(OfficialWatermarkStyle.OFF_TEAM) },
                            modifier = Modifier.weight(1f),
                            badge = { TeamBadge() },
                        ) {
                            Icon(
                                Icons.Default.Block,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                I18n.t("不显示"),
                                color = Color.White,
                                fontSize = fixedSp(15f),
                                lineHeight = fixedSp(20f),
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                I18n.t("（团队拍照）"),
                                color = Color.White,
                                fontSize = fixedSp(13f),
                                lineHeight = fixedSp(17f),
                            )
                        }
                        OfficialStyleCard(
                            selected = selected == OfficialWatermarkStyle.TODAY,
                            onClick = { onSelect(OfficialWatermarkStyle.TODAY) },
                            modifier = Modifier.weight(1f),
                        ) {
                            // 样式预览与参考图一致：整体紧凑居中（原版约 197px 宽、87px 高 @330px 卡片）
                            // 第一行「今日水印」+「今」字内橙黄小横条，第二行「相机」+ 浅色圆角块「真实可验」。
                            Box(contentAlignment = Alignment.TopStart) {
                                Text(
                                    "今日水印",
                                    color = Color.White,
                                    fontSize = fixedSp(13f),
                                    lineHeight = fixedSp(18f),
                                    letterSpacing = fixedSp(0.8f),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Box(
                                    Modifier
                                        .offset(x = 5.dp, y = 6.dp)
                                        .size(3.7.dp, 2.dp)
                                        .clip(RoundedCornerShape(0.5.dp))
                                        .background(Color(0xFFFFC438)),
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "相机",
                                    color = Color.White,
                                    fontSize = fixedSp(9.5f),
                                    lineHeight = fixedSp(13f),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.width(1.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(Color(0xFFDCE6F0))
                                        .padding(horizontal = 2.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        "真实可验",
                                        color = Color(0xFF3A3D42),
                                        fontSize = fixedSp(8.5f),
                                        lineHeight = fixedSp(12f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = tc.divider)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            I18n.t("照片防伪码"),
                            fontSize = fixedSp(16f),
                            fontWeight = FontWeight.Medium,
                            color = tc.ink,
                            modifier = Modifier.weight(1f),
                        )
                        // onCheckedChange = null：始终选中且不可关闭（照片防伪码不可关闭）
                        Switch(checked = true, onCheckedChange = null, colors = todaySwitchColors())
                    }
                    HorizontalDivider(color = tc.divider)
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                        Text(
                            I18n.t("每张照片都有独一无二的真实照片码（右下角防伪串码），可以确保水印的时间、位置真实，并支持照片验真。照片防伪码不可关闭。"),
                            fontSize = fixedSp(13.5f),
                            color = tc.subInk,
                            lineHeight = fixedSp(20f),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                I18n.t("如需保存无水印照片，可"),
                                fontSize = fixedSp(13.5f),
                                color = tc.subInk,
                            )
                            Text(
                                I18n.t("点击设置"),
                                fontSize = fixedSp(13.5f),
                                color = tc.blue,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable { onDismiss() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfficialStyleCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    @Composable
    fun Body() {
        Box(
            Modifier
                .size(110.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF4B525A))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                content = content,
            )
            if (badge != null) badge()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        // 选中态蓝框 + 白圈在 110dp 深灰卡片外侧各扩 7.5dp，与参考图一致
        if (selected) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color(0xFF0092FF))
                    .padding(3.5.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(3.5.dp),
                contentAlignment = Alignment.Center,
            ) { Body() }
        } else {
            Body()
        }
    }
}

/** 第一张卡片右上角橙色 VIP 角标 */
@Composable
private fun BoxScope.VipBadge() {
    Text(
        "VIP",
        color = Color.White,
        fontSize = fixedSp(9f),
        lineHeight = fixedSp(11f),
        fontWeight = FontWeight.Bold,
        fontStyle = FontStyle.Italic,
        modifier = Modifier
            .align(Alignment.TopEnd)
            .clip(RoundedCornerShape(topEnd = 10.dp, bottomStart = 4.dp))
            .background(Color(0xFFE8A03C))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

/** 第二张卡片右上角「团队」角标 */
@Composable
private fun BoxScope.TeamBadge() {
    Row(
        Modifier
            .align(Alignment.TopEnd)
            .clip(RoundedCornerShape(topEnd = 10.dp, bottomStart = 4.dp))
            .background(Color(0xFFFFF3E0))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(8.dp, 6.dp)) {
            val crown = Path().apply {
                moveTo(0f, size.height * 0.9f)
                lineTo(0f, size.height * 0.15f)
                lineTo(size.width * 0.24f, size.height * 0.48f)
                lineTo(size.width * 0.5f, 0f)
                lineTo(size.width * 0.76f, size.height * 0.48f)
                lineTo(size.width, size.height * 0.15f)
                lineTo(size.width, size.height * 0.9f)
                close()
            }
            drawPath(crown, Color(0xFFE8A03C), style = Fill)
        }
        Text(
            "团队",
            color = Color(0xFF7A4E17),
            fontSize = fixedSp(9f),
            lineHeight = fixedSp(11f),
            fontWeight = FontWeight.Bold,
        )
    }
}

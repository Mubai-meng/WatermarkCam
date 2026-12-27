package com.engcamera.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.widget.Toast
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.engcamera.data.BeautyFilters
import com.engcamera.data.BeautySettings
import com.engcamera.i18n.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 工具下标：0 无美颜 / 1 一键美颜（动作）/ 2 磨皮 / 3 美白 / 4 瘦脸 */
private const val TOOL_NONE = 0
private const val TOOL_ONE_TAP = 1
private const val TOOL_SMOOTH = 2
private const val TOOL_WHITE = 3
private const val TOOL_SLIM = 4

private fun initialTool(s: BeautySettings): Int = when {
    s.smooth > 0 -> TOOL_SMOOTH
    s.white > 0 -> TOOL_WHITE
    s.slim > 0 -> TOOL_SLIM
    else -> TOOL_NONE
}

/** 滤镜色板预览（与原图/自然/清透/冷调/暖阳/黑白/胶片一一对应） */
private val filterSwatches: List<List<Color>> = listOf(
    listOf(Color(0xFFF8F8F8), Color(0xFFD9D9D9)),
    listOf(Color(0xFFFFEBD2), Color(0xFFF5C39D)),
    listOf(Color(0xFFDFF4FF), Color(0xFFAFE0F5)),
    listOf(Color(0xFFD9E5FF), Color(0xFFA4C0F2)),
    listOf(Color(0xFFFFE3B8), Color(0xFFFFB075)),
    listOf(Color(0xFFF5F5F5), Color(0xFF8C8C8C)),
    listOf(Color(0xFFEBDCC6), Color(0xFFB29776)),
)

/**
 * 美颜 / 滤镜面板（v0.6.85，对齐今日水印相机）：
 * 金色权益条 → 美颜/滤镜页签 + 蓝色「保存」→ 强度数值与滑杆 + 对比 → 工具行
 * （无美颜 / 一键美颜 | 磨皮 / 美白 / 瘦脸）；滤镜页签为滤镜色板 + 强度滑杆。
 *
 * 整层为透明底，面板贴在屏幕底部，上方仍能看到实时取景；改动即时写入仓库：
 * 实时取景立即套用（v0.6.86），成片按按下快门时的设置定格。
 */
@Composable
internal fun BeautyPanel(
    vm: CameraViewModel,
    previewView: PreviewView?,
    mirrored: Boolean,
    onDismiss: () -> Unit,
) {
    val tc = todayColors()
    val context = LocalContext.current
    val settings by vm.beautySettings.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(initialTool(settings)) }

    // ---------- 对比预览（当前取景帧 × 当前美颜设置） ----------
    var compareBusy by remember { mutableStateOf(false) }
    var compareOrig by remember { mutableStateOf<Bitmap?>(null) }
    var compareAfter by remember { mutableStateOf<Bitmap?>(null) }
    var compareShowAfter by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun closeCompare() {
        val o = compareOrig
        val a = compareAfter
        compareOrig = null
        compareAfter = null
        if (a != null && a !== o) a.recycle()
        o?.recycle()
    }

    fun apply(next: BeautySettings) {
        vm.setBeautySettings(next.clamped())
    }

    fun startCompare() {
        if (compareBusy) return
        val current = settings
        if (!current.active) {
            toast(I18n.t("当前没有可对比的美颜效果"))
            return
        }
        val view = previewView
        if (view == null) {
            toast(I18n.t("暂时无法获取预览画面"))
            return
        }
        compareBusy = true
        scope.launch {
            val raw = runCatching { view.bitmap }.getOrNull()
            if (raw == null) {
                compareBusy = false
                toast(I18n.t("暂时无法获取预览画面"))
                return@launch
            }
            val pair = withContext(Dispatchers.Default) {
                runCatching { prepareCompare(raw, mirrored, current) }.getOrNull()
            }
            compareBusy = false
            if (pair == null) {
                if (!raw.isRecycled) raw.recycle()
                toast(I18n.t("暂时无法获取预览画面"))
            } else {
                closeCompare()
                compareOrig = pair.first
                compareAfter = pair.second
                compareShowAfter = true
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { closeCompare() }
    }

    // ---------- 面板本体 ----------
    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(tc.sheetBg)
                .navigationBarsPadding(),
        ) {
            // 金色会员权益条
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(tc.goldBg)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(width = 30.dp, height = 20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFF5A623)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "美",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    I18n.t("正在尊享会员权益：精细调整美颜"),
                    color = tc.goldText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            // 页签 + 保存
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 14.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BeautyTab(I18n.t("美颜"), selected = tab == 0) { tab = 0 }
                Spacer(Modifier.width(16.dp))
                BeautyTab(I18n.t("滤镜"), selected = tab == 1) { tab = 1 }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(tc.blueSolid)
                        .clickable {
                            toast(I18n.t("已保存美颜设置"))
                            onDismiss()
                        }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    Text(
                        I18n.t("保存"),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (tab == 0) {
                val sliderValue = when (tool) {
                    TOOL_SMOOTH -> settings.smooth
                    TOOL_WHITE -> settings.white
                    TOOL_SLIM -> settings.slim
                    else -> 0
                }
                Spacer(Modifier.height(2.dp))
                BeautySliderRow(
                    value = sliderValue,
                    enabled = tool == TOOL_SMOOTH || tool == TOOL_WHITE || tool == TOOL_SLIM,
                    onChange = { v ->
                        val next = when (tool) {
                            TOOL_SMOOTH -> settings.copy(smooth = v)
                            TOOL_WHITE -> settings.copy(white = v)
                            TOOL_SLIM -> settings.copy(slim = v)
                            else -> settings
                        }
                        apply(next)
                        if (tool != TOOL_NONE && next.smooth == 0 && next.white == 0 && next.slim == 0) {
                            tool = TOOL_NONE
                        }
                    },
                    onCompare = { startCompare() },
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BeautyToolItem(
                        icon = Icons.Default.Block,
                        label = I18n.t("无美颜"),
                        selected = tool == TOOL_NONE,
                        onClick = {
                            tool = TOOL_NONE
                            apply(settings.copy(smooth = 0, white = 0, slim = 0))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    BeautyToolItem(
                        icon = Icons.Default.AutoFixHigh,
                        label = I18n.t("一键美颜"),
                        selected = tool == TOOL_ONE_TAP,
                        onClick = {
                            tool = TOOL_SMOOTH
                            apply(
                                settings.copy(
                                    smooth = BeautySettings.ONE_TAP.smooth,
                                    white = BeautySettings.ONE_TAP.white,
                                    slim = BeautySettings.ONE_TAP.slim,
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(tc.divider),
                    )
                    BeautyToolItem(
                        icon = Icons.Default.FaceRetouchingNatural,
                        label = I18n.t("磨皮"),
                        selected = tool == TOOL_SMOOTH,
                        onClick = {
                            tool = TOOL_SMOOTH
                            if (settings.smooth == 0) apply(settings.copy(smooth = 40))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    BeautyToolItem(
                        icon = Icons.Default.WbSunny,
                        label = I18n.t("美白"),
                        selected = tool == TOOL_WHITE,
                        onClick = {
                            tool = TOOL_WHITE
                            if (settings.white == 0) apply(settings.copy(white = 40))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    BeautyToolItem(
                        icon = Icons.Default.Face,
                        label = I18n.t("瘦脸"),
                        selected = tool == TOOL_SLIM,
                        onClick = {
                            tool = TOOL_SLIM
                            if (settings.slim == 0) apply(settings.copy(slim = 40))
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in 0 until BeautyFilters.count) {
                        val selected = settings.filter == i
                        Column(
                            Modifier
                                .width(66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    apply(
                                        settings.copy(
                                            filter = i,
                                            filterStrength = if (settings.filterStrength == 0) 60 else settings.filterStrength,
                                        ),
                                    )
                                }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .border(
                                        2.dp,
                                        if (selected) tc.sheetBlue else Color.Transparent,
                                        CircleShape,
                                    )
                                    .padding(4.dp),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(filterSwatches.getOrElse(i) { filterSwatches[0] }),
                                        )
                                        .border(1.dp, tc.border, CircleShape),
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                I18n.t(BeautyFilters.names[i]),
                                color = if (selected) tc.sheetBlue else tc.ink,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (settings.filter != 0) {
                    BeautySliderRow(
                        value = settings.filterStrength,
                        enabled = true,
                        onChange = { v -> apply(settings.copy(filterStrength = v)) },
                        onCompare = { startCompare() },
                    )
                } else {
                    Text(
                        I18n.t("选择滤镜后可调节强度"),
                        color = tc.muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (compareBusy) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 120.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    Modifier.size(16.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(I18n.t("正在生成对比预览…"), color = Color.White, fontSize = 13.sp)
            }
        }
    }

    // ---------- 对比弹层 ----------
    val orig = compareOrig
    val after = compareAfter
    if (orig != null && after != null) {
        val showing = if (compareShowAfter) after else orig
        Dialog(
            onDismissRequest = { closeCompare() },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xEB000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { closeCompare() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val shownBitmap = remember(showing) { showing.asImageBitmap() }
                    Image(
                        bitmap = shownBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(
                                (showing.width.toFloat() / showing.height.coerceAtLeast(1)).coerceIn(0.4f, 2.5f),
                            )
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompareChip(I18n.t("原图"), selected = !compareShowAfter) {
                            compareShowAfter = false
                        }
                        Spacer(Modifier.width(14.dp))
                        CompareChip(I18n.t("效果"), selected = compareShowAfter) {
                            compareShowAfter = true
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        I18n.t("点击空白关闭"),
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

/** 把当前取景帧缩成小图并套上美颜设置，返回（原图, 美颜后）；原图由调用方负责回收 */
private fun prepareCompare(raw: Bitmap, mirrored: Boolean, settings: BeautySettings): Pair<Bitmap, Bitmap>? {
    val maxWidth = 560
    var cur = raw
    if (raw.width > maxWidth) {
        val s = maxWidth.toFloat() / raw.width
        val scaled = Bitmap.createScaledBitmap(
            raw,
            maxWidth,
            (raw.height * s).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== raw) raw.recycle()
        cur = scaled
    }
    if (mirrored) {
        val m = Matrix().apply { postScale(-1f, 1f) }
        val flipped = Bitmap.createBitmap(cur, 0, 0, cur.width, cur.height, m, true)
        if (flipped !== cur) cur.recycle()
        cur = flipped
    }
    val after = BeautyProcessor.apply(cur, settings)
    if (after === cur) return null
    return cur to after
}

@Composable
private fun BeautyTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val tc = todayColors()
    Column(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            color = if (selected) tc.ink else tc.subInk,
            fontSize = 17.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(20.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) tc.sheetBlue else Color.Transparent),
        )
    }
}

@Composable
private fun BeautySliderRow(
    value: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    onCompare: () -> Unit,
) {
    val tc = todayColors()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "$value",
                color = if (enabled) tc.ink else tc.muted,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
            )
            Slider(
                value = value.coerceIn(0, 100).toFloat(),
                onValueChange = { onChange(it.roundToInt()) },
                enabled = enabled,
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = tc.sheetBlue,
                    activeTrackColor = tc.sheetBlue,
                    inactiveTrackColor = tc.switchOffTrack,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                    disabledThumbColor = tc.faint,
                    disabledActiveTrackColor = tc.faint,
                    disabledInactiveTrackColor = tc.switchOffTrack,
                ),
                modifier = Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 4.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onCompare)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Compare,
                contentDescription = null,
                tint = tc.ink,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(I18n.t("对比"), color = tc.ink, fontSize = 13.sp)
        }
    }
}

@Composable
private fun BeautyToolItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (selected) tc.blueBg else tc.cardBg)
                .border(
                    1.5.dp,
                    if (selected) tc.sheetBlue else tc.border,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) tc.sheetBlue else tc.ink,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = if (selected) tc.ink else tc.subInk,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompareChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val tc = todayColors()
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) tc.blueSolid else Color(0x33FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

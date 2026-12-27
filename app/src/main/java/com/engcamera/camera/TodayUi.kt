package com.engcamera.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.engcamera.i18n.I18n
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 今日水印相机风格的主界面组件（顶栏 / 右侧竖排 / 同步水印条 / 快门行 / 底部 tab 栏）。
 * 细节按真机截图逐像素对齐（ref/device_probe/user_cmp/ 与 UI_SPEC.md）：
 *  - 顶栏：蓝色三横+闪电徽章菜单、描边闪电、盾形徽章「照片验真」绿胶囊、浅金底渐变钻石 VIP、取景框切换镜头
 *  - 右侧：仅选中档位有白圈（其他纯白字无圈无底），从大到小排列；广角 / 微距（小字+2x2格）/ 定位
 *  - 同步条：浅灰圆角条，右块「水印名 + 蓝底双人图标 + ›」整组居中
 *  - 快门行：左 36dp 缩略图 / 中 82dp 粗黑环快门 / 右「印」方框图标（无文字）；两侧距边一致
 *  - 底部：5 tab 等分整行，选中黑粗+黑点，拼图汇报蓝色高亮
 */
// 今日水印主界面配色统一走 TodayPalette.kt 的 todayColors()：
// 浅色对齐原版，暗色随应用主题切换为深色（v0.6.84 起整套主界面与底部面板支持暗色）。

private val RailTextShadow = Shadow(Color(0xB3000000), Offset(0f, 1.5f), blurRadius = 5f)
// 右侧竖排圆底（原版实测：普通档/广角 = 24dp 35% 黑圆底；选中 1x = 34dp 白圈 + 42% 黑圆底）
private val RailChipBg = Color(0x59000000)
private val RailChipSelectedBg = Color(0x69000000)

/** 主界面字号不跟随系统字体缩放（对齐今日水印相机：系统超大字号下布局不变形）。 */
@Composable
private fun fixedSp(base: Float): TextUnit = (base / LocalDensity.current.fontScale).sp

/** 顶部工具条：菜单、闪光灯、居中「照片验真」胶囊、右侧 VIP + 切换镜头。 */
@Composable
internal fun TodayTopBar(
    ui: CameraUiState,
    onMenu: () -> Unit,
    onFlash: () -> Unit,
    onVerify: () -> Unit,
    onVip: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    // 原版实测（1272×2772 @3.6875）：状态栏下内容高 40dp；图标/胶囊中心 cy≈58.2dp（垂直居中）。
    // 菜单中心 33.8dp、闪光灯 85dp、照片验真胶囊居中 98×28dp、VIP 胶囊 51×19dp（右缘 286.6dp）、
    // 切换镜头图标 28×29dp（中心 310.9dp）。
    Box(
        modifier
            .fillMaxWidth()
            .background(tc.topBarBg)
            .statusBarsPadding()
            .height(40.dp),
    ) {
        // 左：菜单（蓝色三横 + 右下蓝紫闪电徽章）
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 11.8.dp)
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onMenu),
            contentAlignment = Alignment.Center,
        ) {
            TodayMenuIcon(Modifier.size(width = 28.6.dp, height = 21.0.dp))
        }
        // 闪光灯（自绘：描边闪电；关闭态带斜杠）
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 63.dp)
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onFlash),
            contentAlignment = Alignment.Center,
        ) {
            TodayFlashIcon(
                mode = ui.flashIndex,
                tint = tc.ink,
                gapColor = tc.topBarBg,
                modifier = Modifier.size(27.dp),
            )
        }
        // 中：照片验真（浅绿胶囊 + 盾形绿徽章），高 28dp / 宽约 98dp / 字 12sp
        Row(
            Modifier
                .align(Alignment.Center)
                .offset(x = (-0.8).dp)
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tc.greenBg)
                .clickable(onClick = onVerify)
                .padding(start = 12.7.dp, end = 5.24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TodayVerifyBadge(Modifier.size(width = 15.73.dp, height = 16.81.dp))
            Spacer(Modifier.width(5.0.dp))
            Text(
                I18n.t("照片验真"),
                color = tc.green,
                fontSize = fixedSp(12.5f),
                fontWeight = FontWeight.W800,
                letterSpacing = fixedSp(-0.45f),
            )
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = tc.green,
                modifier = Modifier
                    .size(13.dp)
                    .offset(x = (-1.1).dp),
            )
        }
        // 右：VIP（浅金底胶囊 + 渐变钻石）+ 切换镜头（取景框）
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .height(19.2.dp)
                    .clip(RoundedCornerShape(9.6.dp))
                    .background(tc.goldBg)
                    .clickable(onClick = onVip)
                    .padding(start = 0.dp, end = 2.8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TodayVipDiamond(Modifier.size(width = 23.4.dp, height = 19.2.dp))
                Spacer(Modifier.width(2.4.dp))
                Text(
                    "VIP",
                    style = TextStyle(
                        color = tc.goldText,
                        fontSize = fixedSp(15.5f),
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = fixedSp(-1.35f),
                        lineHeight = fixedSp(15.5f),
                    ),
                )
            }
            Spacer(Modifier.width(2.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSwitchCamera),
                contentAlignment = Alignment.Center,
            ) {
                TodaySwitchCameraIcon(Modifier.size(width = 27.66.dp, height = 28.75.dp))
            }
        }
    }
}

/** 闪光灯图标：0 关闭（描边+斜杠）、1 自动（实心+A）、2 打开（实心）、3 常亮（手电筒）、4 夜景（月亮）。 */
@Composable
private fun TodayFlashIcon(
    mode: Int,
    tint: Color,
    gapColor: Color,
    modifier: Modifier = Modifier,
) {
    when (mode) {
        FLASH_MODE_TORCH -> {
            Icon(Icons.Default.FlashlightOn, contentDescription = null, tint = tint, modifier = modifier)
            return
        }
        FLASH_MODE_NIGHT -> {
            Icon(Icons.Default.DarkMode, contentDescription = null, tint = tint, modifier = modifier)
            return
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val sw = w * 0.085f
            val bolt = Path().apply {
                moveTo(w * 0.62f, h * 0.05f)
                lineTo(w * 0.22f, h * 0.56f)
                lineTo(w * 0.44f, h * 0.56f)
                lineTo(w * 0.36f, h * 0.95f)
                lineTo(w * 0.80f, h * 0.42f)
                lineTo(w * 0.56f, h * 0.42f)
                close()
            }
            if (mode == FLASH_MODE_OFF) {
                // 描边闪电
                drawPath(bolt, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // 斜杠：底色衬线把闪电轮廓断开，再画同色斜线
                val p1 = Offset(w * 0.14f, h * 0.12f)
                val p2 = Offset(w * 0.88f, h * 0.90f)
                drawLine(gapColor, p1, p2, sw * 2.3f, StrokeCap.Round)
                drawLine(tint, p1, p2, sw, StrokeCap.Round)
            } else {
                drawPath(bolt, tint)
            }
        }
        if (mode == FLASH_MODE_AUTO) {
            Text(
                "A",
                color = tint,
                fontSize = fixedSp(8f),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 2.dp),
            )
        }
    }
}

private data class FlashChoice(val mode: Int, val label: String)

private val flashChoices = listOf(
    FlashChoice(FLASH_MODE_OFF, "关闭"),
    FlashChoice(FLASH_MODE_AUTO, "自动"),
    FlashChoice(FLASH_MODE_ON, "打开"),
    FlashChoice(FLASH_MODE_TORCH, "常亮"),
    FlashChoice(FLASH_MODE_NIGHT, "夜景"),
)

/**
 * 闪光灯选择面板（v0.6.81，对齐今日水印相机）：顶栏下方白色圆角卡片，5 档横排。
 * 选中项图标与文字为蓝色（文字带蓝色圆角底、白字），未选中为墨色。
 */
@Composable
internal fun TodayFlashMenu(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = tc.cardBg,
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            flashChoices.forEach { choice ->
                val active = choice.mode == selected
                val tint = if (active) tc.blue else tc.ink
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(choice.mode) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TodayFlashIcon(
                        mode = choice.mode,
                        modifier = Modifier.size(27.dp),
                        tint = tint,
                        gapColor = tc.cardBg,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        I18n.t(choice.label),
                        color = if (active) Color.White else tc.ink,
                        fontSize = fixedSp(12f),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) tc.blueSolid else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** 菜单图标：三条直角蓝色横线（2.4dp）+ 右下角蓝紫渐变横六边形徽章（白闪电）。 */
@Composable
private fun TodayMenuIcon(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        // 设计稿基准 27.8 × 20.8dp（原版实测 bbox）
        val u = size.width / 27.8f
        val line = Color(0xFF4D8DFB)
        val sw = 2.35f * u
        val x0 = 0.6f * u
        drawLine(line, Offset(x0, 1.2f * u), Offset(23.6f * u, 1.2f * u), sw)
        drawLine(line, Offset(x0, 10.3f * u), Offset(14.2f * u, 10.3f * u), sw)
        drawLine(line, Offset(x0, 19.15f * u), Offset(15.9f * u, 19.15f * u), sw)
        // 徽章：横向六边形（平顶平底、左右尖），中心 (19.4, 13.0)dp，半宽 8.25 / 半高 7.6
        val cx = 19.4f * u
        val cy = 13.0f * u
        val a = 8.25f * u
        val b = 7.6f * u
        val hex = Path().apply {
            moveTo(cx - a * 0.5f, cy - b)
            lineTo(cx + a * 0.5f, cy - b)
            lineTo(cx + a, cy)
            lineTo(cx + a * 0.5f, cy + b)
            lineTo(cx - a * 0.5f, cy + b)
            lineTo(cx - a, cy)
            close()
        }
        drawPath(
            hex,
            Brush.linearGradient(
                colors = listOf(Color(0xFF6FA5FF), Color(0xFF5B6BFF)),
                start = Offset(cx - a, cy - b),
                end = Offset(cx + a, cy + b),
            ),
        )
        val bolt = Path().apply {
            moveTo(cx + 0.9f * u, cy - 5.4f * u)
            lineTo(cx - 3.4f * u, cy + 0.8f * u)
            lineTo(cx - 0.2f * u, cy + 0.8f * u)
            lineTo(cx - 0.9f * u, cy + 5.4f * u)
            lineTo(cx + 3.4f * u, cy - 0.7f * u)
            lineTo(cx + 0.3f * u, cy - 0.7f * u)
            close()
        }
        drawPath(bolt, Color.White)
    }
}

/** 「照片验真」盾形徽章：绿色盾牌 + 白色「验」字（按原版 58×62px 轮廓重建）。 */
@Composable
private fun TodayVerifyBadge(modifier: Modifier = Modifier) {
    val green = todayColors().greenSolid
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // 设计坐标 58 × 62（徽章墨迹外框），等比缩放
            val w = size.width / 58f
            val v = size.height / 62f
            val p = Path().apply {
                moveTo(28.5f * w, 0f)
                quadraticTo(12f * w, 1.5f * v, 0.2f * w, 8.2f * v)
                lineTo(1.6f * w, 40.5f * v)
                quadraticTo(9f * w, 51f * v, 28.5f * w, 61.6f * v)
                quadraticTo(48f * w, 51f * v, 56.4f * w, 40.5f * v)
                lineTo(57.8f * w, 8.2f * v)
                quadraticTo(45f * w, 1.5f * v, 28.5f * w, 0f)
                close()
            }
            drawPath(p, green)
        }
        Text(
            "验",
            style = TextStyle(
                color = Color.White,
                fontSize = fixedSp(8.8f),
                lineHeight = fixedSp(10f),
                fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.offset(x = (-0.3).dp, y = (-0.4).dp),
        )
    }
}

/** VIP 钻石：金色宝石（平顶 + 斜肩 + 底尖）+ 渐变切面 + 白色 V 高光（按原版 79×69px 实测重建）。 */
@Composable
private fun TodayVipDiamond(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        // 设计坐标：容器 86.3 × 70.8，宝石墨迹 79 × 69 左上留 (3.3, 0.6)
        val u = size.width / 86.3f
        val ox = 3.3f * u
        val oy = 0.6f * u
        fun px(x: Float) = ox + x * u
        fun py(y: Float) = oy + y * u
        val shape = Path().apply {
            moveTo(px(20f), py(0.8f))
            lineTo(px(59f), py(0.8f))
            lineTo(px(78.5f), py(20f))
            lineTo(px(40.5f), py(68.5f))
            lineTo(px(0.8f), py(20.5f))
            close()
        }
        drawPath(
            shape,
            Brush.linearGradient(
                colors = listOf(Color(0xFFFFF3C8), Color(0xFFF8D07E), Color(0xFFEEB552), Color(0xFFE19B36)),
                start = Offset(px(14f), py(0f)),
                end = Offset(px(58f), py(69f)),
            ),
        )
        // 顶部台面高光
        val table = Path().apply {
            moveTo(px(21f), py(1.6f))
            lineTo(px(58f), py(1.6f))
            lineTo(px(67f), py(11f))
            lineTo(px(13f), py(11.5f))
            close()
        }
        drawPath(table, Color.White.copy(alpha = 0.24f))
        // 左上切面高光
        val leftFacet = Path().apply {
            moveTo(px(0.8f), py(20.5f))
            lineTo(px(20f), py(0.8f))
            lineTo(px(13f), py(11.5f))
            lineTo(px(6.5f), py(20f))
            close()
        }
        drawPath(leftFacet, Color.White.copy(alpha = 0.22f))
        // 右下缘阴影（深金棕细线）
        val rim = Path().apply {
            moveTo(px(78.5f), py(20f))
            lineTo(px(40.5f), py(68.5f))
            lineTo(px(0.8f), py(20.5f))
        }
        drawPath(rim, Color(0x99C27A1A), style = Stroke(width = 2.0f * u, join = StrokeJoin.Round))
        // 左上缘高光
        val hi = Path().apply {
            moveTo(px(0.8f), py(20.5f))
            lineTo(px(20f), py(0.8f))
            lineTo(px(59f), py(0.8f))
        }
        drawPath(hi, Color(0x99FFFFFF), style = Stroke(width = 1.6f * u, join = StrokeJoin.Round))
        // 白色 V（粗圆头笔画）
        val vPath = Path().apply {
            moveTo(px(25f), py(18f))
            lineTo(px(38f), py(36f))
            lineTo(px(56.5f), py(16.5f))
        }
        drawPath(
            vPath,
            Color.White,
            style = Stroke(width = 9.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** 切换镜头：圆角取景框（上下缺口带斜尖）+ 中心镜头圆环（按原版 102×106px 实测重建）。 */
@Composable
private fun TodaySwitchCameraIcon(modifier: Modifier = Modifier) {
    val ink = todayColors().ink
    Canvas(modifier) {
        // 设计坐标：102 × 106（原版墨迹外框），等比缩放
        val u = size.width / 102f
        val sw = 7f * u
        val left = 3f * u
        val right = 98.5f * u
        val top = 14f * u
        val bottom = 91f * u
        val rc = 9f * u
        val strokeStyle = Stroke(width = sw, cap = StrokeCap.Butt, join = StrokeJoin.Round)
        // 左上大段：上边止于 X=50.5，绕左圆角、左边、左下圆角，底边止于 X=30
        val a = Path().apply {
            moveTo(50.5f * u, top)
            lineTo(left + rc, top)
            arcTo(Rect(left, top, left + 2 * rc, top + 2 * rc), 270f, -90f, false)
            lineTo(left, bottom - rc)
            arcTo(Rect(left, bottom - 2 * rc, left + 2 * rc, bottom), 180f, -90f, false)
            lineTo(30f * u, bottom)
        }
        drawPath(a, ink, style = strokeStyle)
        // 右下段：上边起于 X=67，绕右上圆角、右边、右下圆角，底边止于 X=51
        val b = Path().apply {
            moveTo(67f * u, top)
            lineTo(right - rc, top)
            arcTo(Rect(right - 2 * rc, top, right, top + 2 * rc), 270f, 90f, false)
            lineTo(right, bottom - rc)
            arcTo(Rect(right - 2 * rc, bottom - 2 * rc, right, bottom), 0f, 90f, false)
            lineTo(51f * u, bottom)
        }
        drawPath(b, ink, style = strokeStyle)
        // 中心镜头圆环（圆心 50.5,52.5，半径 17.6）
        drawCircle(ink, radius = 17.6f * u, center = Offset(50.5f * u, 52.5f * u), style = Stroke(sw))
        // 顶部缺口右端向右上翘起的斜尖
        val finTop = Path().apply {
            moveTo(76.8f * u, 0f)
            lineTo(67.3f * u, 14.5f * u)
            lineTo(80.5f * u, 14.5f * u)
            close()
        }
        drawPath(finTop, ink)
        // 底部缺口左端向左下伸出的斜尖
        val finBottom = Path().apply {
            moveTo(25f * u, 106f * u)
            lineTo(22.5f * u, 91.5f * u)
            lineTo(35.5f * u, 91.5f * u)
            close()
        }
        drawPath(finBottom, ink)
    }
}

/**
 * 缩放档位：与真机原版一致只列 2 与 1x（更大倍率交给双指捏合/双击）；
 * 更广视角由「广角」按钮负责。
 */
internal fun todayZoomPresets(min: Float, max: Float): List<Float> {
    val list = buildList {
        if (min <= 1.01f && max >= 0.99f) add(1f)
        if (min <= 2.01f && max >= 1.99f) add(2f)
    }
    return list.ifEmpty { listOf(maxOf(min, 1f)) }
}

private fun zoomLabel(v: Float): String =
    if (abs(v - 1f) < 0.01f) "1x" else if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

/**
 * 取景层右侧控件（今日水印风格，从上到下）：
 * 缩放档（大→小，仅选中项有白色圆环）→ 广角 → 微距 → 定位。
 * 广角 / 微距与缩放档同款深色圆底白字胶囊，生效时亮起白色细环；两键都真实切换镜头/变焦。
 */
@Composable
internal fun TodayRightRail(
    ui: CameraUiState,
    vm: CameraViewModel,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    Box(modifier.fillMaxSize()) {
        // 原版实测（1272×2772 @3.6875）：整列贴右下角（定位图标底距底栏 21~22dp，中心线距右边 23dp）：
        //   2 / 广角 = 24dp 半透明黑圆底 + 白字；1x 选中 = 34dp 白圈(1.6dp) + 圆底 + 大字；
        //   微距 = 与广角同款文字胶囊（v0.6.79 取代旧 2x2 方格图标）；定位 = 31dp 准星（无圆底）。
        // 相邻中心距：2→1x 42dp、1x→广角 42dp、广角→微距 42dp、微距→定位 64dp；定位槽位保持原版不变。
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val presets = todayZoomPresets(ui.zoomMin, ui.zoomMax).sortedDescending()
            val nearest = presets.minByOrNull { abs(it - ui.zoomRatio) }
            // 广角/微距模式生效时取消 1x 的选中环（此时档位相对主摄，不代表当前视野）
            val modeActive = ui.wideActive || ui.macroActive
            presets.forEach { v ->
                val selected = v == nearest && !modeActive
                // 槽位 34dp + 上下各 4dp → 相邻中心距 42dp
                Box(
                    Modifier
                        .padding(vertical = 4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { vm.setZoom(v) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(RailChipSelectedBg),
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .border(1.6.dp, Color.White, CircleShape),
                        )
                    } else {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(RailChipBg),
                        )
                    }
                    Text(
                        zoomLabel(v),
                        color = Color.White,
                        fontSize = fixedSp(if (selected) 14.5f else 12f),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            // 广角：主摄逻辑变焦拉到 0.67× 或切独立广角镜头；再次点击回主摄 1×
            if (ui.wideSupported) {
                TodayRailTextChip(
                    label = I18n.t("广角"),
                    active = ui.wideActive,
                    onClick = { vm.toggleWideMode() },
                )
            }
            // 微距：切最近对焦 3.5cm 的微距镜头；再次点击回主摄 1×
            if (ui.macroSupported) {
                TodayRailTextChip(
                    label = I18n.t("微距"),
                    active = ui.macroActive,
                    onClick = { vm.toggleMacroMode() },
                )
            }
            // 定位：31dp 准星图标（无圆底）；槽 42dp，距底 21dp（原版实测 22dp）
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier
                    .size(width = 34.dp, height = 42.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onLocate),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.MyLocation,
                    contentDescription = I18n.t("定位"),
                    tint = Color.White,
                    modifier = Modifier.size(31.dp),
                )
            }
        }
        // 录像中大号角标：红点 + 秒数（沿用旧 PreviewControls 的位置与行为）
        if (ui.recording) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB3000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(tc.red),
                )
                Spacer(Modifier.width(6.dp))
                Text("${ui.recordingSeconds}s", color = Color.White, fontSize = fixedSp(13f))
            }
        }
        BarcodeBubble(ui.bubble, onCopy = vm::copyBubble)
    }
}

/** 右栏文字按钮（广角 / 微距）：与缩放档同款半透明黑圆底 + 白色粗字；生效时亮起白色细环。 */
@Composable
private fun TodayRailTextChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (active) RailChipSelectedBg else RailChipBg)
                .then(if (active) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier),
        )
        Text(
            label,
            color = Color.White,
            fontSize = fixedSp(11f),
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * 同步条（今日水印风格）：左「● 同步」浅灰圆角块 ＋ 右 weight=1 水印名条
 * （名称 + 蓝底双人图标 + › 整组居中于灰条中）。
 */
@Composable
internal fun TodaySyncBar(
    title: String,
    badge: Int,
    onSync: () -> Unit,
    onWatermark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 7.dp)
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .width(76.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(tc.chipBg)
                .clickable(onClick = onSync),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF00CE6A)),
            )
            Spacer(Modifier.width(6.dp))
            Text(I18n.t("同步"), color = tc.ink, fontSize = fixedSp(16f))
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(tc.chipBg)
                .clickable(onClick = onWatermark),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    color = tc.ink,
                    fontSize = fixedSp(17f),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                // 蓝底双人图标（水印/团队标记）+ 未读红点角标
                Box(contentAlignment = Alignment.TopEnd) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tc.blueSolid),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.People,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (badge > 0) {
                        Box(
                            Modifier
                                .offset(x = 9.dp, y = (-5).dp)
                                .clip(CircleShape)
                                .background(tc.red)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (badge > 99) "99+" else badge.toString(),
                                color = Color.White,
                                fontSize = fixedSp(9f),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(2.dp))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = I18n.t("水印"),
                    tint = tc.iconMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * 快门行（今日水印风格）：左 38dp 圆角缩略图 / 中 82dp 白底粗黑环快门 / 右「印」方框图标（无文字）。
 * 缩略图与「印」距左右边缘一致（44dp），垂直居中。
 */
@Composable
internal fun TodayShutterRow(
    ui: CameraUiState,
    onOpenGallery: () -> Unit,
    onShutter: () -> Unit,
    onWatermark: () -> Unit,
    shutterEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    // 长按拍视频（v0.6.88）：为 null 时快门只响应点按
    onLongPressShutter: (() -> Unit)? = null,
    onShutterRelease: () -> Unit = {},
) {
    val tc = todayColors()
    val latestShutter by rememberUpdatedState(onShutter)
    val latestLongPress by rememberUpdatedState(onLongPressShutter)
    val latestRelease by rememberUpdatedState(onShutterRelease)
    val latestEnabled by rememberUpdatedState(shutterEnabled)
    Box(
        modifier
            .fillMaxWidth()
            .height(118.dp),
    ) {
        // 相册缩略图
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 48.dp)
                .size(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(tc.galleryBg)
                .border(1.dp, tc.galleryBorder, RoundedCornerShape(6.dp))
                .clickable(onClick = onOpenGallery),
            contentAlignment = Alignment.Center,
        ) {
            val latest = ui.latestMedia
            if (latest != null) {
                AsyncImage(
                    model = latest.uri,
                    contentDescription = I18n.t("相册"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.PhotoLibrary,
                    contentDescription = I18n.t("相册"),
                    tint = tc.galleryIcon,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        // 快门（80dp 白底粗黑环，环厚 7dp —— 原版实测 80dp / 7.05dp）
        Box(
            Modifier
                .align(Alignment.Center)
                .size(80.dp)
                .clip(CircleShape)
                .background(tc.shutterDisc)
                .border(7.dp, tc.shutterRing, CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (latestEnabled) latestShutter() },
                        onLongPress = {
                            if (latestEnabled) latestLongPress?.invoke()
                        },
                        onPress = {
                            tryAwaitRelease()
                            latestRelease()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // 录像模式：中心红点
            if (ui.videoMode) {
                Box(
                    Modifier
                        .size(if (ui.recording) 24.dp else 28.dp)
                        .clip(CircleShape)
                        .background(tc.red),
                )
            }
        }
        // 「印·水印」按钮（原版实测：29dp 方框 / 2.2dp #333 边 / 圆角 4.5dp，下方 12sp #444「水印」）
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 44.dp)
                .size(width = 44.dp, height = 64.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onWatermark),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(29.dp)
                        .border(2.2.dp, tc.printInk, RoundedCornerShape(4.5.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("印", color = tc.printInk, fontSize = fixedSp(17f), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(9.dp))
                // 显式行高：不继承主题 LocalTextStyle 的 lineHeight（否则标签行盒 ~24dp，印框被顶高、间距拉大）
                Text(
                    I18n.t("水印"),
                    color = tc.printLabel,
                    style = TextStyle(fontSize = fixedSp(12f), lineHeight = fixedSp(14f)),
                )
            }
        }
    }
}

/**
 * 底部功能 tab 栏（今日水印风格）：
 * 5 项等分整行；选中项黑色加粗 + 下方小黑点；「拼图汇报」为蓝色入口高亮。
 */
@Composable
internal fun TodayBottomTabs(
    selected: String,
    onEdit: () -> Unit,
    onVideo: () -> Unit,
    onPhoto: () -> Unit,
    onTaskFlow: () -> Unit,
    onPuzzle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    val tabs = listOf(
        "edit" to I18n.t("照片编辑"),
        "video" to I18n.t("视频"),
        "photo" to I18n.t("照片"),
        "task" to I18n.t("拍照流"),
        "puzzle" to I18n.t("拼图汇报"),
    )
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(start = 36.dp, end = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { (key, label) ->
                val sel = key == selected
                val puzzle = key == "puzzle"
                Column(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            when (key) {
                                "edit" -> onEdit()
                                "video" -> onVideo()
                                "photo" -> onPhoto()
                                "task" -> onTaskFlow()
                                else -> onPuzzle()
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        label,
                        fontSize = fixedSp(14.5f),
                        color = when {
                            sel -> tc.tabSelected
                            puzzle -> tc.tabBlue
                            else -> tc.subInk
                        },
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier
                            .size(5.dp)
                            .offset(y = (-6).dp)
                            .clip(CircleShape)
                            .background(if (sel) tc.tabSelected else Color.Transparent),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

/**
 * 今日水印相机风格的完整底栏：同步/水印条 + 快门行 + 底部 tab 栏。
 * [videoActive] 供 tab 栏选中态使用（拍照模式选中「照片」、录像模式选中「视频」）。
 */
@Composable
internal fun TodayBottomBar(
    ui: CameraUiState,
    title: String,
    badgeCount: Int,
    videoActive: Boolean,
    onOpenGallery: () -> Unit,
    onWatermark: () -> Unit,
    onSync: () -> Unit,
    onVideo: () -> Unit,
    onPhoto: () -> Unit,
    onTaskFlow: () -> Unit,
    onPuzzle: () -> Unit,
    onShutter: () -> Unit,
    modifier: Modifier = Modifier,
    // 长按拍视频（v0.6.88）：拍照模式下长按快门快速录像，松手停止
    longPressVideoEnabled: Boolean = false,
    onQuickRecordStart: () -> Unit = {},
    onQuickRecordStop: () -> Unit = {},
) {
    val tc = todayColors()
    var quickRecording by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .background(tc.bottomBarBg)
            .navigationBarsPadding(),
    ) {
        TodaySyncBar(
            title = title,
            badge = badgeCount,
            onSync = onSync,
            onWatermark = onWatermark,
        )
        // 原版实测：同步条底 → 快门行留 7dp 再进入 114dp 快门行（快门中心距底栏顶 112dp）
        Spacer(Modifier.height(7.dp))
        TodayShutterRow(
            ui = ui,
            onOpenGallery = onOpenGallery,
            onShutter = onShutter,
            onWatermark = onWatermark,
            shutterEnabled = !ui.capturing,
            // 拍照模式且开关开启时才响应长按；录像模式下长按无操作
            onLongPressShutter = if (longPressVideoEnabled) {
                {
                    if (!ui.videoMode && !ui.recording && !ui.capturing) {
                        quickRecording = true
                        onQuickRecordStart()
                    }
                }
            } else {
                null
            },
            onShutterRelease = {
                if (quickRecording) {
                    quickRecording = false
                    onQuickRecordStop()
                }
            },
        )
        TodayBottomTabs(
            selected = if (videoActive) "video" else "photo",
            onEdit = onOpenGallery,
            onVideo = onVideo,
            onPhoto = onPhoto,
            onTaskFlow = onTaskFlow,
            onPuzzle = onPuzzle,
        )
    }
}

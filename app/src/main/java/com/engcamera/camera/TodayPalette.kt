package com.engcamera.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.engcamera.ui.theme.LocalAppDarkTheme

/**
 * 今日水印主界面与底部面板（闪光灯面板 / 编辑水印 / 水印选择 / 选择地点）的配色表。
 * 浅色模式对齐今日水印相机原版（白底墨字）；暗色模式随应用主题切换为深色。
 *
 * 注意：压在取景画面上的浮层（镜头焦段圆底、录像角标等）仍走 Color.kt 的 Chrome* 系列，
 * 不在此表内（v87 定稿：取景器浮层恒深色）。
 */
@Immutable
internal data class TodayColors(
    val isDark: Boolean,
    /** 主界面顶栏底 */
    val topBarBg: Color,
    /** 主界面底栏容器底（同步条/快门行/页签栏所在） */
    val bottomBarBg: Color,
    /** 整页背景（水印设置页） */
    val pageBg: Color,
    /** 底部面板/弹层/整页面板底色 */
    val sheetBg: Color,
    /** 卡片、浮层卡片（闪光灯面板、设置卡片）底 */
    val cardBg: Color,
    /** 输入框 / 搜索框 / 标签块底 */
    val fieldBg: Color,
    /** 小圆角 chip 底 */
    val chipBg: Color,
    /** 主文字 */
    val ink: Color,
    /** 次文字、未选中页签、取消按钮、说明文字 */
    val subInk: Color,
    /** 占位提示文字 */
    val muted: Color,
    /** 箭头、清空小圆钮等弱图标 */
    val faint: Color,
    /** 同步条右箭头 / 水印按钮标签 */
    val iconMuted: Color,
    /** 分隔线 */
    val divider: Color,
    /** 描边 */
    val border: Color,
    /** 主操作蓝：文字/图标/描边（首页底栏、主按钮、选择地点） */
    val blue: Color,
    /** 主操作蓝：蓝底白字按钮/胶囊底（暗色下略压暗保证白字对比度） */
    val blueSolid: Color,
    /** 底部面板蓝：文字/图标/描边（编辑水印 / 水印选择） */
    val sheetBlue: Color,
    /** 底部面板蓝：蓝底白字按钮底（暗色下略压暗保证白字对比度） */
    val sheetBlueSolid: Color,
    /** 底部页签高亮蓝（拼图汇报） */
    val tabBlue: Color,
    /** 蓝色浅底（选中 chip / 自定义内容图标底） */
    val blueBg: Color,
    /** 照片验真绿（文字/图标） */
    val green: Color,
    /** 验真盾牌实底绿（上面压白字「验」，暗色下不取亮绿以免白字对比度不足） */
    val greenSolid: Color,
    val greenBg: Color,
    /** 水印卡片「分享」按钮绿 */
    val sheetGreen: Color,
    val goldText: Color,
    val goldBg: Color,
    val red: Color,
    /** 常去地点星标（未选中 / 选中） */
    val star: Color,
    val starOn: Color,
    /** 选中页签文字与下点 */
    val tabSelected: Color,
    /** 深色胶囊按钮底（设为团队水印 / 精选模板查看） */
    val promoBarBg: Color,
    /** 精选模板浮标卡片底与描边 */
    val promoCardBg: Color,
    val promoCardBorder: Color,
    /** 水印卡片缩略图衬底 */
    val thumbBg: Color,
    /** 主界面缩略图框 */
    val galleryBg: Color,
    val galleryBorder: Color,
    val galleryIcon: Color,
    /** 「印」方框按钮描边与文字 */
    val printInk: Color,
    val printLabel: Color,
    /** 快门圆盘与圆环 */
    val shutterDisc: Color,
    val shutterRing: Color,
    /** 开关（开启轨 / 关闭轨 / 关闭描边） */
    val switchOn: Color,
    val switchOffTrack: Color,
    val switchOffBorder: Color,
    /** 样式滑杆（已选轨 / 未选轨） */
    val sliderActive: Color,
    val sliderInactive: Color,
)

private val LightTodayColors = TodayColors(
    isDark = false,
    topBarBg = Color(0xFFFFFFFF),
    bottomBarBg = Color(0xFFF8FAFD),
    pageBg = Color(0xFFF5F5F7),
    sheetBg = Color(0xFFFFFFFF),
    cardBg = Color(0xFFFFFFFF),
    fieldBg = Color(0xFFF2F3F5),
    chipBg = Color(0xFFF2F3F5),
    ink = Color(0xFF1A1A1A),
    subInk = Color(0xFF94969E),
    muted = Color(0xFFB0B4BC),
    faint = Color(0xFFBFC3C9),
    iconMuted = Color(0xFF444444),
    divider = Color(0xFFF0F0F0),
    border = Color(0xFFE3E5E8),
    blue = Color(0xFF1E7BFF),
    blueSolid = Color(0xFF1E7BFF),
    sheetBlue = Color(0xFF0093FF),
    sheetBlueSolid = Color(0xFF0093FF),
    tabBlue = Color(0xFF2F80FF),
    blueBg = Color(0xFFEAF5FF),
    green = Color(0xFF159B41),
    greenSolid = Color(0xFF159B41),
    greenBg = Color(0xFFE3FFF1),
    sheetGreen = Color(0xFF07C160),
    goldText = Color(0xFF624114),
    goldBg = Color(0xFFFFF4DE),
    red = Color(0xFFE5484D),
    star = Color(0xFFC2C2C2),
    starOn = Color(0xFFFFB300),
    tabSelected = Color(0xFF111111),
    promoBarBg = Color(0xFF1A1A1A),
    promoCardBg = Color(0xFFE9EDF2),
    promoCardBorder = Color(0xFFFFFFFF),
    thumbBg = Color(0xFF8C9099),
    galleryBg = Color(0xFFEFF1F4),
    galleryBorder = Color(0xFF8A8A8A),
    galleryIcon = Color(0xFFB0B4BA),
    printInk = Color(0xFF333333),
    printLabel = Color(0xFF444444),
    shutterDisc = Color(0xFFFFFFFF),
    shutterRing = Color(0xFF1E1E1E),
    switchOn = Color(0xFF34C759),
    switchOffTrack = Color(0xFFE9E9EB),
    switchOffBorder = Color(0xFFDCDCE0),
    sliderActive = Color(0xFFD9DCE1),
    sliderInactive = Color(0xFFE6E8EC),
)

private val DarkTodayColors = TodayColors(
    isDark = true,
    topBarBg = Color(0xFF12151A),
    bottomBarBg = Color(0xFF12151A),
    pageBg = Color(0xFF0F1216),
    sheetBg = Color(0xFF161A20),
    cardBg = Color(0xFF1E232B),
    fieldBg = Color(0xFF252B34),
    chipBg = Color(0xFF252B34),
    ink = Color(0xFFE7E9EE),
    subInk = Color(0xFF9AA0AA),
    muted = Color(0xFF737B87),
    faint = Color(0xFF6A727E),
    iconMuted = Color(0xFFA6ADB8),
    divider = Color(0xFF262C35),
    border = Color(0xFF2F3641),
    blue = Color(0xFF4D9BFF),
    blueSolid = Color(0xFF1D6FE0),
    sheetBlue = Color(0xFF3FA9FF),
    sheetBlueSolid = Color(0xFF1478D8),
    tabBlue = Color(0xFF6BA6FF),
    blueBg = Color(0xFF17304F),
    green = Color(0xFF3DDC84),
    greenSolid = Color(0xFF17A152),
    greenBg = Color(0xFF12301F),
    sheetGreen = Color(0xFF0E9146),
    goldText = Color(0xFFF5C873),
    goldBg = Color(0xFF352A12),
    red = Color(0xFFF0565B),
    star = Color(0xFF6A727E),
    starOn = Color(0xFFFFB300),
    tabSelected = Color(0xFFFFFFFF),
    promoBarBg = Color(0xFF2E3540),
    promoCardBg = Color(0xFF232A33),
    promoCardBorder = Color(0xFF343C48),
    thumbBg = Color(0xFF454E5B),
    galleryBg = Color(0xFF252B34),
    galleryBorder = Color(0xFF4B5462),
    galleryIcon = Color(0xFF7C8490),
    printInk = Color(0xFFE7E9EE),
    printLabel = Color(0xFFA6ADB8),
    shutterDisc = Color(0xFFF2F3F5),
    shutterRing = Color(0xFF12151A),
    switchOn = Color(0xFF34C759),
    switchOffTrack = Color(0xFF3A414C),
    switchOffBorder = Color(0xFF4A525E),
    sliderActive = Color(0xFF3A424E),
    sliderInactive = Color(0xFF2A303A),
)

/** 当前主题下的今日配色：浅色 / 暗色由 LocalAppDarkTheme 决定。 */
@Composable
@ReadOnlyComposable
internal fun todayColors(): TodayColors = if (LocalAppDarkTheme.current) DarkTodayColors else LightTodayColors

/** 主界面/设置页统一字号：不跟随系统字体缩放，避免大字号下卡片文字截断、布局变形。 */
@Composable
@ReadOnlyComposable
internal fun fixedSp(base: Float): TextUnit = (base / LocalDensity.current.fontScale).sp

/** 主界面/设置页统一开关配色：绿色开启轨、白色滑块、浅灰关闭轨（与编辑水印面板一致）。 */
@Composable
internal fun todaySwitchColors(): SwitchColors {
    val tc = todayColors()
    return SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = tc.switchOn,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = tc.switchOffTrack,
        uncheckedBorderColor = tc.switchOffBorder,
    )
}

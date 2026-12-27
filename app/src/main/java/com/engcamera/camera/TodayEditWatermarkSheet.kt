package com.engcamera.camera

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.engcamera.data.DynamicValues
import com.engcamera.data.FieldType
import com.engcamera.data.WatermarkField
import com.engcamera.data.WatermarkState
import com.engcamera.data.WatermarkStyle
import com.engcamera.editor.rememberEditorPreview
import com.engcamera.i18n.I18n
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 今日水印相机风格「编辑水印」面板（操作逻辑对齐 2026-12-26 真机实测，截图见 ref/device_probe/jinri/）：
 *
 * 结构：叠加在「水印选择面板」之上的编辑层（返回/完成 回到水印列表）。
 * - LIST   编辑水印：右上黑色浮条「设为团队水印 ›」；标题「编辑水印」+ 🔍 + ✕；
 *          字段行（开关 + 名称/值 + 右箭头；品牌图行右侧缩略图+红点）；「+ 自定义内容」；
 *          「编辑有困难？联系我们 >」；底部「设置/另存为」+「完成」。
 * - FIELD  点字段行 → 整页就地编辑（不是弹窗、不是旧编辑器）：← 返回、置顶/高亮开关、
 *          标签块 + 内容输入框（时间/地点/天气留空即用实时值，占位显示实时值）、
 *          「+ 批量添加历史记录」、「保存」。保存时写回内容/高亮/置顶(挪到最前)。
 * - NEW_FIELD 「+ 自定义内容」→ 同一编辑页，标签块可输入标题，保存新增 CUSTOM 字段。
 * - SETTINGS 「设置/另存为」→ 水印设置：两张卡片「改颜色/大小/样式」「另存为新水印(可多个水印快速切换，水印不丢失)」。
 * - STYLE   「改颜色/大小/样式」→ 水印样式设置：取消 | 标题 | 保存；预览；水印样式/品牌图 tabs；
 *           不透明/半透明/全透明 预设；透明度/调大小/调宽窄 滑杆；文字色；主题色。
 *           「取消」回滚到进入前样式，「保存」保留。
 * 图片水印 / 导航二维码 这类非文本字段仍交给完整编辑器（onOpenAdvanced）。
 */

// 配色统一走 TodayPalette.kt 的 todayColors()：浅色对齐原版，暗色随应用主题。

private enum class EwView { LIST, FIELD, NEW_FIELD, SETTINGS, STYLE }

@Composable
internal fun TodayEditWatermarkSheet(
    visible: Boolean,
    state: WatermarkState,
    dynamic: DynamicValues,
    onToggleField: (String, Boolean) -> Unit,
    onSaveFieldEdit: (id: String, value: String, highlight: Boolean, pinTop: Boolean) -> Unit,
    onAddCustomField: (label: String, value: String, highlight: Boolean, pinTop: Boolean) -> Unit,
    onToggleLogo: (Boolean) -> Unit,
    onPickLogo: (android.net.Uri) -> Unit,
    onOpenAdvanced: () -> Unit,
    onSaveAsNew: (String) -> Unit,
    onStyleOverallOpacity: (Int) -> Unit,
    onStyleBgOpacity: (Int) -> Unit,
    onStyleWidthRatio: (Float) -> Unit,
    onStyleSizeScale: (Float) -> Unit,
    onStyleTextColor: (Long) -> Unit,
    onStyleAccentColor: (Long) -> Unit,
    onRestoreStyle: (WatermarkStyle) -> Unit,
    onSetTeam: () -> Unit,
    onHelp: () -> Unit,
    onBulkAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    var view by remember { mutableStateOf(EwView.LIST) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var styleEntry by remember { mutableStateOf<WatermarkStyle?>(null) }
    val logoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) onPickLogo(uri) }

    val editingField = editingId?.let { id -> state.fields.firstOrNull { it.id == id } }
    val curView = if (view == EwView.FIELD && editingField == null) EwView.LIST else view

    BackHandler {
        when (curView) {
            EwView.LIST -> onDismiss()
            EwView.FIELD, EwView.NEW_FIELD -> {
                editingId = null
                view = EwView.LIST
            }
            EwView.SETTINGS -> view = EwView.LIST
            EwView.STYLE -> {
                styleEntry?.let(onRestoreStyle)
                styleEntry = null
                view = EwView.SETTINGS
            }
        }
    }

    when (curView) {
        EwView.LIST -> EwListLayer(
            state = state,
            dynamic = dynamic,
            onToggleField = onToggleField,
            onToggleLogo = onToggleLogo,
            onPickLogo = {
                logoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onOpenAdvanced = onOpenAdvanced,
            onOpenField = { id ->
                editingId = id
                view = EwView.FIELD
            },
            onOpenNewField = {
                editingId = null
                view = EwView.NEW_FIELD
            },
            onOpenSettings = { view = EwView.SETTINGS },
            onSetTeam = onSetTeam,
            onHelp = onHelp,
            onDismiss = onDismiss,
        )

        EwView.FIELD -> EwFieldEditPage(
            field = editingField,
            dynamic = dynamic,
            onBack = {
                editingId = null
                view = EwView.LIST
            },
            onBulkAdd = onBulkAdd,
            onSave = { _, value, highlight, pinTop ->
                val id = editingId
                if (id != null) onSaveFieldEdit(id, value, highlight, pinTop)
                editingId = null
                view = EwView.LIST
            },
        )

        EwView.NEW_FIELD -> EwFieldEditPage(
            field = null,
            dynamic = dynamic,
            onBack = { view = EwView.LIST },
            onBulkAdd = onBulkAdd,
            onSave = { label, value, highlight, pinTop ->
                onAddCustomField(label, value, highlight, pinTop)
                view = EwView.LIST
            },
        )

        EwView.SETTINGS -> EwSettingsPage(
            onBack = { view = EwView.LIST },
            onOpenStyle = {
                styleEntry = state.style
                view = EwView.STYLE
            },
            onSaveAsNew = onSaveAsNew,
        )

        EwView.STYLE -> EwStylePage(
            state = state,
            dynamic = dynamic,
            onOverallOpacity = onStyleOverallOpacity,
            onBgOpacity = onStyleBgOpacity,
            onWidthRatio = onStyleWidthRatio,
            onSizeScale = onStyleSizeScale,
            onTextColor = onStyleTextColor,
            onAccentColor = onStyleAccentColor,
            onToggleLogo = onToggleLogo,
            onCancel = {
                styleEntry?.let(onRestoreStyle)
                styleEntry = null
                view = EwView.SETTINGS
            },
            onSave = {
                styleEntry = null
                view = EwView.SETTINGS
            },
        )
    }
}

// ============================== LIST：编辑水印 ==============================

@Composable
private fun EwListLayer(
    state: WatermarkState,
    dynamic: DynamicValues,
    onToggleField: (String, Boolean) -> Unit,
    onToggleLogo: (Boolean) -> Unit,
    onPickLogo: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenField: (String) -> Unit,
    onOpenNewField: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetTeam: () -> Unit,
    onHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tc = todayColors()
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val fields = remember(state.fields, q) {
        if (q.isEmpty()) state.fields
        else state.fields.filter {
            it.label.contains(q, ignoreCase = true) || it.value.contains(q, ignoreCase = true)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.88f),
        ) {
            // 黑色浮条「设为团队水印 ›」：压在白色面板上沿之外（右上）
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(end = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(tc.promoBarBg)
                        .clickable(onClick = onSetTeam)
                        .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(I18n.t("设为团队水印"), color = Color.White, fontSize = 13.sp)
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(tc.sheetBg)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                // 标题 + 🔍 ✕
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 4.dp)
                        .height(52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        I18n.t("编辑水印"),
                        color = tc.ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = I18n.t("搜索字段"),
                            tint = tc.ink,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = I18n.t("关闭"),
                            tint = tc.ink,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                }

                if (searchOpen) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                            .height(38.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tc.fieldBg)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = tc.subInk,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    I18n.t("搜索水印字段"),
                                    color = tc.muted,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = tc.ink, fontSize = 14.sp),
                                cursorBrush = SolidColor(tc.sheetBlue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = I18n.t("清空"),
                                tint = tc.subInk,
                                modifier = Modifier
                                    .size(17.dp)
                                    .clickable { query = "" },
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(1.dp).background(tc.divider))

                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    if (q.isEmpty()) {
                        item(key = "__logo__") {
                            EwLogoRow(
                                enabled = state.logoEnabled,
                                logoFile = state.logoFile,
                                onToggle = onToggleLogo,
                                onClick = onPickLogo,
                            )
                            EwDivider()
                        }
                    }
                    items(fields, key = { it.id }) { field ->
                        EwFieldRow(
                            title = ewFieldTitle(field, dynamic),
                            enabled = field.enabled,
                            onToggle = { on -> onToggleField(field.id, on) },
                            onClick = {
                                if (ewTextEditable(field)) onOpenField(field.id) else onOpenAdvanced()
                            },
                        )
                        EwDivider()
                    }
                    if (fields.isEmpty() && q.isNotEmpty()) {
                        item(key = "__empty__") {
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(I18n.t("没有找到匹配的字段"), color = tc.subInk, fontSize = 14.sp)
                            }
                        }
                    }
                    if (q.isEmpty()) {
                        // 「+ 自定义内容」
                        item(key = "__add__") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clickable(onClick = onOpenNewField)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(tc.blueBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        tint = tc.sheetBlue,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    I18n.t("自定义内容"),
                                    color = tc.sheetBlue,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        // 「打开原生水印编辑器」：保留完整编辑器入口（模板选项 / 图片水印 / 导航二维码等）
                        item(key = "__native_editor__") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clickable(onClick = onOpenAdvanced)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(tc.blueBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = tc.sheetBlue,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    I18n.t("打开原生水印编辑器"),
                                    color = tc.sheetBlue,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    // 「编辑有困难？联系我们 >」
                    item(key = "__help__") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(I18n.t("编辑有困难？"), color = tc.subInk, fontSize = 13.sp)
                            Text(
                                I18n.t("联系我们 >"),
                                color = tc.sheetBlue,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(onClick = onHelp)
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                // 底部按钮行：设置/另存为 + 完成
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .height(46.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tc.cardBg)
                            .border(1.dp, tc.border, RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(I18n.t("设置/另存为"), color = tc.ink, fontSize = 16.sp)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tc.sheetBlueSolid)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            I18n.t("完成"),
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EwLogoRow(
    enabled: Boolean,
    logoFile: String,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val tc = todayColors()
    val logoBmp = remember(logoFile) { com.engcamera.util.BrandLogo.current(logoFile) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(checked = enabled, onCheckedChange = onToggle, colors = ewSwitchColors())
        Spacer(Modifier.width(12.dp))
        Text(
            I18n.t("品牌图（logo）"),
            color = if (enabled) tc.ink else tc.subInk,
            fontSize = 16.sp,
            fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // 右侧缩略图：显示当前品牌图（无自定义图时显示应用默认图标）
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (logoBmp != null) Color.White else tc.fieldBg)
                .border(1.dp, tc.border, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (logoBmp != null && !logoBmp.isRecycled) {
                Image(
                    bitmap = logoBmp.asImageBitmap(),
                    contentDescription = I18n.t("品牌图"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Icon(
                    Icons.Default.Image,
                    contentDescription = I18n.t("品牌图"),
                    tint = if (enabled) tc.ink else tc.subInk,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun EwFieldRow(
    title: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val tc = todayColors()
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(checked = enabled, onCheckedChange = onToggle, colors = ewSwitchColors())
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            color = if (enabled) tc.ink else tc.subInk,
            fontSize = 16.sp,
            fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = tc.faint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ewSwitchColors(): SwitchColors = todaySwitchColors()

@Composable
private fun EwDivider() {
    val tc = todayColors()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp)
            .height(1.dp)
            .background(tc.divider),
    )
}

// ============================== FIELD / NEW_FIELD：就地字段编辑页 ==============================

@Composable
private fun EwFieldEditPage(
    field: WatermarkField?,
    dynamic: DynamicValues,
    onBack: () -> Unit,
    onBulkAdd: () -> Unit,
    onSave: (label: String, value: String, highlight: Boolean, pinTop: Boolean) -> Unit,
) {
    val tc = todayColors()
    val isNew = field == null
    var label by remember(field?.id) { mutableStateOf(field?.label ?: "") }
    var text by remember(field?.id) { mutableStateOf(field?.value ?: "") }
    var highlight by remember(field?.id) { mutableStateOf(field?.highlight ?: false) }
    var pinTop by remember(field?.id) { mutableStateOf(false) }

    val liveHint = when (field?.type) {
        FieldType.DATETIME -> dynamic.time
        FieldType.LOCATION -> dynamic.location
        FieldType.WEATHER -> dynamic.weather
        else -> null
    }
    val placeholder = liveHint?.takeIf { it.isNotBlank() } ?: I18n.t("请输入内容")

    Column(
        Modifier
            .fillMaxSize()
            .background(tc.sheetBg)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // 顶部：← 返回 | 置顶 / 高亮 开关
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = 4.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = I18n.t("返回"),
                    tint = tc.ink,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(I18n.t("置顶"), color = tc.ink, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Switch(checked = pinTop, onCheckedChange = { pinTop = it }, colors = ewSwitchColors())
            Spacer(Modifier.width(14.dp))
            Text(I18n.t("高亮"), color = tc.ink, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Switch(checked = highlight, onCheckedChange = { highlight = it }, colors = ewSwitchColors())
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tc.divider))

        // 标签块 + 内容输入框
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .height(46.dp)
                    .widthIn(min = 86.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(tc.fieldBg)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isNew) {
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (label.isEmpty()) {
                            Text(I18n.t("标题"), color = tc.muted, fontSize = 16.sp)
                        }
                        BasicTextField(
                            value = label,
                            onValueChange = { label = it },
                            singleLine = true,
                            textStyle = TextStyle(color = tc.ink, fontSize = 16.sp),
                            cursorBrush = SolidColor(tc.sheetBlue),
                            modifier = Modifier.widthIn(min = 56.dp),
                        )
                    }
                } else {
                    Text(
                        field!!.label,
                        color = tc.ink,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(tc.fieldBg)
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(
                            placeholder,
                            color = tc.muted,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = TextStyle(color = tc.ink, fontSize = 16.sp),
                        cursorBrush = SolidColor(tc.sheetBlue),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (text.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(tc.faint)
                            .clickable { text = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = I18n.t("清空"),
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
        if (liveHint != null) {
            Text(
                I18n.t("留空 = 自动使用实时拍摄值"),
                color = tc.subInk,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp),
            )
        }

        // 「+ 批量添加历史记录」
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onBulkAdd)
                .padding(top = 22.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = null,
                    tint = tc.sheetBlue,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(I18n.t("批量添加历史记录"), color = tc.sheetBlue, fontSize = 17.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(I18n.t("支持上传Excel，自动匹配填写"), color = tc.subInk, fontSize = 14.sp)
        }

        Spacer(Modifier.weight(1f))

        // 底部「保存」
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(tc.sheetBlueSolid)
                .clickable { onSave(label.trim(), text.trim(), highlight, pinTop) },
            contentAlignment = Alignment.Center,
        ) {
            Text(I18n.t("保存"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================== SETTINGS：水印设置 ==============================

@Composable
private fun EwSettingsPage(
    onBack: () -> Unit,
    onOpenStyle: () -> Unit,
    onSaveAsNew: (String) -> Unit,
) {
    val tc = todayColors()
    var saving by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(tc.pageBg).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = I18n.t("返回"),
                        tint = tc.ink,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    I18n.t("水印设置"),
                    color = tc.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(44.dp))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EwSettingCard(
                    icon = Icons.Default.Palette,
                    title = I18n.t("改颜色/大小/样式"),
                    subtitle = null,
                    onClick = onOpenStyle,
                )
                EwSettingCard(
                    icon = Icons.Default.Save,
                    title = I18n.t("另存为新水印"),
                    subtitle = I18n.t("可多个水印快速切换，水印不丢失"),
                    onClick = { saving = true },
                )
            }
        }

        if (saving) {
            var name by remember { mutableStateOf("") }
            BackHandler { saving = false }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x66000000))
                        .pointerInput(Unit) { detectTapGestures { saving = false } },
                )
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .imePadding()
                        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .background(tc.sheetBg)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            I18n.t("输入新水印名称"),
                            color = tc.ink,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { saving = false },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = I18n.t("关闭"),
                                tint = tc.ink,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(tc.fieldBg)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (name.isEmpty()) {
                                    Text(I18n.t("自定义水印"), color = tc.muted, fontSize = 17.sp)
                                }
                                BasicTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = tc.ink, fontSize = 17.sp),
                                    cursorBrush = SolidColor(tc.sheetBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focus),
                                )
                            }
                            if (name.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(tc.faint)
                                        .clickable { name = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = I18n.t("清空"),
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(tc.sheetBlueSolid)
                                .clickable {
                                    saving = false
                                    onSaveAsNew(name)
                                }
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                I18n.t("完成"),
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EwSettingCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val tc = todayColors()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tc.cardBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tc.ink, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = tc.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = tc.subInk, fontSize = 13.sp)
            }
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = tc.subInk,
            modifier = Modifier.size(22.dp),
        )
    }
}

// ============================== STYLE：水印样式设置 ==============================

@Composable
private fun EwStylePage(
    state: WatermarkState,
    dynamic: DynamicValues,
    onOverallOpacity: (Int) -> Unit,
    onBgOpacity: (Int) -> Unit,
    onWidthRatio: (Float) -> Unit,
    onSizeScale: (Float) -> Unit,
    onTextColor: (Long) -> Unit,
    onAccentColor: (Long) -> Unit,
    onToggleLogo: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val tc = todayColors()
    var tab by remember { mutableStateOf(0) }
    val style = state.style
    val baseStyle = remember(state.templateId) {
        com.engcamera.data.WatermarkTemplates.find(state.templateId)?.let { it.snapshot?.style ?: it.style }
    }
    val sizeScale = baseStyle?.takeIf { it.bodyFontSizeRatio > 0f }
        ?.let { (style.bodyFontSizeRatio / it.bodyFontSizeRatio).coerceIn(0.6f, 1.6f) } ?: 1f

    Column(
        Modifier
            .fillMaxSize()
            .background(tc.sheetBg)
            .statusBarsPadding(),
    ) {
        // 顶栏：取消 | 水印样式设置 | 保存
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                I18n.t("取消"),
                color = tc.ink,
                fontSize = 16.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Text(
                I18n.t("水印样式设置"),
                color = tc.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tc.sheetBlueSolid)
                    .clickable(onClick = onSave)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    I18n.t("保存"),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 预览区（用当前状态实时渲染水印块）
        Box(
            Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(Color(0xFF55585E)),
        ) {
            BoxWithConstraints(
                Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.roundToInt().coerceAtLeast(1)
                val block = rememberEditorPreview(state.copy(rotationDeg = 0f), widthPx, dynamic)
                if (block != null) {
                    block.glass?.let { glass ->
                        Image(
                            bitmap = glass.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Image(
                        bitmap = block.bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // 下半白面板
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(tc.sheetBg),
        ) {
            Row(
                Modifier.fillMaxWidth().height(48.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EwStyleTab(I18n.t("水印样式"), tab == 0) { tab = 0 }
                Spacer(Modifier.width(28.dp))
                EwStyleTab(I18n.t("品牌图"), tab == 1) { tab = 1 }
            }

            if (tab == 0) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding(),
                ) {
                    // 背景样式预设：不透明 / 半透明 / 全透明
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listOf(
                            100 to I18n.t("不透明"),
                            60 to I18n.t("半透明"),
                            0 to I18n.t("全透明"),
                        ).forEach { (bg, label) ->
                            val sel = abs(style.bgOpacity - bg) <= 12
                            key(bg) {
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onBgOpacity(bg) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(58.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xFF9A9EA6)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val previewState = remember(
                                            bg, style.layout, style.titleBgColor, style.bodyBgColor,
                                            style.accentColor, style.bodyFontSizeRatio, style.titleFontSizeRatio,
                                        ) {
                                            state.copy(style = style.copy(bgOpacity = bg))
                                        }
                                        BoxWithConstraints(
                                            Modifier.fillMaxSize().padding(6.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            val wpx = with(LocalDensity.current) {
                                                maxWidth.toPx()
                                            }.roundToInt().coerceAtLeast(1)
                                            val blk = rememberEditorPreview(previewState, wpx, dynamic)
                                            if (blk != null) {
                                                Image(
                                                    bitmap = blk.bitmap.asImageBitmap(),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                        if (sel) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.Center)
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(tc.sheetBlueSolid),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = I18n.t("已选中"),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                                            .background(if (sel) Color(0xFF2B2E33) else Color(0xFF3E4248))
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(label, color = Color.White, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    EwSliderRow(
                        label = I18n.t("透明度"),
                        value = style.overallOpacity.toFloat(),
                        valueText = "${style.overallOpacity}%",
                        range = 10f..100f,
                        onChange = { onOverallOpacity(it.roundToInt()) },
                    )
                    EwSliderRow(
                        label = I18n.t("调大小"),
                        value = sizeScale,
                        valueText = "${(sizeScale * 100).roundToInt()}%",
                        range = 0.6f..1.6f,
                        onChange = { onSizeScale(it) },
                    )
                    EwSliderRow(
                        label = I18n.t("调宽窄"),
                        value = style.maxWidthRatio,
                        valueText = "${(style.maxWidthRatio * 100).roundToInt()}%",
                        range = 0.3f..1f,
                        onChange = { onWidthRatio(it) },
                    )

                    Spacer(Modifier.height(6.dp))
                    // 文字色
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            I18n.t("文字色"),
                            color = tc.ink,
                            fontSize = 16.sp,
                            modifier = Modifier.width(64.dp),
                        )
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                0xFFFFD400L, 0xFFFF8A3DL, 0xFFFF7EB3L, 0xFF111111L, 0xFFFFFFFFL,
                            ).forEach { argb ->
                                val col = Color(argb)
                                val sel = style.bodyTextColor == argb
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (argb == 0xFFFFFFFFL) Color(0xFF6E727A) else Color(0xFFF1F2F4))
                                        .then(
                                            if (sel) Modifier.border(2.dp, tc.sheetBlue, RoundedCornerShape(6.dp)) else Modifier,
                                        )
                                        .clickable { onTextColor(argb) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("A", color = col, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    // 主题色
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            I18n.t("主题色"),
                            color = tc.ink,
                            fontSize = 16.sp,
                            modifier = Modifier.width(64.dp),
                        )
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                0xFF2F7CF6L, 0xFF2BC4C4L, 0xFF00B578L, 0xFFFF8A00L, 0xFFF0413EL, 0xFF8B5CF6L,
                                0xFF535E96L,
                            ).forEach { argb ->
                                val sel = (style.accentColor and 0xFFFFFFL) == (argb and 0xFFFFFFL)
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .clickable { onAccentColor(argb) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (sel) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = I18n.t("已选中"),
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                // 品牌图 tab
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().height(60.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            I18n.t("显示品牌图（logo）"),
                            color = tc.ink,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = state.logoEnabled,
                            onCheckedChange = onToggleLogo,
                            colors = ewSwitchColors(),
                        )
                    }
                    EwDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        I18n.t("logo 图片与位置的更多设置：回到编辑水印，点「品牌图（logo）」行进入完整编辑器"),
                        color = tc.subInk,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun EwStyleTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val tc = todayColors()
    Column(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            color = if (selected) tc.ink else tc.subInk,
            fontSize = 17.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(22.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) tc.sheetBlue else Color.Transparent),
        )
    }
}

@Composable
private fun EwSliderRow(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val tc = todayColors()
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            valueText,
            color = tc.sheetBlue,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = tc.ink, fontSize = 16.sp, modifier = Modifier.width(64.dp))
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = tc.sheetBlue,
                    activeTrackColor = tc.sliderActive,
                    inactiveTrackColor = tc.sliderInactive,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ============================== 工具函数 ==============================

/** 行标题：关 = 只显示字段名（灰）；开 = 「字段名：值摘要」（时间/位置/天气取实时动态值）。 */
private fun ewFieldTitle(field: WatermarkField, dynamic: DynamicValues): String {
    if (!field.enabled) return field.label
    val summary = when (field.type) {
        FieldType.DATETIME -> field.value.ifBlank { dynamic.time }
        FieldType.LOCATION -> field.value.ifBlank { dynamic.location }
        FieldType.WEATHER -> field.value.ifBlank { dynamic.weather }
        else -> field.value
    }.trim()
    return if (summary.isEmpty()) field.label else "${field.label}：$summary"
}

/** 可进就地文本编辑页的字段（图片水印 / 导航二维码仍交给完整编辑器）。 */
private fun ewTextEditable(field: WatermarkField): Boolean = when (field.type) {
    FieldType.IMAGE, FieldType.NAV_QR -> false
    else -> true
}

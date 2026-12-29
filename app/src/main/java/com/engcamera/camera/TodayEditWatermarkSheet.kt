package com.engcamera.camera

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.engcamera.data.DynamicValues
import com.engcamera.data.FieldType
import com.engcamera.data.WatermarkField
import com.engcamera.data.WatermarkState
import com.engcamera.data.WatermarkStyle
import com.engcamera.data.navigationUrl
import com.engcamera.editor.AddFieldHost
import com.engcamera.editor.AntiFakeDialogHost
import com.engcamera.editor.EditorViewModel
import com.engcamera.editor.FieldEditHost
import com.engcamera.editor.antiFakeRowState
import com.engcamera.editor.rememberEditorPreview
import com.engcamera.editor.summary
import com.engcamera.i18n.I18n
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 今日水印相机风格「编辑水印」面板（操作逻辑对齐 2026-12-26 真机实测，截图见 ref/device_probe/jinri/）：
 *
 * 结构：叠加在「水印选择面板」之上的编辑层（返回/完成 回到水印列表）。
 * - LIST   编辑水印：右上黑色浮条「设为团队水印 ›」；标题「编辑水印」+ 🔍 + ✕；
 *          字段行（开关 + 标题/副行/状态标签 + 删除 + 右箭头；长按拖动排序；品牌图行右侧缩略图）；
 *          「防伪码&品牌」行（紧贴计数字段下方，无计数字段时在末尾）；
 *          「+ 自定义内容」；「打开原生水印编辑器」；「编辑有困难？联系我们 >」；
 *          底部「设置/另存为」+「完成」。
 * - SETTINGS 「设置/另存为」→ 水印设置：两张卡片「改颜色/大小/样式」「另存为新水印(可多个水印快速切换，水印不丢失)」。
 * - STYLE   「改颜色/大小/样式」→ 水印样式设置：取消 | 标题 | 保存；预览；
 *           不透明/半透明/全透明 预设；透明度/调大小/调宽窄 滑杆；
 *           标题文字/正文文字、标题底色/正文底色、记录点颜色。
 *           「取消」回滚到进入前样式，「保存」保留。
 *
 * v0.9.6 收口（用户需求「跟原生水印编辑器同步，显示格式等等也要一致」）：
 * - 字段行展示口径统一走 [summary]（标题 / 副行 / 实时·自定义·规则·高亮标签 / 缺坐标警告），
 *   与原生 EditorScreen 的 FieldRow 同一份计算；
 * - 点任意字段行 → [FieldEditHost]：与原生编辑器共用同一套对话框（文字字段的时间格式/时间步进/
 *   天气刷新/字段高亮/历史记录/转图片、位置字段的搜索地点/地址层级/经纬度/持续定位、
 *   导航二维码、图片字段），读写同一个 EditorViewModel / 仓库状态；
 * - 「+ 自定义内容」→ [AddFieldHost]：与原生「添加字段」同一个对话框（文字 / 图片）；
 * - 「防伪码&品牌」行与对话框共享 native 的 antiFakeRowState / AntiFakeDialogHost；
 * - 删除、长按拖动排序、位置+导航二维码成组规则与原生一致。
 */

// 配色统一走 TodayPalette.kt 的 todayColors()：浅色对齐原版，暗色随应用主题。

private enum class EwView { LIST, SETTINGS, STYLE }

@Composable
internal fun TodayEditWatermarkSheet(
    visible: Boolean,
    state: WatermarkState,
    dynamic: DynamicValues,
    onOpenAdvanced: () -> Unit,
    onSaveAsNew: (String) -> Unit,
    onStyleOverallOpacity: (Int) -> Unit,
    onStyleBgOpacity: (Int) -> Unit,
    onStyleWidthRatio: (Float) -> Unit,
    onStyleSizeScale: (Float) -> Unit,
    onStyleTitleTextColor: (Long) -> Unit,
    onStyleBodyTextColor: (Long) -> Unit,
    onStyleTitleBgColor: (Long) -> Unit,
    onStyleBodyBgColor: (Long) -> Unit,
    onStyleRecDotColor: (Long) -> Unit,
    onRestoreStyle: (WatermarkStyle) -> Unit,
    onSetTeam: () -> Unit,
    onHelp: () -> Unit,
    onExitAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    // 字段编辑 / 新增 / 防伪码：与原生水印编辑器共用同一个 EditorViewModel 和同一套对话框，
    // 今日面板只保留自己的列表外观、设置页与样式页。
    val vm: EditorViewModel = viewModel()
    val groups by vm.projects.collectAsState()
    val continuousLocation = groups.currentEntry?.continuousLocation == true
    var view by remember { mutableStateOf(EwView.LIST) }
    var editingField by remember { mutableStateOf<WatermarkField?>(null) }
    var showAddField by remember { mutableStateOf(false) }
    var showAntiFakeDialog by remember { mutableStateOf(false) }
    var styleEntry by remember { mutableStateOf<WatermarkStyle?>(null) }
    val logoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) vm.setLogo(uri) }

    val locationField = state.fields.firstOrNull { it.type == FieldType.LOCATION }
    val hasNavPoint = remember(locationField, dynamic.navigationFix, state.style) {
        navigationUrl(locationField, dynamic, state.style) != null
    }

    BackHandler {
        when (view) {
            EwView.LIST -> onDismiss()
            EwView.SETTINGS -> view = EwView.LIST
            EwView.STYLE -> {
                styleEntry?.let(onRestoreStyle)
                styleEntry = null
                view = EwView.SETTINGS
            }
        }
    }

    when (view) {
        EwView.LIST -> EwListLayer(
            state = state,
            dynamic = dynamic,
            continuousLocation = continuousLocation,
            hasNavPoint = hasNavPoint,
            onToggleField = { id, on -> vm.setEnabled(id, on) },
            onEditField = { f -> editingField = f },
            onDeleteField = { id -> vm.remove(id) },
            onMoveField = { from, to -> vm.move(from, to) },
            onToggleLogo = { vm.setLogoEnabled(it) },
            onPickLogo = {
                logoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onOpenAntiFake = { showAntiFakeDialog = true },
            onToggleMarks = { on -> vm.setMarksEnabled(on) },
            onOpenAdvanced = onOpenAdvanced,
            onOpenAddField = { showAddField = true },
            onOpenSettings = { view = EwView.SETTINGS },
            onSetTeam = onSetTeam,
            onHelp = onHelp,
            onDismiss = onDismiss,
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
            onTitleTextColor = onStyleTitleTextColor,
            onBodyTextColor = onStyleBodyTextColor,
            onTitleBgColor = onStyleTitleBgColor,
            onBodyBgColor = onStyleBodyBgColor,
            onRecDotColor = onStyleRecDotColor,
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

    // ---------- 与原生编辑器共用的对话框（字段编辑 / 添加字段 / 防伪码&品牌） ----------
    FieldEditHost(
        field = editingField,
        state = state,
        dynamic = dynamic,
        photoValues = null,
        vm = vm,
        onClose = { editingField = null },
        onSaveAndExit = {
            editingField = null
            onExitAll()
        },
    )
    AddFieldHost(
        visible = showAddField,
        state = state,
        vm = vm,
        onDismiss = { showAddField = false },
        onSaveAndExit = {
            showAddField = false
            onExitAll()
        },
    )
    AntiFakeDialogHost(
        visible = showAntiFakeDialog,
        state = state,
        vm = vm,
        onDismiss = { showAntiFakeDialog = false },
    )
}

// ============================== LIST：编辑水印 ==============================

@Composable
private fun EwListLayer(
    state: WatermarkState,
    dynamic: DynamicValues,
    continuousLocation: Boolean,
    hasNavPoint: Boolean,
    onToggleField: (String, Boolean) -> Unit,
    onEditField: (WatermarkField) -> Unit,
    onDeleteField: (String) -> Unit,
    onMoveField: (Int, Int) -> Unit,
    onToggleLogo: (Boolean) -> Unit,
    onPickLogo: () -> Unit,
    onOpenAntiFake: () -> Unit,
    onToggleMarks: (Boolean) -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenAddField: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetTeam: () -> Unit,
    onHelp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tc = todayColors()
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    // 列表结构与原生编辑器同口径：位置字段与导航二维码绑成一组；无位置字段的导入模板保留独立二维码行。
    val listState = rememberLazyListState()
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val locationField = state.fields.firstOrNull { it.type == FieldType.LOCATION }
    val qrField = state.fields.firstOrNull { it.type == FieldType.NAV_QR }
    val attachedQr = qrField.takeIf { locationField != null }
    val fieldRows = remember(state.fields, attachedQr) {
        if (attachedQr == null) state.fields else state.fields.filterNot { it.id == attachedQr.id }
    }
    val rows = if (q.isEmpty()) fieldRows else state.fields
    val fields = remember(rows, q, state.style, hasNavPoint, continuousLocation, state.photoFooter) {
        if (q.isEmpty()) rows
        else rows.filter { f ->
            val s = f.summary(state.style, hasNavPoint, continuousLocation, state.photoFooter)
            s.title.contains(q, ignoreCase = true) || s.subtitle.contains(q, ignoreCase = true)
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

                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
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
                    itemsIndexed(fields, key = { _, f -> f.id }) { _, field ->
                        val isDragging = draggingId == field.id
                        // pointerInput 的 key 稳定（不随重组重启），闭包里必须经 rememberUpdatedState
                        // 取最新字段列表；也不能把 fields 放进 key（拖动排序中 move 会改列表，重启手势会断拖）。
                        val fieldsNow by rememberUpdatedState(state.fields)
                        val rowsNow by rememberUpdatedState(fieldRows)
                        val movement = if (isDragging) Modifier.zIndex(1f).graphicsLayer {
                            translationY = dragOffset
                            shadowElevation = 8.dp.toPx()
                        } else Modifier.animateItem(
                            fadeInSpec = null, placementSpec = androidx.compose.animation.core.tween(160), fadeOutSpec = null,
                        )
                        Column(movement) {
                            val s = field.summary(state.style, hasNavPoint, continuousLocation, state.photoFooter)
                            EwFieldRow(
                                title = s.title,
                                subtitle = s.subtitle,
                                enabled = field.enabled,
                                isTitleField = s.isTitleField,
                                autoTag = s.autoTag,
                                autoTagCustom = s.autoTagCustom,
                                highlightTag = s.highlightTag,
                                warning = s.warning,
                                elevated = isDragging,
                                onToggle = { on -> onToggleField(field.id, on) },
                                onClick = { onEditField(field) },
                                onDelete = if (field.type != FieldType.NAV_QR && field.deletable) {
                                    { onDeleteField(field.id) }
                                } else {
                                    null
                                },
                                leadingIcon = if (field.type == FieldType.NAV_QR) Icons.Default.QrCode2 else null,
                                modifier = if (q.isNotEmpty() || field.type == FieldType.NAV_QR) {
                                    Modifier
                                } else {
                                    Modifier.pointerInput(field.id, state.fields.size) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggingId = field.id
                                                dragOffset = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                if (draggingId != field.id) return@detectDragGesturesAfterLongPress
                                                dragOffset += amount.y
                                                val row = rowsNow.indexOfFirst { it.id == field.id }
                                                if (row < 0) return@detectDragGesturesAfterLongPress
                                                val step = if (dragOffset > 0) 1 else -1
                                                val next = rowsNow.getOrNull(row + step)
                                                    ?: return@detectDragGesturesAfterLongPress
                                                if (next.type == FieldType.NAV_QR) return@detectDragGesturesAfterLongPress
                                                // 只按稳定 id 读相邻项高度，位置与二维码、计数与防伪码都占两行。
                                                val rowH = listState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == next.id }?.size ?: size.height
                                                if (rowH <= 0 || abs(dragOffset) < rowH / 2f) {
                                                    return@detectDragGesturesAfterLongPress
                                                }
                                                val from = fieldsNow.indexOfFirst { it.id == field.id }
                                                var to = fieldsNow.indexOfFirst { it.id == next.id }
                                                if (from < 0 || to < 0) return@detectDragGesturesAfterLongPress
                                                if (step > 0 && next.type == FieldType.LOCATION &&
                                                    fieldsNow.getOrNull(to + 1)?.type == FieldType.NAV_QR
                                                ) to++
                                                onMoveField(from, to)
                                                dragOffset -= step * rowH
                                            },
                                            onDragEnd = {
                                                draggingId = null
                                                dragOffset = 0f
                                            },
                                            onDragCancel = {
                                                draggingId = null
                                                dragOffset = 0f
                                            },
                                        )
                                    }
                                },
                            )
                            if (q.isEmpty() && field.id == locationField?.id && attachedQr != null) {
                                val qs = attachedQr.summary(state.style, hasNavPoint, continuousLocation, state.photoFooter)
                                EwFieldRow(
                                    title = qs.title,
                                    subtitle = qs.subtitle,
                                    enabled = attachedQr.enabled,
                                    isTitleField = qs.isTitleField,
                                    autoTag = qs.autoTag,
                                    autoTagCustom = qs.autoTagCustom,
                                    highlightTag = qs.highlightTag,
                                    warning = qs.warning,
                                    elevated = isDragging,
                                    onToggle = { on -> onToggleField(attachedQr.id, on) },
                                    onClick = { onEditField(attachedQr) },
                                    leadingIcon = Icons.Default.QrCode2,
                                )
                            }
                            // 防伪码入口：紧贴在「计数」字段下方（与原生编辑器一致）
                            if (q.isEmpty() && field.type == FieldType.COUNT) {
                                EwAntiFakeRow(
                                    enabled = state.marksEnabled,
                                    antiFakeOn = state.antiFake,
                                    manualCode = state.antiFakeCode,
                                    badgeEnabled = state.brandBadge,
                                    watermarkTooHigh = !state.photoFooter && state.anchorY < 0.75f,
                                    onToggle = onToggleMarks,
                                    onOpen = onOpenAntiFake,
                                )
                            }
                            EwDivider()
                        }
                    }
                    // 兜底：模板没有「计数」字段时，防伪码入口放列表末尾
                    if (q.isEmpty() && state.fields.none { it.type == FieldType.COUNT }) {
                        item(key = "__antifake__") {
                            EwAntiFakeRow(
                                enabled = state.marksEnabled,
                                antiFakeOn = state.antiFake,
                                manualCode = state.antiFakeCode,
                                badgeEnabled = state.brandBadge,
                                watermarkTooHigh = !state.photoFooter && state.anchorY < 0.75f,
                                onToggle = onToggleMarks,
                                onOpen = onOpenAntiFake,
                            )
                            EwDivider()
                        }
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
                        // 「+ 自定义内容」→ 原生「添加字段」对话框（文字 / 图片）
                        item(key = "__add__") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clickable(onClick = onOpenAddField)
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
                        // 「打开原生水印编辑器」：保留完整编辑器入口（模板选项 / 9 宫格锚点 / 模板导入导出等）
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

/**
 * 今日风格的字段行：开关 + 标题 / 副行 + 状态标签（标题/实时/自定义/规则/高亮）+ 删除 + 右箭头。
 * 行内容全部来自共享的 [summary]，与原生编辑器 FieldRow 显示口径一致；外层 [modifier] 承载长按拖动。
 */
@Composable
private fun EwFieldRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isTitleField: Boolean = false,
    autoTag: String? = null,
    autoTagCustom: Boolean = false,
    highlightTag: Boolean = false,
    warning: Boolean = false,
    elevated: Boolean = false,
    leadingIcon: ImageVector? = null,
    onDelete: (() -> Unit)? = null,
) {
    val tc = todayColors()
    Row(
        modifier
            .fillMaxWidth()
            .background(if (elevated) tc.cardBg else Color.Transparent)
            .padding(start = 14.dp, end = if (onDelete != null) 2.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(checked = enabled, onCheckedChange = onToggle, colors = ewSwitchColors())
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (leadingIcon != null) {
                        Icon(
                            leadingIcon,
                            contentDescription = null,
                            tint = if (enabled) tc.sheetBlue else tc.faint,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        title,
                        color = if (enabled) tc.ink else tc.subInk,
                        fontSize = 16.sp,
                        fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isTitleField) EwTag(I18n.t("标题"))
                    if (autoTag != null) EwTag(autoTag, custom = autoTagCustom)
                    if (highlightTag) EwTag(I18n.t("高亮"))
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    color = if (warning) tc.red else tc.subInk,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onDelete != null) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = I18n.t("删除字段"),
                    tint = tc.faint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = tc.faint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 字段状态小标签（标题 / 实时 / 自定义 / 规则 / 高亮），口径与原生 FieldTag 一致，配色走今日色板。 */
@Composable
private fun EwTag(text: String, custom: Boolean = false) {
    val tc = todayColors()
    Text(
        text,
        color = if (custom) tc.goldText else tc.sheetBlue,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(start = 5.dp)
            .background(if (custom) tc.goldBg else tc.blueBg, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

/**
 * 「防伪码&品牌」行（今日风格）：文案与警告来自原生共享的 [antiFakeRowState]，
 * 点开走原生共享的 [AntiFakeDialogHost]。
 */
@Composable
private fun EwAntiFakeRow(
    enabled: Boolean,
    antiFakeOn: Boolean,
    manualCode: String,
    badgeEnabled: Boolean,
    watermarkTooHigh: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val s = antiFakeRowState(enabled, antiFakeOn, manualCode, badgeEnabled, watermarkTooHigh)
    EwFieldRow(
        title = I18n.t("防伪码&品牌"),
        subtitle = s.subtitle,
        enabled = enabled,
        onToggle = onToggle,
        onClick = onOpen,
        warning = s.warning,
        leadingIcon = Icons.Default.VerifiedUser,
    )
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
    onTitleTextColor: (Long) -> Unit,
    onBodyTextColor: (Long) -> Unit,
    onTitleBgColor: (Long) -> Unit,
    onBodyBgColor: (Long) -> Unit,
    onRecDotColor: (Long) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val tc = todayColors()
    val style = state.style
    val hasRecDot = remember(state.templateId) {
        val tpl = com.engcamera.data.WatermarkTemplates.find(state.templateId)
        tpl == null || tpl.options.any { it.key == "recDot" }
    }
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

        // 下半白面板（已去掉「水印样式 / 品牌图」双页签，品牌图入口仍在编辑水印列表）
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(tc.sheetBg),
        ) {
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
                                        val previewState = state.copy(style = style.copy(bgOpacity = bg))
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
                    EwColorSwatchRow(
                        label = I18n.t("标题文字"),
                        colors = EW_TEXT_COLORS,
                        selected = style.titleTextColor,
                        roundedSquare = true,
                        onPick = onTitleTextColor,
                    )
                    EwColorSwatchRow(
                        label = I18n.t("正文文字"),
                        colors = EW_TEXT_COLORS,
                        selected = style.bodyTextColor,
                        roundedSquare = true,
                        onPick = onBodyTextColor,
                    )
                    EwColorSwatchRow(
                        label = I18n.t("标题底色"),
                        colors = EW_BG_COLORS,
                        selected = style.titleBgColor,
                        roundedSquare = false,
                        onPick = onTitleBgColor,
                    )
                    EwColorSwatchRow(
                        label = I18n.t("正文底色"),
                        colors = EW_BG_COLORS,
                        selected = style.bodyBgColor,
                        roundedSquare = false,
                        onPick = onBodyBgColor,
                    )
                    if (hasRecDot) {
                        EwColorSwatchRow(
                            label = I18n.t("记录点"),
                            colors = EW_DOT_COLORS,
                            selected = style.recDotColor,
                            roundedSquare = false,
                            onPick = onRecDotColor,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private val EW_TEXT_COLORS = listOf(
    0xFFFFD400L, 0xFFFF8A3DL, 0xFFFF7EB3L, 0xFF111111L, 0xFFFFFFFFL,
)
// 底色色板：7 色（含用户指定的 #535E96），等宽均分铺满一行，无需横向滚动即可全部看到
private val EW_BG_COLORS = listOf(
    0xFF2F7CF6L, 0xFF2BC4C4L, 0xFF00B578L, 0xFFFF8A00L, 0xFFF0413EL, 0xFF8B5CF6L, 0xFF535E96L,
)
private val EW_DOT_COLORS = listOf(
    0xFFFFC107L, 0xFFF0413EL, 0xFFFF8A00L, 0xFF00B578L, 0xFF2F7CF6L, 0xFF8B5CF6L, 0xFFFFFFFFL,
)

/**
 * 颜色调节行：左侧 4 字标题 + 右侧色块（等宽均分，7 色也能一屏全显）。
 * [roundedSquare] = true 画白底「A」字块（文字色）；false 画圆形色块（底色 / 记录点）。
 */
@Composable
private fun EwColorSwatchRow(
    label: String,
    colors: List<Long>,
    selected: Long,
    roundedSquare: Boolean,
    onPick: (Long) -> Unit,
) {
    val tc = todayColors()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = tc.ink,
            fontSize = 15.sp,
            modifier = Modifier.width(64.dp),
        )
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            colors.forEach { argb ->
                val col = Color(argb)
                val sel = (selected and 0xFFFFFFL) == (argb and 0xFFFFFFL)
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onPick(argb) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (roundedSquare) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (argb == 0xFFFFFFFFL) Color(0xFF6E727A) else Color(0xFFF1F2F4))
                                .then(
                                    if (sel) Modifier.border(2.dp, tc.sheetBlue, RoundedCornerShape(6.dp)) else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("A", color = col, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(col)
                                .then(
                                    if (sel) Modifier.border(2.dp, tc.sheetBlue, CircleShape) else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sel) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = I18n.t("已选中"),
                                    tint = if (col.luminance() > 0.6f) Color.Black else Color.White,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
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

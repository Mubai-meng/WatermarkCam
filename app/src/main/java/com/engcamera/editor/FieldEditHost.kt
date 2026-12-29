package com.engcamera.editor

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.engcamera.data.DynamicValues
import com.engcamera.data.FieldType
import com.engcamera.data.TemplateBackend
import com.engcamera.data.WatermarkField
import com.engcamera.data.WatermarkState
import com.engcamera.data.WatermarkTemplates
import com.engcamera.data.navigationUrl
import com.engcamera.i18n.I18n
import com.engcamera.util.TimeFormat

/** 支持品牌 logo 的布局（用户需求 2026-11-04：仅 4 款工作类模板） */
internal val LOGO_LAYOUTS = setOf("CLASSIC", "TODAY_CARD", "MARK_CARD", "MARK_CARD_LIGHT")

/**
 * 定位真的拿不到（区别于"定位中…"：刷新正在进行，马上可能有结果，不该闪提示）。
 */
internal fun isLocationUnavailable(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty()) return true
    return t.startsWith(I18n.t("未获取定位")) || t.startsWith("未获取定位")
}

/**
 * 字段编辑对话框调度（v0.9.6 收口）：原生水印编辑器与今日风格「编辑水印」面板共用同一份实现。
 *
 * 按字段类型分发：
 * - NAV_QR → [NavigationQrDialog]
 * - LOCATION → [LocationFieldDialog]（搜索地点 / 地址层级 / 经纬度 / 持续定位）
 * - IMAGE → [AddFieldDialog] 图片形态（含「重置」转回文字字段）
 * - 其他文字字段 → [EditFieldDialog]（时间格式/时间步进/天气刷新/计数/字段高亮/图片转换等）
 *
 * 「添加图片」就地转图片字段的中间态（选好的图 + 原文字字段）、定位权限申请与提示也在
 * 这里管理，两端行为因此完全一致。
 *
 * @param field 正在编辑的字段；null = 没有打开对话框
 * @param onClose 收起当前对话框（取消 / 确定 / 重置之后）
 * @param onSaveAndExit 「确定并保存」：原生编辑器退出编辑面板；今日面板留在列表
 * @param resetAll 外部要求立刻收起全部对话框（原生编辑器退出时清残留窗口）
 */
@Composable
internal fun FieldEditHost(
    field: WatermarkField?,
    state: WatermarkState,
    dynamic: DynamicValues,
    photoValues: DynamicValues?,
    vm: EditorViewModel,
    onClose: () -> Unit,
    onSaveAndExit: () -> Unit,
    resetAll: Boolean = false,
) {
    val context = LocalContext.current
    // 普通字段「添加图片」→ 就地转成图片字段的中间态：原文字字段 + 已选好但还没存盘的相册图
    var convertingFromText by remember { mutableStateOf<WatermarkField?>(null) }
    var pendingImagePick by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(resetAll) {
        if (resetAll) {
            convertingFromText = null
            pendingImagePick = null
        }
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openLocationSettings() {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun hasPreciseLocation() = androidx.core.content.ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    var preciseLocationGranted by remember { mutableStateOf(hasPreciseLocation()) }
    var requestingPrecision by remember { mutableStateOf(false) }

    // 位置字段编辑里的"去授权"：先重新申请（首次拒绝后系统不再弹窗），仍拒绝就跳应用设置
    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        preciseLocationGranted = hasPreciseLocation()
        // 仅授予大致位置时，系统可能直接返回已有授权而不再弹出精确位置选项。
        if (!ok || (requestingPrecision && !preciseLocationGranted)) openAppSettings()
        else vm.refreshLocation()
        requestingPrecision = false
    }
    // 回到前台时重新读一次精确位置授权（可能刚在系统设置里改过）
    LifecycleResumeEffect(Unit) {
        preciseLocationGranted = hasPreciseLocation()
        onPauseOrDispose { }
    }

    val autoLocation by vm.locationText.collectAsState()
    val refreshingLocation by vm.refreshingLocation.collectAsState()
    val refreshingWeather by vm.refreshingWeather.collectAsState()
    // 失败诊断（v0.6.35）：错误码/超时原因，追加在自动定位/自动天气后面红字显示
    val locationError by vm.locationError.collectAsState()
    val weatherError by vm.weatherError.collectAsState()
    val fieldHistory by vm.fieldHistory.collectAsState()
    val locDenied by vm.locationPermissionDenied.collectAsState()
    val locDisabled by vm.locationServiceDisabled.collectAsState()
    val groups by vm.projects.collectAsState()
    val continuousLocation = photoValues == null && groups.currentEntry?.continuousLocation == true

    // 位置字段编辑对话框里的定位提示：与相机页提示条同一套判断，能定位就不显示
    val locationHintText: String? = when {
        locDenied -> I18n.t("未获得定位权限，水印位置将无法自动填写")
        locDisabled -> I18n.t("系统定位服务未开启，水印位置将无法自动填写")
        // 权限与开关都正常但拿不到点（室内/无 GMS/系统限制）：也给一行提示
        // 刷新中的"定位中…"不算失败（马上就有结果，别闪一下提示）
        isLocationUnavailable(autoLocation) -> I18n.t("暂时无法获取定位，可点下方「刷新定位」重试")
        else -> null
    }
    val locationHintAction: String? = when {
        locDenied -> I18n.t("去授权")
        locDisabled -> I18n.t("去开启")
        else -> null
    }
    fun requestLocationPermission(precise: Boolean) {
        requestingPrecision = precise
        locationPermLauncher.launch(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ))
    }
    val onLocationHintAction: () -> Unit = {
        when {
            locDenied -> requestLocationPermission(precise = false)
            locDisabled -> openLocationSettings()
        }
    }

    val locationField = state.fields.firstOrNull { it.type == FieldType.LOCATION }
    val hasNavPoint = remember(locationField, dynamic.navigationFix, state.style) {
        navigationUrl(locationField, dynamic, state.style) != null
    }

    val current = field
    if (current != null && current.type == FieldType.NAV_QR) {
        val custom = locationField?.customCoordinates != null
        val manual = locationField?.pickedAddress != null || !locationField?.value.isNullOrBlank()
        NavigationQrDialog(
            photoFooter = state.photoFooter,
            field = current,
            locationStatus = {
                if (hasNavPoint) {
                    Text(
                        I18n.t(when {
                            custom -> "使用自定义经纬度"
                            manual -> "使用已选地点"
                            else -> "使用拍摄位置"
                        }) + " · " + I18n.t("扫码可读坐标"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    LocationHintInline(
                        text = I18n.t(when {
                            custom -> "自定义坐标无法用于导航，请在「位置」中修改"
                            manual || photoValues != null -> "无坐标，请在「位置」中自定义经纬度或搜索地点"
                            else -> "无坐标，暂不生成二维码"
                        }),
                        action = if (custom || manual || photoValues != null) null else locationHintAction ?: I18n.t("刷新定位"),
                        onAction = { if (locationHintAction != null) onLocationHintAction() else vm.refreshLocation() },
                    )
                }
            },
            onDismiss = onClose,
            onConfirm = { position, style ->
                vm.updateNavigationQr(current.id, position, style)
                onClose()
            },
        )
    } else if (current != null && current.type == FieldType.LOCATION) {
        LocationFieldDialog(
            field = current, initialStyle = state.style, dynamic = dynamic,
            frozen = photoValues != null, busy = refreshingLocation,
            initialContinuousLocation = continuousLocation, preciseLocationGranted = preciseLocationGranted,
            onRequestPrecision = { requestLocationPermission(precise = true) },
            hint = locationHintText, hintAction = locationHintAction, error = locationError,
            onHint = onLocationHintAction, onRefresh = vm::refreshLocation,
            onDismiss = onClose,
            onApply = { edited, options, reset, save, continuous ->
                vm.updateField(edited.id, edited.label, edited.value, edited.isTitle,
                    enable = !reset, pickedAddress = edited.pickedAddress, locationStyle = options,
                    customCoordinates = edited.customCoordinates, continuousLocation = continuous)
                onClose()
                if (save) onSaveAndExit()
            },
        )
    } else if (current != null && current.type != FieldType.IMAGE) {
        EditFieldDialog(
            field = current,
            history = (fieldHistory[current.label] ?: emptyList()).reversed(),
            autoWeather = dynamic.weather, frozen = photoValues != null,
            refreshingWeather = photoValues == null && refreshingWeather,
            // 失败诊断（v0.6.35）：有错误时追加在原值后面红字显示，旧值仍可见
            weatherError = if (photoValues == null) weatherError else "",
            currentTime = dynamic.time,
            weatherEmojiOn = state.style.weatherEmoji,
            onWeatherEmojiChange = { vm.setTemplateSwitch("weatherEmoji", it) },
            onRefreshWeather = { vm.refreshWeather() },
            // 时间格式（v0.6.18）：打卡/巡逻/马克工作等固定版式模板不显示选择器
            timeFormatSupported = TimeFormat.supported(state.style.layout),
            timeFormat = state.style.timeFormat,
            onTimeFormatChange = { vm.setTimeFormat(it) },
            // 品牌 logo（v0.6.16）：仅 4 款工作模板的标题字段显示三元素（开关/选择/重置）
            logoSupported = state.style.layout in LOGO_LAYOUTS,
            logoEnabled = state.logoEnabled,
            logoFile = state.logoFile,
            logoSize = state.style.logoSize,
            onLogoEnabledChange = { vm.setLogoEnabled(it) },
            onPickLogo = { uri -> vm.setLogo(uri) },
            onResetLogo = { vm.resetLogo() },
            onLogoSizeChange = { vm.setTemplateScalar("logoSize", it) },
            // 字段高亮（v0.6.66）：入口只在普通文字字段（deletable）出现；
            // 网页模板走 HTML 渲染，首批不支持（按钮置灰）
            highlightSupported = WatermarkTemplates.find(state.templateId)?.backend
                ?.let { it == TemplateBackend.NATIVE } ?: true,
            templateStyle = state.style,
            previewState = state,
            previewDynamic = dynamic,
            onHighlightChange = { on, preset, scale, glow, color, persist ->
                vm.setFieldHighlight(current.id, on, preset, scale, glow, color, persist)
            },
            onDismiss = onClose,
            onConfirm = { label, value, isTitle, step ->
                vm.updateField(current.id, label, value, isTitle, timeStep = step)
                onClose()
            },
            onConfirmAndSave = { label, value, isTitle, step ->
                vm.updateField(current.id, label, value, isTitle, timeStep = step)
                onClose()
                onSaveAndExit()
            },
            onResetField = { label, value, isTitle ->
                // 重置不算"主动编辑"：不自动打开字段开关（用户需求 2026-11-04）
                vm.updateField(current.id, label, value, isTitle, enable = false)
                onClose()
            },
            onPickImage = { uri, draft ->
                // 关掉文字对话框，转由图片对话框接管（图片字段的编辑/新增统一走那条路径）
                convertingFromText = draft
                pendingImagePick = uri
                onClose()
            },
        )
    }

    // 图片字段对话框：编辑已有图片字段，或普通字段「添加图片」后就地转换（v0.6.63）
    val imageField = when {
        current == null -> convertingFromText
        current.type == FieldType.IMAGE -> current
        else -> null
    }
    if (imageField != null) {
        val converting = current?.type != FieldType.IMAGE
        AddFieldDialog(
            photoFooter = state.photoFooter,
            onDismiss = {
                convertingFromText = null
                pendingImagePick = null
                onClose()
            },
            onSaveImage = { uri, cb -> vm.saveImageForField(uri, cb) },
            onConfirmText = { _, label, value ->
                // 编辑已有图片字段时不会走到这里；只有"文字字段转图片但存图失败"退回文字形态
                // 才可能命中——此时把用户刚改的标签/内容照常写回，不丢改动
                if (converting) {
                    vm.updateField(imageField.id, label, value, imageField.isTitle)
                }
                convertingFromText = null
                pendingImagePick = null
                onClose()
            },
            onConfirmImage = { updated ->
                // 转换时 updateImageField 直接把原字段换成图片字段（id/顺序/开关都保留）；
                // 开关强制打开——用户刚主动加了一张图，不显示出来只会以为没生效
                vm.updateImageField(updated.copy(enabled = true))
                convertingFromText = null
                pendingImagePick = null
                onClose()
            },
            existingImage = imageField,
            onResetToText = { _ ->
                // 删图切回文字字段：resetImageFieldToText 会把缓存的标签/内容原样还原
                vm.resetImageFieldToText(imageField)
                convertingFromText = null
                pendingImagePick = null
                onClose()
            },
            // 确定并保存（编辑）/ 添加（新增与就地转换）都直接回相机页
            onConfirmImageAndSave = { updated ->
                vm.updateImageField(updated.copy(enabled = true))
                convertingFromText = null
                pendingImagePick = null
                onClose()
                onSaveAndExit()
            },
            initialPick = pendingImagePick,
        )
    }
}

/**
 * 「添加字段」对话框（v0.9.6 收口）：原生水印编辑器和今日风格「编辑水印」面板共用。
 * 文字 → 新增 NOTE 字段；图片 → 新增图片字段（「添加」后直接回面板看效果）。
 */
@Composable
internal fun AddFieldHost(
    visible: Boolean,
    state: WatermarkState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
    onSaveAndExit: () -> Unit,
) {
    if (!visible) return
    AddFieldDialog(
        photoFooter = state.photoFooter,
        onDismiss = onDismiss,
        onSaveImage = { uri, cb -> vm.saveImageForField(uri, cb) },
        onConfirmText = { type, label, value ->
            vm.addField(type, label, value)
            onDismiss()
        },
        onConfirmImage = { field ->
            vm.addImageField(field)
            onDismiss()
        },
        // 新增图片走「添加」按钮（= onConfirmImageAndSave，用户需求 2026-12-09）：
        // 存好字段后直接回相机页，让用户第一时间看到刚加的图片
        onConfirmImageAndSave = { field ->
            vm.addImageField(field)
            onDismiss()
            onSaveAndExit()
        },
    )
}

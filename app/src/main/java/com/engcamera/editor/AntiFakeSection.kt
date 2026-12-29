package com.engcamera.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.engcamera.data.WatermarkState
import com.engcamera.data.antiFakeScaleRange
import com.engcamera.data.codeScale
import com.engcamera.i18n.I18n
import com.engcamera.ui.Disclosure
import com.engcamera.ui.ScrollingTextField
import com.engcamera.ui.ValueSliderRow
import com.engcamera.ui.disclosureArrow
import com.engcamera.util.OnlineBadges
import kotlin.math.roundToInt

/**
 * 防伪码 & 品牌（v0.9.6 收口）：原生水印编辑器与今日风格「编辑水印」面板共用。
 *
 * 列表行的文案与警告由 [antiFakeRowState] 统一给出，对话框由 [AntiFakeDialogHost] 统一接线，
 * 两端看到的防伪码状态、角标配置与保存语义完全一致。
 */

/** 防伪码&品牌行（原生编辑器 AntiFakeRow 与今日面板 EwAntiFakeRow 共用）的文案与警告。 */
internal data class AntiFakeRowState(
    val subtitle: String,
    val warning: Boolean,
)

internal fun antiFakeRowState(
    enabled: Boolean,
    antiFakeOn: Boolean,
    manualCode: String,
    badgeEnabled: Boolean,
    watermarkTooHigh: Boolean,
): AntiFakeRowState {
    val warning = enabled && antiFakeOn && watermarkTooHigh && manualCode.isBlank()
    val subtitle = when {
        !enabled -> I18n.t("未启用")
        antiFakeOn && manualCode.isNotBlank() -> I18n.t("手动：{c}").replace("{c}", manualCode)
        warning -> I18n.t("水印位置过高，防伪校验会失真")
        antiFakeOn && badgeEnabled -> I18n.t("防伪码 + 品牌角标")
        antiFakeOn -> I18n.t("仅防伪码（自动：按画面内容计算）")
        badgeEnabled -> I18n.t("仅品牌角标")
        else -> I18n.t("两项都已关闭")
    }
    return AntiFakeRowState(subtitle, warning)
}

/**
 * 防伪码 & 品牌编辑对话框（原生编辑器与今日面板共用）：按当前状态接线全部回调。
 */
@Composable
internal fun AntiFakeDialogHost(
    visible: Boolean,
    state: WatermarkState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    AntiFakeDialog(
        codeScale = state.codeScale,
        onCodeScaleChange = vm::setAntiFakeScale,
        manualCode = state.antiFakeCode,
        antiFakeOn = state.antiFake,
        badgeEnabled = state.brandBadge,
        badgeFile = state.brandBadgeFile,
        badgeLine1 = state.brandBadgeLine1,
        badgeLine2 = state.brandBadgeLine2,
        badgePill = state.brandBadgePill,
        badgeScale = state.brandBadgeScale,
        onConfirm = { code ->
            vm.setAntiFakeCode(code)
            onDismiss()
        },
        // 自动生成（标题右侧）：清空手动码 = 回到按画面内容计算。
        onAutoGenerate = { vm.setAntiFakeCode("") },
        // 防伪码分开关（v0.6.57）：与品牌角标各自独立，都受外层总开关约束
        onAntiFakeEnabledChange = { vm.setAntiFake(it) },
        // 品牌角标：即时生效，不走「确定」提交
        onBadgeEnabledChange = { vm.setBrandBadge(it) },
        onPickOnline = vm::setOnlineBadge,
        onPickBadge = { uri -> vm.setBrandBadgeImage(uri) },
        onResetBadge = vm::resetBrandBadgeImage,
        onLine1Change = vm::setBrandBadgeLine1,
        onLine2Change = vm::setBrandBadgeLine2,
        onPillChange = vm::setBrandBadgePill,
        onResetBadgeText = vm::resetBrandBadgeText,
        onBadgeScaleChange = vm::setBrandBadgeScale,
        onDismiss = onDismiss,
    )
}

/**
 * 防伪码 & 品牌行（v0.6.16 / v0.6.31 / v0.6.57）：字段列表末尾，标题+开关，副行点开编辑对话框。
 *
 * v0.6.57（用户需求 2026-12-05）：这一行的开关改成**总开关**（`marksEnabled`）——
 * 关掉后右下角的防伪码与品牌角标**都不显示**；两个分开关移进对话框里独立控制。
 * 水印锚点高于画面 3/4 时副行转橙提示（指纹采样区是上部 62.5%，水印压进来会污染）。
 */
@Composable
internal fun AntiFakeRow(
    enabled: Boolean,
    antiFakeOn: Boolean,
    manualCode: String,
    badgeEnabled: Boolean,
    watermarkTooHigh: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val s = antiFakeRowState(enabled, antiFakeOn, manualCode, badgeEnabled, watermarkTooHigh)
    CompactFieldRow(
        title = I18n.t("防伪码&品牌"),
        subtitle = s.subtitle,
        leadingIcon = Icons.Default.VerifiedUser,
        warning = s.warning,
        enabled = enabled,
        onToggle = onToggle,
        onEdit = onOpen,
    )
}

/**
 * 防伪码 & 品牌编辑对话框（v0.6.31）：
 * 上段=防伪码（14 位输入 + 使用说明），「自动生成」移到**标题右侧**
 * （用户需求：像位置/天气那样，不占正文空间）；
 * 下段=品牌角标（开关 / 选图 / 编辑文字 / 重置），全部即时生效。
 * 「编辑文字」展开抽屉（对话框随之加高），三个输入框改三行文案。
 */
@Composable
internal fun AntiFakeDialog(
    codeScale: Float,
    onCodeScaleChange: (Float) -> Unit,
    manualCode: String,
    antiFakeOn: Boolean,
    badgeEnabled: Boolean,
    badgeFile: String,
    badgeLine1: String,
    badgeLine2: String,
    badgePill: String,
    badgeScale: Float,
    onConfirm: (String) -> Unit,
    onAutoGenerate: () -> Unit,
    onAntiFakeEnabledChange: (Boolean) -> Unit,
    onBadgeEnabledChange: (Boolean) -> Unit,
    onPickOnline: (String) -> Unit,
    onPickBadge: (android.net.Uri) -> Unit,
    onResetBadge: () -> Unit,
    onLine1Change: (String) -> Unit,
    onLine2Change: (String) -> Unit,
    onPillChange: (String) -> Unit,
    onResetBadgeText: () -> Unit,
    onBadgeScaleChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(manualCode) }
    // 文字编辑抽屉展开状态（用户需求：点击展开把窗口加高）
    var textExpanded by remember { mutableStateOf(false) }
    val badgePickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) onPickBadge(uri) }
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        BadgePicker(
            selected = badgeFile,
            onDismiss = { choosing = false },
            onSelect = { key ->
                choosing = false
                onPickOnline(key)
            },
            onLocal = {
                choosing = false
                badgePickLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )
    }
    val online by OnlineBadges.current.collectAsState()
    val badgeBmp = remember(badgeFile, online) {
        com.engcamera.util.BrandBadgeImage.current(badgeFile)
    }
    // 选了图片就把文字抽屉收起来（v0.6.42）：「编辑文字」按钮同时隐藏，
    // 否则状态残留会在之后「重置」时突然又弹出一个展开的输入区
    LaunchedEffect(badgeFile) {
        if (badgeFile.isNotBlank()) textExpanded = false
    }
    val colors = MaterialTheme.colorScheme
    EditorDialog(
        compact = true,
        onDismissRequest = onDismiss,
        title = {
            FieldHeader(I18n.t("防伪码&品牌")) {
                TextButton(
                    onClick = { text = ""; onAutoGenerate() },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(I18n.t("自动生成"), style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldSwitch(I18n.t("防伪码"), I18n.t(when {
                    !antiFakeOn -> "未启用"
                    text.isNotBlank() -> "自定义"
                    else -> "按画面自动生成"
                }), antiFakeOn, onAntiFakeEnabledChange)
                if (antiFakeOn) {
                    OutlinedTextField(
                        value = text, onValueChange = { text = com.engcamera.util.AntiCounterfeit.sanitizeInput(it) },
                        placeholder = { Text(I18n.t("14 位大写字母或数字"), style = MaterialTheme.typography.bodyMedium) },
                        suffix = { Text("${text.length}/14", style = MaterialTheme.typography.labelMedium) },
                        singleLine = true, shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = I18n.t("防伪码") },
                    )
                    Text(I18n.t("留空自动生成。手填码仅供显示，带批注的照片不参与校验。"),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    SizeSliderRow(
                        label = I18n.t("防伪码大小"),
                        value = codeScale,
                        range = antiFakeScaleRange,
                        onValueChange = onCodeScaleChange,
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                FieldSwitch(I18n.t("品牌角标"), I18n.t(when {
                    !badgeEnabled -> "未启用"
                    OnlineBadges.isOnline(badgeFile) && badgeBmp == null -> "在线角标不可用，暂用文字角标"
                    OnlineBadges.isOnline(badgeFile) -> "已使用在线角标"
                    badgeFile.isNotBlank() -> "已使用自定义图片"
                    badgeLine1.isNotBlank() || badgeLine2.isNotBlank() || badgePill.isNotBlank() -> "已使用自定义文字"
                    else -> "使用默认角标"
                }), badgeEnabled, onBadgeEnabledChange)
                if (badgeEnabled) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // 编辑文字（带展开 V 标）：仅未使用自定义图片时出现
                        if (badgeFile.isBlank()) {
                            TextButton(
                                onClick = { textExpanded = !textExpanded },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    I18n.t("编辑文字"),
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Icon(
                                    // 展开时 V 标翻转（与模板选项折叠组同款交互）
                                    Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp).disclosureArrow(textExpanded),
                                )
                            }
                        }
                        // 选图
                        TextButton(
                            onClick = { choosing = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            // 有自定义图就显示缩略图，否则只显示按钮文字
                            if (badgeBmp != null && !badgeBmp.isRecycled) {
                                Image(
                                    bitmap = badgeBmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(32.dp, 24.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF323740)),
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                I18n.t("选择图片"),
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        // 重置（同时清图片与文字，用户需求「点击重置也…」）
                        TextButton(
                            onClick = {
                                onResetBadge()
                                onResetBadgeText()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                I18n.t("重置"),
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    Column {
                        // 角标大小拉杆（v0.6.40，用户需求 2026-11-22）：只有导入了自定义图片才出现——
                        // 文字角标的大小由版面反解（撑满固定宽度），调它没有意义
                        Disclosure(badgeFile.isNotBlank()) {
                            SizeSliderRow(
                                label = I18n.t("角标大小"),
                                value = badgeScale,
                                range = 0.4f..2f,
                                onValueChange = onBadgeScaleChange,
                            )
                        }
                        // ---------- 文字编辑抽屉 ----------
                        // 只在未使用自定义图片时展开（v0.6.42）：选了图片后「编辑文字」按钮已隐藏，
                        // 若抽屉还开着就会出现"没有入口却显示着输入框"的错乱状态
                        Disclosure(textExpanded && badgeFile.isBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ScrollingTextField(
                                    value = badgeLine1,
                                    onValueChange = onLine1Change,
                                    label = { Text(I18n.t("第一行（默认：{d}）").replace("{d}", com.engcamera.util.BottomMarks.DEFAULT_LINE1)) },
                                    placeholder = { Text(com.engcamera.util.BottomMarks.DEFAULT_LINE1) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                ScrollingTextField(
                                    value = badgeLine2,
                                    onValueChange = onLine2Change,
                                    label = { Text(I18n.t("第二行（默认：{d}）").replace("{d}", com.engcamera.util.BottomMarks.DEFAULT_LINE2)) },
                                    placeholder = { Text(com.engcamera.util.BottomMarks.DEFAULT_LINE2) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                ScrollingTextField(
                                    value = badgePill,
                                    onValueChange = onPillChange,
                                    label = { Text(I18n.t("角标文字（默认：{d}）").replace("{d}", com.engcamera.util.BottomMarks.DEFAULT_PILL)) },
                                    placeholder = { Text(com.engcamera.util.BottomMarks.DEFAULT_PILL) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FieldActions(onDismiss, onPrimary = { onConfirm(text) }, primary = I18n.t("确定"))
        },
    )
}

/**
 * 尺寸拉杆（v0.6.40）：标签 + 百分比 + Slider。
 * logo 大小与导入角标大小共用，保证两处观感一致（比例值按 % 显示，用户看不懂 0.18）。
 */
@Composable
internal fun SizeSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    ValueSliderRow(label, "${(value * 100).roundToInt()}%", value, range, onValueChange)
}

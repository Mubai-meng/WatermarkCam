package com.engcamera.camera

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.engcamera.data.AmapWebConfig
import com.engcamera.i18n.I18n

/** 高德开放平台 Key 申请页（高德控制台 → 应用管理） */
internal const val AMAP_KEY_APPLY_URL = "https://console.amap.com/dev/key/app"

/** 高德开放平台隐私政策（启用 SDK 前需用户知情同意） */
internal const val AMAP_PRIVACY_URL = "https://lbs.amap.com/pages/privacy/"

/** 申请 Android 平台 Key 时需要绑定的包名与正式签名 SHA1 */
internal const val AMAP_KEY_PACKAGE = "com.engcamera"
internal const val AMAP_KEY_SHA1 = "43:24:EF:BC:BD:8A:27:70:92:3A:18:9D:4B:4F:2B:FF:EE:98:D5:B2"

/** 设置抽屉单行摘要：一眼看出当前高德地址服务状态 */
internal fun amapWebSummary(config: AmapWebConfig): String = when {
    !config.enabled -> I18n.t("已关闭")
    !config.hasKey -> I18n.t("未配置 Key")
    !config.keyValid -> I18n.t("Key 格式无效")
    else -> I18n.t("已启用") + " · " + config.maskedKey
}

/**
 * 高德地址服务设置弹窗（v0.9.7）：高德 Android 搜索 SDK（地点检索 + 逆地理）。
 * Key 由用户自行到高德开放平台申请「Android 平台」Key 并填入（绑定包名与签名 SHA1），
 * 运行时通过 ServiceSettings.setApiKey 交给 SDK，不写死在包里。
 */
@Composable
internal fun AmapWebSettingsDialog(
    config: AmapWebConfig,
    lastError: String,
    onSave: (AmapWebConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val tc = todayColors()
    var enabledInput by remember(config) { mutableStateOf(config.enabled) }
    var keyInput by remember(config) { mutableStateOf(config.normalizedKey) }
    var formatError by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }

    val trimmedKey = keyInput.trim()
    val keyInvalid = trimmedKey.isNotEmpty() && !AmapWebConfig.isValidKey(trimmedKey)
    val sameKeySaved = config.enabled && config.normalizedKey == trimmedKey

    val (hint, isError) = when {
        formatError || keyInvalid -> I18n.t("Key 格式无效：应为 32 位十六进制字符。") to true
        !enabledInput -> I18n.t("已关闭：仅使用系统定位服务解析地址。") to false
        trimmedKey.isEmpty() -> I18n.t("未配置 Key：请前往高德开放平台创建「Android 平台」类型的 Key 并填入（需绑定包名与签名 SHA1）。") to false
        sameKeySaved && lastError.isNotBlank() ->
            I18n.t("最近一次查询失败：{msg}").replace("{msg}", lastError) to true
        else -> I18n.t("已启用：附近推荐、地点检索与定位反查优先使用高德，失败自动回退系统地址。") to false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tc.sheetBg,
        titleContentColor = tc.ink,
        textContentColor = tc.ink,
        title = {
            Text(
                I18n.t("高德地址服务"),
                fontSize = fixedSp(18f),
                fontWeight = FontWeight.Bold,
                color = tc.ink,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    I18n.t("使用高德 Android 搜索 SDK 提供附近地点推荐、分类/关键词检索与逆地理地址（与今日水印相机同款链路）；失败自动回退系统地址与 OpenStreetMap。"),
                    fontSize = fixedSp(13f),
                    lineHeight = fixedSp(19f),
                    color = tc.subInk,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            I18n.t("启用高德地址服务"),
                            fontSize = fixedSp(15f),
                            fontWeight = FontWeight.Medium,
                            color = tc.ink,
                        )
                        Text(
                            I18n.t("关闭后不再请求高德，仅使用系统定位服务解析地址"),
                            fontSize = fixedSp(12.5f),
                            lineHeight = fixedSp(18f),
                            color = tc.subInk,
                        )
                    }
                    Switch(
                        checked = enabledInput,
                        onCheckedChange = { enabledInput = it },
                        colors = todaySwitchColors(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = {
                        keyInput = it
                        formatError = false
                    },
                    label = { Text(I18n.t("高德 Android 平台 Key"), fontSize = fixedSp(13f)) },
                    placeholder = {
                        Text(
                            I18n.t("32 位十六进制 Key"),
                            fontSize = fixedSp(13f),
                            color = tc.muted,
                        )
                    },
                    singleLine = true,
                    isError = formatError || keyInvalid,
                    textStyle = TextStyle(fontSize = fixedSp(14f), color = tc.ink),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tc.ink,
                        unfocusedTextColor = tc.ink,
                        focusedBorderColor = tc.sheetBlue,
                        unfocusedBorderColor = tc.border,
                        focusedLabelColor = tc.sheetBlue,
                        unfocusedLabelColor = tc.subInk,
                        errorBorderColor = tc.red,
                        errorLabelColor = tc.red,
                        cursorColor = tc.sheetBlue,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    hint,
                    fontSize = fixedSp(12.5f),
                    lineHeight = fixedSp(18f),
                    color = if (isError) tc.red else tc.subInk,
                )
                Spacer(Modifier.height(6.dp))
                SettingsValueRow(
                    title = I18n.t("高德 Android 平台 Key 申请教程"),
                    value = I18n.t("Android 平台 Key，需绑定包名与签名 SHA1"),
                    onClick = { showGuide = true },
                )
                SettingsValueRow(
                    title = I18n.t("高德开放平台隐私政策"),
                    value = I18n.t("点击查看"),
                    onClick = { openAmapUrl(context, AMAP_PRIVACY_URL) },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    I18n.t("保存并启用即表示同意《高德开放平台隐私政策》；高德 SDK 会按其隐私政策处理设备与网络信息。"),
                    fontSize = fixedSp(12f),
                    lineHeight = fixedSp(17f),
                    color = tc.subInk,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (trimmedKey.isNotEmpty() && !AmapWebConfig.isValidKey(trimmedKey)) {
                        formatError = true
                    } else {
                        onSave(AmapWebConfig(enabled = enabledInput, apiKey = trimmedKey))
                        Toast.makeText(
                            context,
                            I18n.t("高德地址服务配置已保存"),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.textButtonColors(contentColor = tc.blue),
            ) { Text(I18n.t("保存"), fontSize = fixedSp(14f)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = tc.subInk),
            ) { Text(I18n.t("取消"), fontSize = fixedSp(14f)) }
        },
    )

    if (showGuide) {
        AmapKeyGuideDialog(onDismiss = { showGuide = false })
    }
}

/** 高德 Android 平台 Key 申请教程（点击设置弹窗里的教程入口弹出，叠在设置弹窗之上） */
@Composable
private fun AmapKeyGuideDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tc = todayColors()
    val steps = listOf(
        I18n.t("1. 打开高德开放平台控制台，登录账号并完成开发者认证。"),
        I18n.t("2. 进入「应用管理 → 我的应用」，点击「创建新应用」填写名称与类型。"),
        I18n.t("3. 在应用右侧点击「添加 Key」，服务平台选择「Android 平台」，填写包名与签名 SHA1，提交生成 Key。"),
        I18n.t("4. 复制生成的 32 位 Key，回到「高德地址服务」粘贴并保存。"),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tc.sheetBg,
        titleContentColor = tc.ink,
        textContentColor = tc.ink,
        title = {
            Text(
                I18n.t("高德 Android 平台 Key 申请教程"),
                fontSize = fixedSp(18f),
                fontWeight = FontWeight.Bold,
                color = tc.ink,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                steps.forEach { step ->
                    Text(
                        step,
                        fontSize = fixedSp(13.5f),
                        lineHeight = fixedSp(20f),
                        color = tc.ink,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    I18n.t("绑定信息（点击复制）"),
                    fontSize = fixedSp(12.5f),
                    color = tc.subInk,
                )
                SettingsValueRow(
                    title = I18n.t("包名"),
                    value = AMAP_KEY_PACKAGE,
                    onClick = { copyAmapText(context, AMAP_KEY_PACKAGE, I18n.t("已复制包名")) },
                )
                SettingsValueRow(
                    title = I18n.t("签名 SHA1（正式版）"),
                    value = AMAP_KEY_SHA1,
                    onClick = { copyAmapText(context, AMAP_KEY_SHA1, I18n.t("已复制签名 SHA1")) },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    I18n.t("申请网址"),
                    fontSize = fixedSp(12.5f),
                    color = tc.subInk,
                )
                Text(
                    AMAP_KEY_APPLY_URL,
                    fontSize = fixedSp(13f),
                    color = tc.blue,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = {
                            copyAmapText(
                                context,
                                AMAP_KEY_APPLY_URL,
                                I18n.t("已复制申请网址"),
                            )
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = tc.blue),
                    ) { Text(I18n.t("复制申请网址"), fontSize = fixedSp(13f)) }
                    TextButton(
                        onClick = { openAmapUrl(context, AMAP_KEY_APPLY_URL) },
                        colors = ButtonDefaults.textButtonColors(contentColor = tc.blue),
                    ) { Text(I18n.t("浏览器打开"), fontSize = fixedSp(13f)) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    I18n.t("提示：Android 平台 Key 必须绑定包名与签名 SHA1，用在其它的包或签名上会报 Key 校验失败；debug 包签名不同，需另申请 Key 或用正式签名构建。请妥善保管 Key，不要泄露。"),
                    fontSize = fixedSp(12f),
                    lineHeight = fixedSp(17f),
                    color = tc.subInk,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = tc.blue),
            ) { Text(I18n.t("返回"), fontSize = fixedSp(14f)) }
        },
    )
}

private fun copyAmapText(context: Context, text: String, successMessage: String) {
    val ok = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("amap_key", text))
    }.isSuccess
    Toast.makeText(
        context,
        if (ok) successMessage else I18n.t("复制失败"),
        Toast.LENGTH_SHORT,
    ).show()
}

private fun openAmapUrl(context: Context, url: String) {
    val ok = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
    if (!ok) {
        Toast.makeText(context, I18n.t("无法打开浏览器"), Toast.LENGTH_SHORT).show()
    }
}

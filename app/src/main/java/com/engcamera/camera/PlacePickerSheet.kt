package com.engcamera.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.engcamera.data.AddressParts
import com.engcamera.data.FieldType
import com.engcamera.data.placeFavoriteKey
import com.engcamera.i18n.I18n
import com.engcamera.util.PlaceSearch
import com.engcamera.util.distanceMeters
import com.engcamera.util.samePlaceAs
import com.engcamera.util.validCoordinates
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

// 配色对齐今日水印相机「选择地点」面板（浅色白底 + 蓝色强调）
// 配色统一走 TodayPalette.kt 的 todayColors()：浅色对齐原版，暗色随应用主题。
// 尺寸对齐今日实机截图（v0.9.9）：面板高约 76%、标题区 67dp、搜索框 40dp（圆角 6dp）、
// 页签每格 72dp、行高约 72dp（标题 17sp + 副行 14sp，选中行勾|星之间有竖线）、底栏 50dp；
// 字号统一用 fixedSp()，不跟随系统字体缩放（今日面板同样不放大，系统大字号下布局不走样）。

private val PlaceAreaTint = Color(0xFFDEDEE0)
private val PlaceTabInactive = Color(0xFF666666)
private val PlaceSearchHint = Color(0xFF606062)
private val PlaceRowSub = Color(0xFF838389)
/** 页签下分隔线 / 选中行「勾 | 星」竖线（今日为比列表分隔线更深的浅灰） */
private val PlaceRuleStrong = Color(0xFFDEDEDE)
private val PlaceBottomTint = Color(0xFF46484C)

private data class PlaceTab(val label: String, val query: String?)

private val placeTabs = listOf(
    PlaceTab("推荐", null),
    PlaceTab("道路", "道路"),
    PlaceTab("小区", "小区"),
    PlaceTab("门店", "门店"),
    PlaceTab("写字楼", "写字楼"),
)

private sealed interface PickerState {
    data object Loading : PickerState
    data object Unavailable : PickerState
    data class Ready(val places: List<PlaceSearch.Result>, val updating: Boolean = false) : PickerState
}

private fun manualResult(text: String) = PlaceSearch.Result(
    text = text, city = "", lat = 0.0, lon = 0.0, distanceMeters = -1.0,
)

/** 推荐列表里「当前地址」与周边 POI 是否同一处：同名且相距不远（逆地理点用的是定位坐标，POI 用自身坐标）。 */
private fun isSameCurrentPlace(result: PlaceSearch.Result, current: PlaceSearch.Result): Boolean {
    if (result.samePlaceAs(current)) return true
    if (result.title != current.title) return false
    if (!validCoordinates(result.lat, result.lon) || !validCoordinates(current.lat, current.lon)) return false
    return distanceMeters(result.lat, result.lon, current.lat, current.lon) <= 300.0
}

private fun isSelectedPlace(
    result: PlaceSearch.Result,
    picked: AddressParts?,
    current: PlaceSearch.Result?,
): Boolean {
    if (picked != null) {
        if (result.parts == picked) return true
        if (!validCoordinates(result.lat, result.lon) || !validCoordinates(picked.lat, picked.lng)) return false
        if (distanceMeters(result.lat, result.lon, picked.lat, picked.lng) > 40.0) return false
        val title = result.parts.place.ifBlank { result.parts.street }
        val pickedTitle = picked.place.ifBlank { picked.street }
        return title == pickedTitle
    }
    return current != null && isSameCurrentPlace(result, current)
}

/** 距离文案与今日一致：100 米内显示「100米内」，100–999 米显示实际米数（如「119米」），1 公里以上「x.x公里」。 */
private fun distanceLabel(meters: Double): String = when {
    meters < 0 -> ""
    meters < 100 -> I18n.t("100米内")
    meters < 1000 -> I18n.t("{n}米").replace("{n}", meters.roundToInt().toString())
    else -> I18n.t("{n}公里").replace("{n}", String.format(Locale.US, "%.1f", meters / 1000.0))
}

private fun subtitleOf(result: PlaceSearch.Result): String {
    val dist = distanceLabel(result.distanceMeters)
    val addr = result.shortAddress.ifBlank { result.text }.takeUnless { it == result.title }.orEmpty()
    return listOf(dist, addr).filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * 拍摄页「选择地点」面板（v0.6.81，对齐今日水印相机；v0.9.8 重新按今日实机排版对齐）：
 * 顶部标题与搜索框 → 分类页签（推荐/道路/小区/门店/写字楼）→ 附近/搜索结果列表（选中勾 + 星标收藏）
 * → 底栏（锁定当前地点 / 刷新 / 常去地点）。
 */
@Composable
internal fun PlacePickerSheet(
    vm: CameraViewModel,
    onDismiss: () -> Unit,
) {
    val tc = todayColors()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val watermark by vm.watermark.collectAsState()
    val coords by vm.placeCoordinates.collectAsState()
    val areaParts by vm.placeAddressParts.collectAsState()
    val favorites by vm.placeFavorites.collectAsState()
    val denied by vm.locationPermissionDenied.collectAsState()
    val disabled by vm.locationServiceDisabled.collectAsState()
    val amapConfig by vm.amapWebConfig.collectAsState()

    val amapReady = amapConfig.enabled && amapConfig.keyValid
    val locationField = watermark.fields.firstOrNull { it.type == FieldType.LOCATION }
    val picked = locationField?.pickedAddress
    val locked = picked != null

    // 定位不可用时不用缓存坐标搜索附近（仍可按关键词搜索）
    val near = remember(coords, denied, disabled) {
        if (denied || disabled) 0.0 to 0.0 else coords
    }
    val hasNear = remember(near) { validCoordinates(near.first, near.second) }
    val origin = remember(near, hasNear) {
        if (hasNear) "${(near.first * 1000).roundToInt()},${(near.second * 1000).roundToInt()}" else ""
    }
    val currentPlace = remember(areaParts, near) { PlaceSearch.currentPlace(near, areaParts) }

    var input by remember { mutableStateOf("") }
    val query = input.trim()
    var tabIndex by remember { mutableIntStateOf(0) }
    var showFavorites by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var submitKey by remember { mutableIntStateOf(0) }

    var pickerState by remember(query, tabIndex, showFavorites, refreshKey, origin) {
        mutableStateOf<PickerState>(PickerState.Loading)
    }

    LaunchedEffect(query, tabIndex, showFavorites, refreshKey, origin, submitKey) {
        if (showFavorites) return@LaunchedEffect
        if (query.isNotEmpty() && submitKey == 0) delay(420)
        pickerState = PickerState.Loading
        try {
            val result = when {
                query.isNotEmpty() -> vm.searchPlaces(query, localOnly = true) { partial ->
                    if (isActive && partial.isNotEmpty()) {
                        pickerState = PickerState.Ready(partial, updating = true)
                    }
                }
                tabIndex == 0 -> if (hasNear) vm.nearbyPlaces() else emptyList()
                else -> {
                    val categoryQuery = placeTabs[tabIndex].query.orEmpty()
                    vm.searchPlaces(categoryQuery, localOnly = true) { partial ->
                        if (isActive && partial.isNotEmpty()) {
                            pickerState = PickerState.Ready(partial, updating = true)
                        }
                    }
                }
            }
            ensureActive()
            pickerState = PickerState.Ready(result)
        } catch (_: IOException) {
            ensureActive()
            pickerState = (pickerState as? PickerState.Ready)?.copy(updating = false)
                ?: PickerState.Unavailable
        }
    }

    val readyPlaces = (pickerState as? PickerState.Ready)?.places.orEmpty()
    val updating = (pickerState as? PickerState.Ready)?.updating == true
    val visiblePlaces = remember(readyPlaces, currentPlace, favorites, showFavorites, query, tabIndex, near) {
        when {
            showFavorites -> favorites.mapNotNull { entry ->
                entry.parts?.let { parts -> PlaceSearch.resultFor(parts, near) }
                    ?: manualResult(entry.text)
            }
            query.isNotEmpty() -> readyPlaces
            tabIndex == 0 -> buildList {
                // 当前地址置顶；若周边结果里已有同一地点，用它（带 snippet 地址与 POI 坐标，信息更全）
                val current = currentPlace
                val match = current?.let { c -> readyPlaces.firstOrNull { isSameCurrentPlace(it, c) } }
                val head = match ?: current
                head?.let { add(it) }
                readyPlaces.forEach { r ->
                    if (r !== head && none { it.samePlaceAs(r) || (head != null && isSameCurrentPlace(r, head)) }) add(r)
                }
            }
            else -> readyPlaces
        }
    }

    val areaTitle = remember(areaParts) {
        areaParts.district.ifBlank { areaParts.city }.ifBlank { areaParts.province }
            .ifBlank { areaParts.country }.ifBlank { I18n.t("未定位") }
    }

    fun toast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun pick(result: PlaceSearch.Result) {
        keyboard?.hide()
        focus.clearFocus()
        vm.applyPickedLocation(result)
        toast(I18n.t("已选地点"))
        onDismiss()
    }

    val areaTint = if (tc.isDark) tc.muted else PlaceAreaTint
    val hintColor = if (tc.isDark) tc.subInk else PlaceSearchHint
    val subColor = if (tc.isDark) tc.subInk else PlaceRowSub

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.76f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = tc.sheetBg,
                tonalElevation = 0.dp,
                shadowElevation = 12.dp,
            ) {
                Column(Modifier.fillMaxSize()) {
                    // 标题栏：标题垂直中心约在 33.5dp 处
                    Box(Modifier.fillMaxWidth().height(67.dp)) {
                        Text(
                            I18n.t("选择地点"),
                            color = tc.ink,
                            fontSize = fixedSp(17f),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        IconButton(
                            onClick = {
                                keyboard?.hide()
                                onDismiss()
                            },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = I18n.t("取消"),
                                tint = tc.faint,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // 区域 + 搜索框（整行高 40dp，与右侧搜索框等高）
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(66.dp)) {
                            Text(
                                areaTitle,
                                color = areaTint,
                                fontSize = fixedSp(17f),
                                lineHeight = fixedSp(22f),
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                I18n.t("省/区/县") + " ›",
                                color = areaTint,
                                fontSize = fixedSp(13f),
                                lineHeight = fixedSp(15f),
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(tc.fieldBg)
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = tc.subInk,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (input.isEmpty()) {
                                    Text(
                                        I18n.t("搜索附近地点"),
                                        color = hintColor,
                                        fontSize = fixedSp(16f),
                                        maxLines = 1,
                                    )
                                }
                                BasicTextField(
                                    value = input,
                                    onValueChange = {
                                        input = it
                                        submitKey = 0
                                        if (showFavorites) showFavorites = false
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = tc.ink, fontSize = fixedSp(16f)),
                                    cursorBrush = SolidColor(tc.blue),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        keyboard?.hide()
                                        focus.clearFocus()
                                        submitKey++
                                    }),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (input.isNotEmpty()) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = I18n.t("清空搜索"),
                                    tint = tc.subInk,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            input = ""
                                            submitKey = 0
                                        },
                                )
                            }
                        }
                    }

                    // 分类页签：与今日一致无左右留白、每格 72dp，选中黑色粗体 + 蓝色短下划线（贴底）
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        placeTabs.forEachIndexed { index, tab ->
                            val active = !showFavorites && tabIndex == index
                            Column(
                                Modifier
                                    .width(72.dp)
                                    .clickable {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        showFavorites = false
                                        tabIndex = index
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Spacer(Modifier.height(27.dp))
                                Text(
                                    I18n.t(tab.label),
                                    color = when {
                                        active -> tc.ink
                                        tc.isDark -> tc.subInk
                                        else -> PlaceTabInactive
                                    },
                                    fontSize = fixedSp(16f),
                                    lineHeight = fixedSp(20f),
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                )
                                Spacer(Modifier.height(9.dp))
                                Box(
                                    Modifier
                                        .width(18.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (active) tc.blue else Color.Transparent),
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = if (tc.isDark) tc.divider else PlaceRuleStrong,
                        thickness = 0.6.dp,
                    )

                    // 列表区
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (showFavorites && visiblePlaces.isEmpty()) {
                            ListStatus {
                                Text(
                                    I18n.t("暂无常用地点，点地点右侧星标收藏"),
                                    color = tc.subInk,
                                    fontSize = fixedSp(13f),
                                )
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                if (!showFavorites && !amapReady && query.isEmpty()) {
                                    item(key = "amap-hint") {
                                        Text(
                                            I18n.t("附近地点来自 OpenStreetMap，数量有限；在相机设置 →「高德地址服务」填写高德 Android 平台 Key 后可获得更丰富的附近地址。"),
                                            color = tc.subInk,
                                            fontSize = fixedSp(12f),
                                            lineHeight = fixedSp(17f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                if (query.isNotEmpty() && !showFavorites) {
                                    item(key = "manual") {
                                        ManualUseRow(query) {
                                            pick(manualResult(query))
                                        }
                                    }
                                }
                                if (showFavorites) {
                                    itemsIndexed(
                                        items = visiblePlaces,
                                        key = { index, r -> "fav:$index:${r.title}" },
                                    ) { _, result ->
                                        PlacePickerRow(
                                            result = result,
                                            selected = isSelectedPlace(result, picked, currentPlace),
                                            favorite = true,
                                            subColor = subColor,
                                            onClick = { pick(result) },
                                            onToggleFavorite = { vm.togglePlaceFavorite(result) },
                                        )
                                    }
                                }
                                when (val state = pickerState) {
                                    is PickerState.Ready -> if (!showFavorites) {
                                        itemsIndexed(
                                            items = visiblePlaces,
                                            key = { index, r ->
                                                "$index:${r.parts.lat}:${r.parts.lng}:${r.title}"
                                            },
                                        ) { _, result ->
                                            PlacePickerRow(
                                                result = result,
                                                selected = isSelectedPlace(result, picked, currentPlace),
                                                favorite = favorites.any {
                                                    placeFavoriteKey(it.text, it.parts) ==
                                                        placeFavoriteKey(result.text, result.parts)
                                                },
                                                subColor = subColor,
                                                onClick = { pick(result) },
                                                onToggleFavorite = { vm.togglePlaceFavorite(result) },
                                            )
                                        }
                                        if (visiblePlaces.isEmpty() && !state.updating) {
                                            item(key = "empty") {
                                                ListStatus {
                                                    Text(
                                                        I18n.t(
                                                            when {
                                                                !hasNear -> "暂未定位，可直接搜索其他地区"
                                                                query.isNotEmpty() -> "没有找到相关地点"
                                                                tabIndex == 0 -> "暂无附近推荐，可输入关键词搜索"
                                                                else -> "附近没有找到相关地点"
                                                            },
                                                        ),
                                                        color = tc.subInk,
                                                        fontSize = fixedSp(13f),
                                                    )
                                                }
                                            }
                                        }
                                        if (!showFavorites && state.updating) {
                                            item(key = "updating") {
                                                ListStatus {
                                                    CircularProgressIndicator(
                                                        Modifier.size(20.dp),
                                                        color = tc.blue,
                                                        strokeWidth = 2.dp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    PickerState.Loading -> if (!showFavorites) {
                                        item(key = "loading") {
                                            ListStatus {
                                                CircularProgressIndicator(
                                                    Modifier.size(26.dp),
                                                    color = tc.blue,
                                                    strokeWidth = 2.5.dp,
                                                )
                                            }
                                        }
                                    }
                                    PickerState.Unavailable -> if (!showFavorites) {
                                        item(key = "unavailable") {
                                            ListStatus {
                                                Text(
                                                    I18n.t("搜索服务暂时不可用，请检查网络后重试"),
                                                    color = tc.subInk,
                                                    fontSize = fixedSp(13f),
                                                )
                                                TextButton(onClick = { refreshKey++ }) {
                                                    Text(I18n.t("重试"), color = tc.blue, fontSize = fixedSp(14f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = tc.divider, thickness = 0.8.dp)

                    // 底栏：锁定 / 刷新 / 常去地点
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 4.dp)
                            .height(50.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PickerBottomAction(
                            icon = if (locked) Icons.Default.LockOpen else Icons.Default.Lock,
                            label = I18n.t(if (locked) "已锁定" else "锁定"),
                            active = locked,
                            onClick = {
                                if (locked) {
                                    vm.clearPickedLocation()
                                    toast(I18n.t("已解除地点锁定"))
                                } else {
                                    val target = currentPlace ?: visiblePlaces.firstOrNull()
                                    if (target != null) {
                                        vm.applyPickedLocation(target)
                                        toast(I18n.t("已锁定当前地点"))
                                    } else {
                                        toast(I18n.t("暂无可锁定的地点"))
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        PickerBottomAction(
                            icon = Icons.Default.Refresh,
                            label = I18n.t("刷新"),
                            active = false,
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                vm.refreshPickLocation()
                                refreshKey++
                            },
                            modifier = Modifier.weight(1f),
                        )
                        PickerBottomAction(
                            icon = if (showFavorites) Icons.Default.Star else Icons.Default.StarBorder,
                            label = I18n.t("常去地点"),
                            active = showFavorites,
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                input = ""
                                submitKey = 0
                                showFavorites = !showFavorites
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacePickerRow(
    result: PlaceSearch.Result,
    selected: Boolean,
    favorite: Boolean,
    subColor: Color,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val tc = todayColors()
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 7.dp, top = 15.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    result.title,
                    color = tc.ink,
                    fontSize = fixedSp(17f),
                    lineHeight = fixedSp(21f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = subtitleOf(result)
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        sub,
                        color = subColor,
                        fontSize = fixedSp(14f),
                        lineHeight = fixedSp(18f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = I18n.t("已选中"),
                    tint = tc.blue,
                    modifier = Modifier.size(22.dp),
                )
                // 今日选中行：勾与星之间有一条约 18dp 高的浅灰竖线（x≈288dp，勾/星中心距约 62dp）
                Spacer(Modifier.width(21.dp))
                Box(
                    Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(if (tc.isDark) tc.divider else PlaceRuleStrong),
                )
                Spacer(Modifier.width(9.dp))
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = I18n.t(if (favorite) "取消常用" else "设为常用"),
                    tint = if (favorite) tc.starOn else tc.star,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        HorizontalDivider(Modifier.padding(start = 16.dp), color = tc.divider, thickness = 0.8.dp)
    }
}

@Composable
private fun ManualUseRow(query: String, onClick: () -> Unit) {
    val tc = todayColors()
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Edit,
                contentDescription = null,
                tint = tc.blue,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                I18n.t("直接使用「{q}」").replace("{q}", query),
                color = tc.blue,
                fontSize = fixedSp(14f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(Modifier.padding(start = 16.dp), color = tc.divider, thickness = 0.8.dp)
    }
}

@Composable
private fun PickerBottomAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tc = todayColors()
    val tint = when {
        active -> tc.blue
        tc.isDark -> tc.ink
        else -> PlaceBottomTint
    }
    Row(
        modifier.clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = tint,
            fontSize = fixedSp(15f),
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ListStatus(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

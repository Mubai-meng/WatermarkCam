package com.engcamera.camera

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.engcamera.data.FieldType
import com.engcamera.data.ProjectGroups
import com.engcamera.data.TemplateBackend
import com.engcamera.data.WatermarkField
import com.engcamera.data.WatermarkState
import com.engcamera.data.WatermarkTemplate
import com.engcamera.editor.SAMPLE_DYNAMIC
import com.engcamera.editor.rememberEditorPreview
import com.engcamera.i18n.I18n
import kotlin.math.roundToInt

/**
 * 今日水印相机风格「水印选择面板」（Phase 2，底部弹层）：
 * 头部 Ø（关闭全部水印字段）｜团队水印 / 我的水印（选中黑字加粗 + 蓝色下划条）｜✕
 * 搜索行：搜水印 ＋ 「我的(n)」/ 行业分类 ▾ / 品牌图 chips（横向滑动）
 * 2 列水印卡片网格：选中卡片蓝描边 + 居中「分享」「编辑」浮层胶囊；点卡片即时套用模板。
 *
 * 「团队水印」在本工程里对应既有「工程组」(ProjectGroups)：每组一份完整水印状态。
 * 对标规格见 ref/apk_analysis/UI_SPEC.md §2。
 */

private val WmInk = Color(0xFF1A1A1A)
private val WmSubInk = Color(0xFF848484)
private val WmBlue = Color(0xFF0093FF)
private val WmBlueBg = Color(0xFFEAF5FF)
private val WmGreen = Color(0xFF07C160)
private val WmCardBg = Color(0xFF8C9099)
private val WmChipBg = Color(0xFFF4F5F7)

private enum class WmTab { TEAM, MINE }

@Composable
internal fun TodayWatermarkSheet(
    visible: Boolean,
    templates: List<WatermarkTemplate>,
    currentTemplateId: String,
    projects: ProjectGroups,
    onSelectTemplate: (String) -> Unit,
    onSelectProject: (String) -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onBrandClick: () -> Unit,
    onClear: () -> Unit,
    onFeatured: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    BackHandler(onBack = onDismiss)

    var tab by remember { mutableStateOf(WmTab.MINE) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<String?>(null) }
    var categoryMenu by remember { mutableStateOf(false) }
    // 打开时直接滚到当前选中的水印卡片（对标真机：水印列表停在当前水印附近）
    val mineGrid = rememberLazyGridState(
        initialFirstVisibleItemIndex = templates.indexOfFirst { it.id == currentTemplateId }.coerceAtLeast(0),
    )
    var firstFilterRun by remember { mutableStateOf(true) }
    LaunchedEffect(searchOpen, query, category) {
        if (firstFilterRun) {
            firstFilterRun = false
        } else {
            runCatching { mineGrid.scrollToItem(0) }
        }
    }

    val categories = remember(templates) { templates.map { wmCategoryOf(it) }.distinct() }
    val filtered = remember(templates, query, category) {
        val q = query.trim()
        templates.filter { t ->
            (category == null || wmCategoryOf(t) == category) &&
                (q.isEmpty() || t.name.contains(q, ignoreCase = true) ||
                    t.fields.any { it.label.contains(q, ignoreCase = true) })
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 半透明遮罩：点按关闭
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
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(Color.White)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            // ---- 头部 ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左 Ø：关闭全部水印字段
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Block,
                        contentDescription = I18n.t("关闭全部水印字段"),
                        tint = WmInk,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WmTabItem(I18n.t("团队水印"), selected = tab == WmTab.TEAM) { tab = WmTab.TEAM }
                    Spacer(Modifier.width(34.dp))
                    WmTabItem(I18n.t("我的水印"), selected = tab == WmTab.MINE) { tab = WmTab.MINE }
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = I18n.t("关闭"),
                        tint = WmInk,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            // ---- 搜索 / 分类行（仅「我的水印」）----
            if (tab == WmTab.MINE) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)
                        .height(38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (searchOpen) {
                        Row(
                            Modifier
                                .width(196.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(WmChipBg)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = WmSubInk,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        I18n.t("搜水印，行业/公司/品牌"),
                                        color = Color(0xFF9A9AA0),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = WmInk, fontSize = 13.sp),
                                    cursorBrush = SolidColor(WmBlue),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = I18n.t("清空"),
                                    tint = WmSubInk,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .clickable { query = "" },
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            I18n.t("取消"),
                            color = WmSubInk,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    searchOpen = false
                                    query = ""
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    } else {
                        Row(
                            Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFFE3E5E8), RoundedCornerShape(6.dp))
                                .clickable { searchOpen = true }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = WmSubInk,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(I18n.t("搜水印"), color = WmInk, fontSize = 14.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WmChip(
                                text = I18n.t("我的") + "(${templates.size})",
                                active = category == null,
                                onClick = { category = null },
                            )
                            Box {
                                WmChip(
                                    text = category ?: I18n.t("行业模板"),
                                    active = category != null,
                                    trailingDropdown = true,
                                    onClick = { categoryMenu = true },
                                )
                                DropdownMenu(
                                    expanded = categoryMenu,
                                    onDismissRequest = { categoryMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(I18n.t("全部")) },
                                        onClick = {
                                            category = null
                                            categoryMenu = false
                                        },
                                    )
                                    categories.forEach { c ->
                                        DropdownMenuItem(
                                            text = { Text(c) },
                                            onClick = {
                                                category = c
                                                categoryMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                            WmChip(
                                text = I18n.t("品牌图"),
                                active = false,
                                trailingDropdown = true,
                                onClick = onBrandClick,
                            )
                        }
                    }
                }
            }

            // ---- 网格 ----
            when (tab) {
                WmTab.MINE -> {
                    if (filtered.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(I18n.t("没有找到匹配的水印"), color = WmSubInk, fontSize = 14.sp)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            state = mineGrid,
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filtered, key = { it.id }) { tpl ->
                                WmCard(
                                    name = I18n.t(tpl.name),
                                    selected = tpl.id == currentTemplateId,
                                    onClick = { onSelectTemplate(tpl.id) },
                                    onEdit = onEdit,
                                    onShare = onShare,
                                ) {
                                    WmTemplateThumb(tpl)
                                }
                            }
                        }
                    }
                }

                WmTab.TEAM -> {
                    val entries = projects.projects
                    if (entries.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(I18n.t("还没有团队水印"), color = WmSubInk, fontSize = 14.sp)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(entries, key = { it.id }) { entry ->
                                WmCard(
                                    name = entry.name,
                                    selected = entry.id == projects.current,
                                    onClick = { onSelectProject(entry.id) },
                                    onEdit = onEdit,
                                    onShare = null,
                                ) {
                                    WmStateThumb(entry.state)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 右下角「精选模板 · 查看 ▶」浮标（带「新」角标）
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 32.dp)) {
            Column(
                Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFE9EDF2))
                    .border(1.dp, Color.White, RoundedCornerShape(10.dp))
                    .clickable(onClick = onFeatured),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(I18n.t("精选模板"), color = WmInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(WmInk)
                        .padding(start = 8.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(I18n.t("查看"), color = Color.White, fontSize = 11.sp)
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE5484D))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(I18n.t("新"), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WmTabItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            fontSize = 17.sp,
            color = if (selected) WmInk else WmSubInk,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(22.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) WmBlue else Color.Transparent),
        )
    }
}

@Composable
private fun WmChip(
    text: String,
    active: Boolean,
    trailingDropdown: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) WmBlueBg else WmChipBg)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = if (trailingDropdown) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = if (active) WmBlue else WmInk,
            fontSize = 14.sp,
            maxLines = 1,
        )
        if (trailingDropdown) {
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = if (active) WmBlue else WmSubInk,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun WmCard(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onShare: (() -> Unit)?,
    thumb: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.62f)
                .clip(RoundedCornerShape(8.dp))
                .background(WmCardBg),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                thumb()
            }
            if (selected) {
                // 蓝描边压在缩略图之上
                Box(Modifier.matchParentSize().border(2.dp, WmBlue, RoundedCornerShape(8.dp)))
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onShare != null) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(WmGreen)
                                .clickable(onClick = onShare)
                                .padding(horizontal = 7.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(I18n.t("分享"), color = Color.White, fontSize = 13.sp)
                        }
                    }
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(WmBlue)
                            .clickable(onClick = onEdit)
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(I18n.t("编辑"), color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            color = WmInk,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** 模板缩略图：NATIVE 用原生渲染器；WEB 模板（胶片段/杂志）暂以名称占位。 */
@Composable
private fun WmTemplateThumb(template: WatermarkTemplate) {
    if (template.backend == TemplateBackend.WEB) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                I18n.t(template.name),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        return
    }
    val fakeState = remember(template) { wmFakeState(template) }
    WmStateThumb(fakeState)
}

/** 给定完整水印状态（工程组/模板示例）渲染透明底缩略图。 */
@Composable
private fun WmStateThumb(state: WatermarkState) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.roundToInt().coerceAtLeast(1)
        val block = rememberEditorPreview(state, widthPx, SAMPLE_DYNAMIC) ?: return@BoxWithConstraints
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

private fun wmFakeState(template: WatermarkTemplate): WatermarkState =
    template.snapshot ?: WatermarkState(
        templateId = template.id,
        fields = template.fields.mapIndexed { idx, def ->
            WatermarkField(
                id = "f_${def.type.name.lowercase()}_$idx",
                type = def.type,
                label = def.label,
                value = if (def.type == FieldType.PROJECT_NAME) I18n.t("示例工程") else "",
                enabled = def.enabled,
                isTitle = def.isTitle,
                deletable = def.deletable,
            )
        },
        style = template.style,
    )

/** 分类（按模板名归纳，够用即可；用户导入的模板单列「我的模板」）。 */
private fun wmCategoryOf(t: WatermarkTemplate): String = when {
    t.name.contains("打卡") -> I18n.t("打卡")
    t.name.contains("工程") -> I18n.t("工程")
    t.name.contains("巡逻") -> I18n.t("巡逻")
    t.builtIn -> I18n.t("通用")
    else -> I18n.t("我的模板")
}

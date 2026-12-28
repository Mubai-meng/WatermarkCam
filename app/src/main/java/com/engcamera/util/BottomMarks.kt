package com.engcamera.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 右下角标识区（v0.6.31，Issue #5 用户需求 2026-11-15）：
 * 「品牌角标」+「防伪码」共用一块画面右下角，**同一个旋转矩阵**一起绘制。
 *
 * 为什么必须共用一处：
 * 这块区域是图片坐标系里固定的右下角，不跟随水印锚点/旋转，但**要跟随重力角**
 * （横拍时仍贴在物理右下角）。若角标与防伪条各画各的，就得把「重力系角点 → 屏幕系」
 * 的换算复制两遍，一旦某处漏改，预览与成片就会错位。
 *
 * 角标内容（用户拍板 2026-11-15 = 方案 A 纯文字两行，不带图形）：
 *   第一行「今日水印」大字
 *   第二行「相机」+ 浅色圆角块「真实可验」
 *   下面紧接「防伪 <码>」行
 *
 * 全部尺寸按**墨迹（ink）**定位而不是 fontMetrics：
 * CJK 字体的 ascent/descent 含大量行距留白，按它排版会把三行挤在一起。
 * 目标墨迹尺寸取自 imgcache/今日-打卡.jpg 实测（1920×2560 基准）：
 *   L1 墨高 58px / L2 墨高 44px / 圆角块高 54px / 块内文字墨高 43px
 *   块内左右内边距各 9px / L1→L2 间距 22px / 块底→防伪行 19px
 */
object BottomMarks {

    /** 品牌名第一行默认值 */
    const val DEFAULT_LINE1 = "今日水印"

    /** 品牌名第二行默认值（与圆角块同行） */
    const val DEFAULT_LINE2 = "相机"

    /** 圆角块默认文案 */
    const val DEFAULT_PILL = "真实可验"

    // ---- 目标尺寸（占画面宽比例，实测自 1920px 宽参考图）----
    /**
     * 两行共同的目标墨迹宽度（参考图 L1 285px / L2 286px，几乎完全相等）。
     * **两行必须等宽且右对齐**——用户需求 2026-11-15：像今日-打卡.jpg 那样两排对齐。
     */
    private const val BADGE_W_RATIO = 0.1512f

    /**
     * L1 字间距（em）。
     * 参考图 L1 字距约 19.5px/57px ≈ 0.34em，反解字号约 59.6px（墨高 57px）。
     * 用较大字距 + 较小字号，才能同时贴合参考图的行宽（284px）与墨高（57px）。
     */
    private const val L1_SPACING = 0.22f

    /** 真机品牌角标字形横向略宽扁（2026-12-27 像素对比实测） */
    private const val BADGE_SCALE_X = 1.05f

    /** 圆角块高度 / L2 字号（2026-12-27 真机成片实测：块高 ≈ 55px @1920W） */
    private const val PILL_H_PER_TEXT = 1.28f

    /** 块内左右内边距 / 块高（真机成片实测块宽 ≈ 188px @1920W） */
    private const val PILL_PAD_PER_H = 0.20f

    /** 块内文字字号 / L2 字号（参考图块内字与「相机」同字号，略小一点点） */
    private const val PILL_TEXT_PER_L2 = 0.98f

    /** L1 墨底 → L2 墨顶（真机成片实测 22/1920，含 pill 增高后的补偿） */
    private const val L1_L2_GAP_RATIO = 0.0116f
    /** 角标块底 → 防伪行墨顶（真机成片实测，角标整体贴防伪行更近） */
    private const val BADGE_CODE_GAP_RATIO = 0.0062f
    /** 「相机」墨迹右缘 → 圆角块左缘 13/1920 */
    private const val LINE2_PILL_GAP_RATIO = 0.0068f
    /**
     * 圆角块圆角半径占块高比例：参考图实测约 5/54 ≈ 0.10，
     * 是**小圆角矩形**不是全胶囊（0.5）——这点很容易做错，做错会明显不像。
     */
    private const val PILL_RADIUS_RATIO = 0.10f

    /**
     * 圆角块底色：**半透明**（用户需求 2026-11-15「不能是全白的」）。
     * 参考图从灰度反解出 alpha ≈ 0.80，色相偏浅蓝 —— 背景要能透出来，
     * 实心浅色块在照片上会像贴了张白纸。
     */
    private const val PILL_BG = 0xDCE6EFF5.toInt()

    /** 圆角块文字色（参考图实测深墨） */
    private const val PILL_FG = 0xFF3E434A.toInt()

    /** 「今」字内的橙黄色小横条（真机成片实测：约 9×6px @1920W，色值更浅） */
    private const val JIN_DASH_COLOR = 0xFFFFD070.toInt()

    /**
     * 导入图片的最大宽度占画面宽比例。
     * 默认角标块宽 = BADGE_W_RATIO，导入图按同一量级略放宽，
     * 给大了会糊掉小半张照片（实测 0.20W 已偏大）。
     */
    private const val IMAGE_MAX_W_RATIO = 0.16f

    /** 导入图片的最大高度占画面高比例（约等于默认角标块高 0.085H 的两倍余量） */
    private const val IMAGE_MAX_H_RATIO = 0.09f

    /**
     * 内置默认角标素材（从真机原版成片 1920×2560 逐像素提取的透明 PNG）：
     * 仅默认文案「今日水印 / 相机 / 真实可验」启用，保证字形（含定制「今」字）、
     * 字重、字距、药丸底色与阴影与原版视觉一致；自定义文案仍走矢量绘制。
     * 裁剪框相对右下锚点 (right, bottom) 的偏移（@1920W 像素）：
     * 左 307 / 右 -3 / 上 181 / 下 33。
     */
    private const val BUILTIN_LEFT_RATIO = 307f / 1920f
    private const val BUILTIN_RIGHT_RATIO = -3f / 1920f
    private const val BUILTIN_TOP_RATIO = 181f / 1920f
    private const val BUILTIN_BOTTOM_RATIO = 33f / 1920f

    /** 导入图片的最大高度，按**画面宽**换算：0.09 × 4/3 = 0.12。
     *
     * v0.6.41（用户反馈 2026-11-22「编辑器内预览的角标大小和外面的预览不一致」）：
     * 原来高度上限直接取 `h * IMAGE_MAX_H_RATIO`，于是角标尺寸会随画布**高宽比**变化——
     * 相机预览是 3:4（高 = 1.333 宽），编辑器顶部预览是扁条（高 ≈ 0.42 宽），
     * 同一条 0.09 在编辑器里只剩 0.0375 宽，角标被压得明显更小。
     * 文字角标（BADGE_W_RATIO）与防伪条（stripTextSize）都只按宽算，所以只有导入图片的
     * 角标会"两边不一样大"。
     *
     * 改成只依赖宽：3:4 成片下 `w * 0.12 == h * 0.09`，**烧录结果逐像素不变**，
     * 而任何预览框形状下看到的比例都与成片一致。
     */
    private const val IMAGE_MAX_H_PER_W = IMAGE_MAX_H_RATIO * 4f / 3f

    /**
     * 画右下角整块（防伪条 + 品牌角标）。
     *
     * @param code 防伪码；null/空 = 不画防伪条
     * @param badgeEnabled 是否画品牌角标（v0.6.42，用户需求 2026-11-23）。
     *   **必须显式传**：以前用「badgeImage == null」代表"画内置文字角标"，于是用户
     *   把角标开关关掉（badgeImage 自然是 null）反而画出了文字角标。现在开关与
     *   「有没有图片」彻底分开：false = 右下角只有防伪条（或什么都没有）。
     * @param badgeImage 外部导入的角标图片；null 且 badgeEnabled=true = 画内置默认文字角标
     * @param rollDeg 重力角（0/±90/180）：把「重力系右下角」换算到屏幕系
     * @param line1 角标第一行文字（空 = 默认「今日水印」）
     * @param line2 角标第二行文字（空 = 默认「相机」）
     * @param pill 圆角块文字（空 = 默认「真实可验」）
     * @param badgeScale 导入图片的尺寸倍率（v0.6.40 用户需求：编辑器拉杆调节，1=默认上限）
     *
     * @return 沿重力方向从画面底边到标记顶部的距离，供右下导航码避让。
     * 整块**不跟随**水印整体透明度（与防伪条原规则一致，底部标识恒清晰）。
     */
    fun drawBottomCorner(
        canvas: Canvas,
        canvasW: Int,
        canvasH: Int,
        code: String?,
        badgeImage: Bitmap?,
        rollDeg: Float = 0f,
        line1: String = "",
        line2: String = "",
        pill: String = "",
        badgeScale: Float = 1f,
        badgeEnabled: Boolean = true,
        fixedBold: Typeface? = null,
        // 仅扩展底栏测量时使用，不改变普通角标的字号与定位。
        measureWidth: ((Float) -> Unit)? = null,
        codeWidthLimit: Float = Float.POSITIVE_INFINITY,
        codeScale: Float = 1f,
    ): Float {
        val hasCode = !code.isNullOrBlank()
        val hasBadge = badgeEnabled
        if (!hasCode && !hasBadge) return 0f
        val w = canvasW.coerceAtLeast(1).toFloat()
        val h = canvasH.coerceAtLeast(1).toFloat()
        val norm = ((rollDeg.roundToInt() % 360) + 360) % 360

        // 重力系里的右下角落点（画面坐标系）。与 AntiCounterfeit 同一套留白：
        // 把「整块」的右下角当锚点，块内所有元素相对它向左上排布。
        val right = w - AntiCounterfeit.stripRightInset(w)
        val bottom = h - AntiCounterfeit.stripBottomInset(h)

        canvas.save()
        // 排布基准点：norm==0 时就是图片坐标里的右下角；非 0 时要先换算到屏幕系，
        // 并以换算后的点为基准（画布已绕该点旋转，局部坐标与重力系同构）。
        // 若这里继续用 right/bottom 排布，画布旋转会把整块搬到错误位置。
        val anchorX: Float
        val anchorY: Float
        if (norm != 0) {
            val rad = Math.toRadians(norm.toDouble())
            val cos = kotlin.math.cos(rad).toFloat()
            val sin = kotlin.math.sin(rad).toFloat()
            val vx = right / w - 0.5f
            val vy = bottom / h - 0.5f
            anchorX = (0.5f + (vx * cos - vy * sin)) * w
            anchorY = (0.5f + (vx * sin + vy * cos)) * h
            canvas.rotate(norm.toFloat(), anchorX, anchorY)
        } else {
            anchorX = right
            anchorY = bottom
        }

        // 同一把画笔负责字高、避让和最终绘制。非目标模板保留原画笔和角标。
        // 防伪行固定用 AntiCounterfeit.stripPaint（系统默认粗体 + 紧凑横缩）：
        // 标准成片该行不是模板字体（noto_sc_badge 会更宽更高，导致「防伪」起始左偏）。
        // 上游防伪码大小滑杆通过 codeScale 缩放字号；模板固定字体不作用于防伪行。
        val codePaint = AntiCounterfeit.stripPaint(w).apply { textSize *= codeScale }
        val badgeHeight = if (hasBadge) {
            if (badgeImage != null) {
                drawImageBadge(canvas, anchorX, anchorY, badgeImage, code.orEmpty(), w, badgeScale, codePaint, measureWidth)
            } else if (line1.isBlank() && line2.isBlank() && pill.isBlank() && defaultBadgeBitmap != null) {
                drawBuiltinBadgeBitmap(canvas, anchorX, anchorY, defaultBadgeBitmap!!, code.orEmpty(), w, measureWidth)
            } else {
                drawDefaultBadge(canvas, anchorX, anchorY, code.orEmpty(), w, line1, line2, pill,
                    fixedBold ?: badgeFont(), codePaint, measureWidth)
            }
        } else 0f
        if (hasCode) {
            // 扩展底栏按固定宽度排版。长码只收窄字距和字宽，避免测量时的占位码影响最终布局。
            if (codeWidthLimit.isFinite()) {
                measureWidth?.invoke(codeWidthLimit)
                val textWidth = codePaint.measureText(AntiCounterfeit.stripText(code!!))
                if (textWidth > codeWidthLimit) codePaint.textScaleX = codeWidthLimit / textWidth
            }
            drawCode(canvas, anchorX, anchorY, code!!, codePaint, w)
        }
        canvas.restore()
        // 仅导航码的避让距离使用固定行高。品牌与防伪文字仍按实测墨迹绘制。
        // 否则先算指纹时的占位码与成片实码字高可能差一两像素，反过来改变采样位置。
        val occupied = badgeHeight + if (hasCode) codePaint.textSize else 0f
        return occupied + AntiCounterfeit.stripBottomInset(if (norm % 180 == 0) h else w)
    }

    /**
     * 反解 L1 字号，使「文字自然宽 + 字间距」正好撑满 [targetW]。
     *
     * 为什么用字间距而不是纯字号：等宽 CJK 下 4 字自然宽 = 4×size，
     * 只靠字号撑满会让字过大；只靠字距又显松散。固定一个小字距（[L1_SPACING]）
     * 再解字号，得到的字号（≈67px）与参考图完全吻合，两行也自然等宽。
     */
    /** 字号的绝对上限（占画面宽比例）：防止极短文案把字撑成巨无霸 */
    private const val MAX_SIZE_RATIO = 0.040f

    /** 字号的绝对下限（占画面宽比例）：防止超长文案把字缩成蚂蚁 */
    private const val MIN_SIZE_RATIO = 0.012f

    /**
     * 反解 L1 字号，使「文字自然宽 + 字间距」正好撑满 [targetW]，并钳在合理区间。
     *
     * 为什么要钳：用户可自定义文案，1 个字时反解出的字号会大到离谱（实测「建」
     * 单字被撑到整块宽度，药丸也跟着变巨），10 个字时又会小到看不清。
     *
     * 为什么用字间距而不是纯字号：等宽 CJK 下 4 字自然宽 = 4×size，
     * 只靠字号撑满会让字过大；只靠字距又显松散。固定一个小字距（[L1_SPACING]）
     * 再解字号，得到的字号（≈67px）与参考图完全吻合。
     */
    private fun fitLine1Size(text: String, targetW: Float, canvasW: Float, font: Typeface): Float {
        val n = text.length
        if (n < 1) return 0f
        val p = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 100f
            typeface = font
            letterSpacing = 0f
            textScaleX = BADGE_SCALE_X
        }
        val naturalAt100 = p.measureText(text)
        if (naturalAt100 <= 0f) return 0f
        val k = if (n < 2) {
            // 单字：不靠字间距，直接按自然宽撑满
            targetW / naturalAt100
        } else {
            // 方程：naturalAt100*k + (100k)*L1_SPACING*(n-1) = targetW
            targetW / (naturalAt100 + 100f * L1_SPACING * (n - 1))
        }
        return (100f * k).coerceIn(canvasW * MIN_SIZE_RATIO, canvasW * MAX_SIZE_RATIO)
    }

    /**
     * 画内置默认角标：L1 大字 + L2 + 半透明圆角块，两行等宽右对齐。
     * [line1]/[line2]/[pill] 为自定义文案，空串回退默认值。
     */
    private fun drawDefaultBadge(
        canvas: Canvas,
        right: Float,
        bottom: Float,
        code: String,
        w: Float,
        line1: String,
        line2: String,
        pill: String,
        font: Typeface,
        codePaint: Paint,
        measureWidth: ((Float) -> Unit)?,
    ): Float {
        val targetW = w * BADGE_W_RATIO
        // 空串回退默认文案（用户在编辑器里清空 = 用默认）
        val text1 = line1.ifBlank { DEFAULT_LINE1 }
        val text2 = line2.ifBlank { DEFAULT_LINE2 }
        val pillText = pill.ifBlank { DEFAULT_PILL }

        // ---- L1：字号按「加固定小字距正好撑满 targetW」反解（比 L2 大，满足"放大"要求）----
        val l1Size = fitLine1Size(text1, targetW, w, font)
        val p1 = textPaint(l1Size, w, font).apply { letterSpacing = L1_SPACING }

        // ---- L2：字号反推，使「第二行 + 间距 + 药丸」正好等于 targetW ----
        // 药丸内字与块高都按 L2 字号成比例 → 整式对 L2 字号线性，一次求解
        val probe = 100f
        val p2Probe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = probe
            typeface = font
            textScaleX = BADGE_SCALE_X
        }
        val pillTextProbe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = probe * PILL_TEXT_PER_L2
            typeface = font
            textScaleX = BADGE_SCALE_X
        }
        val pillHPprobe = probe * PILL_H_PER_TEXT
        // 除固定间距外，其余各项都与 L2 字号成正比 → 整式对字号线性，一次求解即可
        val unitW = paintMeasure(p2Probe, text2) +
            paintMeasure(pillTextProbe, pillText) +
            pillHPprobe * PILL_PAD_PER_H * 2
        val gapAbs = w * LINE2_PILL_GAP_RATIO
        // 同样要钳区间：自定义文案过长/过短时避免字号失控（见 fitLine1Size 注释）
        val l2Size = ((targetW - gapAbs) / unitW * probe)
            .coerceIn(w * MIN_SIZE_RATIO, w * MAX_SIZE_RATIO)
        val pillSize = l2Size * PILL_TEXT_PER_L2
        val pillH = l2Size * PILL_H_PER_TEXT
        val pillPad = pillH * PILL_PAD_PER_H

        val p2 = textPaint(l2Size, w, font)
        val pillTextPaint = textPaint(pillSize, w, font)

        // ---- 自下而上算三层的 y（全部按墨迹边界）----
        // 防伪行基线就在 bottom，其墨顶 = bottom - 墨迹高（用真实码量，别用空串）
        val codeInkTop = if (code.isNotBlank()) {
            bottom - inkHeight(codePaint, AntiCounterfeit.stripText(code))
        } else {
            bottom
        }
        // 角标块底 = 防伪行墨顶再往上留间距
        val badgeBottom = codeInkTop - w * BADGE_CODE_GAP_RATIO
        // L2 行（圆角块）：块底 = 角标块底
        val pillBottom = badgeBottom
        val pillTop = pillBottom - pillH
        // L1 墨底 = L2 墨顶往上留间距；L2 墨迹在圆角块里垂直居中
        val l2InkH = inkHeight(p2, text2)
        val l2InkTop = pillTop + (pillH - l2InkH) / 2f
        val l1InkBottom = l2InkTop - w * L1_L2_GAP_RATIO

        // ---- L1（右对齐，撑满 targetW）----
        val l1InkH = inkHeight(p1, text1)
        val l1InkTop = l1InkBottom - l1InkH
        val jinScale = l1InkH / 57f
        val glyphGap = l1Size * L1_SPACING
        // 原版「今」是定制字标（平顶人字头 + 无「丶」，橙条替代点），单绘矢量路径
        val tail = if (text1 == DEFAULT_LINE1) text1.substring(1) else ""
        val tailW = if (tail.isNotEmpty()) paintMeasure(p1, tail) else 0f
        val l1VisW = if (tail.isNotEmpty()) 59f * jinScale + glyphGap + tailW else paintMeasure(p1, text1)
        val l1Left = right - l1VisW
        if (tail.isNotEmpty()) {
            drawCustomJin(canvas, l1Left, l1InkTop, jinScale, w)
            drawTextInkLeft(canvas, p1, tail, l1Left + 59f * jinScale + glyphGap, l1InkTop, l1InkH)
        } else {
            drawTextInkRight(canvas, p1, text1, right, l1InkTop, l1InkH)
        }

        // ---- 半透明圆角块（右端贴右留白）----
        val pillW = paintMeasure(pillTextPaint, pillText) + pillPad * 2
        val pillRect = RectF(right - pillW, pillTop, right, pillBottom)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PILL_BG
            setShadowLayer(w * 0.004f, w * 0.001f, w * 0.0015f, 0x99000000.toInt())
        }
        val radius = pillH * PILL_RADIUS_RATIO
        canvas.drawRoundRect(pillRect, radius, radius, pillBg)
        // 块内文字：无阴影、深墨色，垂直居中
        val pillFg = Paint(pillTextPaint).apply {
            color = PILL_FG
            clearShadowLayer()
        }
        val pillInkH = inkHeight(pillFg, pillText)
        drawTextInkLeft(canvas, pillFg, pillText, pillRect.left + pillPad, pillTop + (pillH - pillInkH) / 2f, pillInkH)

        // ---- L2：右对齐到圆角块左侧，与块垂直居中 ----
        val line2Right = pillRect.left - gapAbs
        measureWidth?.invoke(maxOf(l1VisW, pillW + gapAbs + paintMeasure(p2, text2)))
        drawTextInkRight(canvas, p2, text2, line2Right, l2InkTop, l2InkH)
        return w * (BADGE_CODE_GAP_RATIO + L1_L2_GAP_RATIO) + (pillH + l2InkH) / 2f + l1InkH
    }

    private data class OuterShadow(val mask: Bitmap, val dx: Int, val dy: Int)
    private val shadows = java.util.WeakHashMap<Bitmap, OuterShadow>()

    // 角标源图只读。按源尺寸模糊一次，预览和成片按相同比例缩放阴影。
    private fun outerShadow(source: Bitmap): OuterShadow = synchronized(shadows) {
        shadows.getOrPut(source) {
            val offset = IntArray(2)
            val paint = Paint().apply {
                val radius = (maxOf(source.width, source.height) * 0.016f).coerceAtLeast(0.5f)
                maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.OUTER)
            }
            val mask = source.extractAlpha(paint, offset)
            OuterShadow(mask, offset[0], offset[1])
        }
    }

    /**
     * 原版「今」字定制字标（1920×2560 真机实测 59×57px 墨迹框，平顶人字头、无「丶」）：
     * 三段填充多边形 + 橙黄小横条替代原本的点，按 [s = 墨高/57] 等比缩放。
     */
    private fun drawCustomJin(canvas: Canvas, left: Float, top: Float, s: Float, w: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            setShadowLayer(w * 0.004f, w * 0.001f, w * 0.0015f, 0x99000000.toInt())
        }
        val polys = listOf(
            floatArrayOf(20f, 0f, 39f, 0f, 59f, 25f, 50f, 25f, 34f, 10f, 25f, 10f, 9f, 25f, 0f, 25f),
            floatArrayOf(5f, 32f, 54f, 32f, 54f, 41f, 5f, 41f),
            floatArrayOf(41f, 34f, 54f, 38f, 50f, 48f, 32f, 57f, 22f, 57f, 40f, 44f),
        )
        for (p in polys) {
            val path = Path().apply {
                moveTo(left + p[0] * s, top + p[1] * s)
                var i = 2
                while (i < p.size) {
                    lineTo(left + p[i] * s, top + p[i + 1] * s)
                    i += 2
                }
                close()
            }
            canvas.drawPath(path, fill)
        }
        canvas.drawRoundRect(
            RectF(left + 25f * s, top + 20f * s, left + 34f * s, top + 26f * s),
            1.2f * s, 1.2f * s,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = JIN_DASH_COLOR },
        )
    }

    /**
     * 画内置默认角标素材（真机原版成片提取的透明 PNG）：按右下锚点等比例定位。
     * 素材本身已含阴影与半透明药丸，不再叠加额外阴影。
     */
    private fun drawBuiltinBadgeBitmap(
        canvas: Canvas,
        right: Float,
        bottom: Float,
        bmp: Bitmap,
        code: String,
        w: Float,
        measureWidth: ((Float) -> Unit)?,
    ): Float {
        val dst = RectF(
            right - w * BUILTIN_LEFT_RATIO,
            bottom - w * BUILTIN_TOP_RATIO,
            right - w * BUILTIN_RIGHT_RATIO,
            bottom - w * BUILTIN_BOTTOM_RATIO,
        )
        val ih = dst.height()
        measureWidth?.invoke(dst.width())
        canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return ih + if (code.isNotBlank()) w * BADGE_CODE_GAP_RATIO else 0f
    }

    /**
     * 画外部导入的角标图片：右对齐。
     * 图片底边同样要给防伪行让位（否则两者重叠），与默认角标的 [badgeBottom] 规则一致。
     *
     * [scaleFactor]（v0.6.40）：用户拉杆的尺寸倍率，直接缩放**上限框**。
     * 不能保留旧版的 `coerceAtMost(1f)`（不许放大到源图像素以上）——小图会被这条
     * 死死卡在原尺寸，拉杆怎么拉都不变。宁可让用户自己选清晰度。
     */
    private fun drawImageBadge(
        canvas: Canvas,
        right: Float,
        bottom: Float,
        bmp: Bitmap,
        code: String,
        w: Float,
        scaleFactor: Float,
        codePaint: Paint,
        measureWidth: ((Float) -> Unit)?,
    ): Float {
        val maxW = w * IMAGE_MAX_W_RATIO * scaleFactor
        // 高度上限也按宽算（见 IMAGE_MAX_H_PER_W 注释）：预览框形状不同也保持一致
        val maxH = w * IMAGE_MAX_H_PER_W * scaleFactor
        val scale = min(maxW / bmp.width, maxH / bmp.height)
        val iw = bmp.width * scale
        val ih = bmp.height * scale
        measureWidth?.invoke(iw)
        // 与默认角标同一套「给防伪行让位」规则
        val codeInkTop = if (code.isNotBlank()) {
            bottom - inkHeight(codePaint, AntiCounterfeit.stripText(code))
        } else {
            bottom
        }
        val badgeBottom = codeInkTop - if (code.isNotBlank()) w * BADGE_CODE_GAP_RATIO else 0f
        val dst = RectF(right - iw, badgeBottom - ih, right, badgeBottom)
        // 只给透明度蒙版着黑色，不对彩色图调用 setShadowLayer，避免同色重影。
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shadow = outerShadow(bmp)
        val left = dst.left + shadow.dx * scale
        val top = dst.top + shadow.dy * scale
        val bounds = RectF(left, top, left + shadow.mask.width * scale, top + shadow.mask.height * scale)
        paint.color = 0x38000000
        canvas.drawBitmap(shadow.mask, null, bounds, paint)
        paint.alpha = 255
        canvas.drawBitmap(bmp, null, dst, paint)
        return ih + if (code.isNotBlank()) w * BADGE_CODE_GAP_RATIO else 0f
    }

    /** 防伪行基线相对右下锚点的上移量（1920W 基准 2px，v0.9.0 真机像素对齐） */
    private const val CODE_BASELINE_UP_RATIO = 2f / 1920f

    /**
     * 「防伪」前缀的横向缩放与描边（v0.9.2 真机像素对齐）：
     * 标准成片「防伪」42px 宽、ink 585；v0.9.1 横缩 0.913 后宽度已对但 ink 仅 490，
     * 需 0.5px 描边补足字重（fakeBold 过粗），横缩相应收到 0.905 抵消描边扩宽。
     * 编码段只需 0.975 横缩 + 0.2px 描边，两段参数不同故从右向左分别绘制。
     */
    private const val CODE_LABEL_SCALE_X = 0.905f
    private const val CODE_LABEL_STROKE = 0.5f
    /**
     * 编码段相对「防伪」基线上移量（v0.9.4 真机像素对齐）：
     * 标准成片编码墨迹 y2519..2538；上移 2px 得 2518..2538（顶高 1px），上移 1.2px 得 2519..2539（底低 1px），
     * 取 1.7px 配合 0.15px 描边让墨顶墨底同时落在标准范围。
     */
    private const val CODE_BODY_UP_RATIO = 1.7f / 1920f

    /** 画防伪码行（沿用 AntiCounterfeit 的画笔与文案，保证与旧版完全一致） */
    private fun drawCode(canvas: Canvas, right: Float, bottom: Float, code: String, paint: Paint, w: Float) {
        val label = com.engcamera.i18n.I18n.t("防伪")
        val body = " " + code
        // 参考图防伪行比品牌两行右侧再收进一点
        val codeRight = right - w * 0.010f
        val baseline = bottom - w * CODE_BASELINE_UP_RATIO
        val bodyW = paint.measureText(body)
        val labelPaint = Paint(paint).apply {
            textScaleX = CODE_LABEL_SCALE_X
            strokeWidth = CODE_LABEL_STROKE
        }
        val labelW = labelPaint.measureText(label)
        canvas.drawText(body, codeRight - bodyW, baseline - w * CODE_BODY_UP_RATIO, paint)
        canvas.drawText(label, codeRight - bodyW - labelW, baseline, labelPaint)
    }

    // ---------- 按墨迹排版的辅助 ----------

    /** 量出文字墨迹高度 */
    private fun inkHeight(paint: Paint, text: String): Float {
        val inkBounds = Rect()
        paint.getTextBounds(text, 0, text.length, inkBounds)
        return inkBounds.height().toFloat().coerceAtLeast(1f)
    }

    private fun paintMeasure(paint: Paint, text: String): Float = paint.measureText(text)

    /**
     * 右对齐画文字，且让**墨迹顶**落在 [inkTop]。
     * 基线 = 墨迹顶 + 墨迹在基线上方的高度（-bounds.top）。
     * 右端用 measureText 计算；有 letterSpacing 时 measureText 已含除末字外的字距，
     * 而末字后不会绘制字距，所以 measureText 正是「可见墨迹宽」，右对齐准确。
     */
    private fun drawTextInkRight(canvas: Canvas, paint: Paint, text: String, right: Float, inkTop: Float, inkH: Float) {
        val inkBounds = Rect()
        paint.getTextBounds(text, 0, text.length, inkBounds)
        val baseline = inkTop - inkBounds.top
        canvas.drawText(text, right - paint.measureText(text), baseline, paint)
    }

    /** 左对齐画文字，且让**墨迹顶**落在 [inkTop] */
    private fun drawTextInkLeft(canvas: Canvas, paint: Paint, text: String, left: Float, inkTop: Float, inkH: Float) {
        val inkBounds = Rect()
        paint.getTextBounds(text, 0, text.length, inkBounds)
        val baseline = inkTop - inkBounds.top
        canvas.drawText(text, left, baseline, paint)
    }

    /** 白字 + 轻阴影（与防伪条同一套参数，整块观感统一） */
    /**
     * 白字 + 轻阴影（与防伪条同一套参数，整块观感统一）。
     * 返回 TextPaint：L1 需要 letterSpacing 撑满行宽，那是 TextPaint 才有的属性。
     */
    private fun textPaint(size: Float, canvasW: Float, font: Typeface): android.text.TextPaint =
        android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = size
            typeface = font
            textScaleX = BADGE_SCALE_X
            isFakeBoldText = true
            setShadowLayer(canvasW * 0.004f, canvasW * 0.001f, canvasW * 0.0015f, 0x99000000.toInt())
        }

    /** 角标专用 CJK 粗体（Application.onCreate 预热；缺失回退 DEFAULT_BOLD 不崩） */
    @Volatile private var badgeTypeface: Typeface? = null
    @Volatile private var defaultBadgeBitmap: Bitmap? = null

    fun ensureFonts(context: android.content.Context) {
        if (badgeTypeface == null) {
            badgeTypeface = runCatching {
                Typeface.createFromAsset(context.assets, "fonts/noto_sc_badge.ttf")
            }.getOrNull()
        }
        if (defaultBadgeBitmap == null) {
            defaultBadgeBitmap = runCatching {
                context.assets.open("fonts/badge_default.png").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }

    private fun badgeFont(): Typeface = badgeTypeface ?: Typeface.DEFAULT_BOLD
}

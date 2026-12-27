package com.engcamera.camera

import android.graphics.Bitmap
import com.engcamera.data.BeautyFilters
import com.engcamera.data.BeautySettings
import kotlin.math.roundToInt

/**
 * 单个滤镜的调色参数（v0.6.85）。
 *
 * 作用顺序：先按亮度做饱和度缩放，再乘各通道色调，最后套对比度与暗部抬升。
 */
internal data class FilterSpec(
    val saturation: Float,
    val contrast: Float,
    val lift: Float,
    val rTint: Float,
    val gTint: Float,
    val bTint: Float,
)

/**
 * 美颜 / 滤镜的纯像素算法（不依赖 Bitmap，便于单元测试直接验证）。
 *
 * - 磨皮：把原图缩到 1/10 并做两遍盒式模糊得到低频肤色，再按 YCbCr 肤色蒙版
 *   只对肤色区域混合，避免把五官边缘、衣物和背景文字磨糊。
 * - 美白：肤色区域明显提亮（蓝通道略多，去黄显白）并轻微降饱和；背景只做极轻提亮。
 * - 瘦脸：画面中央椭圆人像区域按高斯式权重水平向内收缩（反向映射 + 双线性采样）。
 * - 滤镜：亮度饱和度 + 色调 + 对比度/抬升的一套轻量调色，强度 0..100 线性混合。
 */
internal object BeautyTone {

    /** 与 [BeautyFilters.names] 一一对应的滤镜参数 */
    val filters: Array<FilterSpec> = arrayOf(
        FilterSpec(1f, 1f, 0f, 1f, 1f, 1f), // 0 原图
        FilterSpec(1.08f, 1.03f, 4f, 1.02f, 1f, 0.98f), // 1 自然
        FilterSpec(1.05f, 1.04f, 8f, 0.98f, 1.01f, 1.05f), // 2 清透
        FilterSpec(0.94f, 1.05f, 2f, 0.94f, 0.99f, 1.08f), // 3 冷调
        FilterSpec(1.08f, 1.03f, 4f, 1.07f, 1.01f, 0.92f), // 4 暖阳
        FilterSpec(0f, 1.10f, 2f, 1f, 1f, 1f), // 5 黑白
        FilterSpec(0.86f, 1.08f, 6f, 1.03f, 1f, 0.94f), // 6 胶片
    )

    /** 肤色蒙版查找表：r/g/b 各取高 5 位（32^3），一次查表代替每像素 exp 运算 */
    private val skinLut: FloatArray by lazy {
        FloatArray(32 * 32 * 32) { idx ->
            val r = ((idx shr 10) and 31) * 8 + 4
            val g = ((idx shr 5) and 31) * 8 + 4
            val b = (idx and 31) * 8 + 4
            skinMaskExact(r, g, b)
        }
    }

    private fun skinMaskExact(r: Int, g: Int, b: Int): Float {
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
        val dx = (cb - 103f) / 30f
        val dy = (cr - 152f) / 24f
        val d = dx * dx + dy * dy
        return if (d >= 1f) 0f else (1f - d) * (1f - d)
    }

    /** 肤色蒙版（0..1）：YCbCr 色度落在肤色椭圆内为 1，边缘平滑衰减，灰/蓝/绿为 0 */
    fun skinMask(r: Int, g: Int, b: Int): Float =
        skinLut[((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)]

    private fun clampByte(v: Float): Int = (v + 0.5f).toInt().coerceIn(0, 255)

    private fun pack(a: Int, r: Float, g: Float, b: Float): Int =
        (a shl 24) or (clampByte(r) shl 16) or (clampByte(g) shl 8) or clampByte(b)

    /** 单像素调色（filterId 越界按原图；strength 0..1） */
    fun applyFilter(argb: Int, filterId: Int, strength: Float): Int {
        if (filterId <= 0 || filterId >= filters.size) return argb
        val k = strength.coerceIn(0f, 1f)
        if (k <= 0f) return argb
        val spec = filters[filterId]
        val a = argb ushr 24
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val l = 0.299f * r + 0.587f * g + 0.114f * b
        val nr = ((l + (r - l) * spec.saturation) * spec.rTint - 128f) * spec.contrast + 128f + spec.lift
        val ng = ((l + (g - l) * spec.saturation) * spec.gTint - 128f) * spec.contrast + 128f + spec.lift
        val nb = ((l + (b - l) * spec.saturation) * spec.bTint - 128f) * spec.contrast + 128f + spec.lift
        return pack(
            a,
            r + (nr.coerceIn(0f, 255f) - r) * k,
            g + (ng.coerceIn(0f, 255f) - g) * k,
            b + (nb.coerceIn(0f, 255f) - b) * k,
        )
    }

    /**
     * 磨皮 + 美白 + 滤镜的单像素合成。
     *
     * [blurred] 为同位置的低频肤色（仅在 smooth > 0 时参与）；[smooth] / [white] 取 0..1；
     * [filterStrength] 取 0..1。返回处理后的 ARGB。
     */
    fun beautifyPixel(
        orig: Int,
        blurred: Int,
        smooth: Float,
        white: Float,
        filterId: Int,
        filterStrength: Float,
    ): Int {
        val a = orig ushr 24
        var r = ((orig ushr 16) and 0xFF).toFloat()
        var g = ((orig ushr 8) and 0xFF).toFloat()
        var b = (orig and 0xFF).toFloat()
        if (smooth > 0f) {
            val m = skinMask(r.toInt(), g.toInt(), b.toInt()) * smooth.coerceIn(0f, 1f) * 0.82f
            if (m > 0f) {
                val br = ((blurred ushr 16) and 0xFF).toFloat()
                val bg = ((blurred ushr 8) and 0xFF).toFloat()
                val bb = (blurred and 0xFF).toFloat()
                r += (br - r) * m
                g += (bg - g) * m
                b += (bb - b) * m
            }
        }
        if (white > 0f) {
            val w = white.coerceIn(0f, 1f)
            val m = skinMask(r.toInt(), g.toInt(), b.toInt())
            // 肤色占大头并做「蓝通道略多」的去黄提亮；非肤色背景只做等量中性轻提亮
            val skin = 0.86f * m * w
            val bg = 0.12f * (1f - m) * w
            if (skin > 0f || bg > 0f) {
                val nr = r + (255f - r) * (skin * 0.32f + bg * 0.34f)
                val ng = g + (255f - g) * (skin * 0.33f + bg * 0.34f)
                val nb = b + (255f - b) * (skin * 0.40f + bg * 0.34f)
                // 提亮后轻压饱和度，避免肤色发红发黄
                val l = 0.299f * nr + 0.587f * ng + 0.114f * nb
                val ds = 0.10f * skin
                r = nr + (l - nr) * ds
                g = ng + (l - ng) * ds
                b = nb + (l - nb) * ds
            }
        }
        val base = pack(a, r, g, b)
        return if (filterId != 0 && filterStrength > 0f) {
            applyFilter(base, filterId, filterStrength)
        } else {
            base
        }
    }

    /** 两色 ARGB 线性插值（f = 0 取 c0，f = 1 取 c1） */
    fun lerpArgb(c0: Int, c1: Int, f: Float): Int {
        val t = f.coerceIn(0f, 1f)
        val a = (c0 ushr 24) + (((c1 ushr 24) - (c0 ushr 24)) * t).roundToInt()
        val r = ((c0 ushr 16) and 0xFF) + ((((c1 ushr 16) and 0xFF) - ((c0 ushr 16) and 0xFF)) * t).roundToInt()
        val g = ((c0 ushr 8) and 0xFF) + ((((c1 ushr 8) and 0xFF) - ((c0 ushr 8) and 0xFF)) * t).roundToInt()
        val b = (c0 and 0xFF) + (((c1 and 0xFF) - (c0 and 0xFF)) * t).roundToInt()
        return ((a.coerceIn(0, 255)) shl 24) or ((r.coerceIn(0, 255)) shl 16) or
            ((g.coerceIn(0, 255)) shl 8) or b.coerceIn(0, 255)
    }

    /** 低频小图的双线性采样（坐标越界自动夹取） */
    fun sampleBilinear(px: IntArray, sw: Int, sh: Int, fx: Float, fy: Float): Int {
        if (sw <= 0 || sh <= 0 || px.isEmpty()) return 0
        if (sw == 1 && sh == 1) return px[0]
        val x = fx.coerceIn(0f, (sw - 1).toFloat())
        val y = fy.coerceIn(0f, (sh - 1).toFloat())
        val x0 = x.toInt().coerceAtMost((sw - 1).coerceAtLeast(0))
        val y0 = y.toInt().coerceAtMost((sh - 1).coerceAtLeast(0))
        val x1 = (x0 + 1).coerceAtMost(sw - 1)
        val y1 = (y0 + 1).coerceAtMost(sh - 1)
        val fxv = x - x0
        val fyv = y - y0
        val top = lerpArgb(px[y0 * sw + x0], px[y0 * sw + x1], fxv)
        val bottom = lerpArgb(px[y1 * sw + x0], px[y1 * sw + x1], fxv)
        return lerpArgb(top, bottom, fyv)
    }

    /** 对 ARGB 像素做可分离盒式模糊（原地，多遍近似高斯），用于生成磨皮低频底图 */
    fun boxBlur(pixels: IntArray, w: Int, h: Int, radius: Int, passes: Int = 2) {
        if (w <= 0 || h <= 0 || radius <= 0 || pixels.size < w * h) return
        val tmp = IntArray(w * h)
        val span = 2 * radius + 1
        repeat(passes.coerceAtLeast(1)) {
            // 横向
            for (y in 0 until h) {
                val base = y * w
                for (x in 0 until w) {
                    var sa = 0
                    var sr = 0
                    var sg = 0
                    var sb = 0
                    for (k in -radius..radius) {
                        val xx = (x + k).coerceIn(0, w - 1)
                        val p = pixels[base + xx]
                        sa += p ushr 24
                        sr += (p ushr 16) and 0xFF
                        sg += (p ushr 8) and 0xFF
                        sb += p and 0xFF
                    }
                    tmp[base + x] = ((sa / span) shl 24) or ((sr / span) shl 16) or
                        ((sg / span) shl 8) or (sb / span)
                }
            }
            // 纵向
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sa = 0
                    var sr = 0
                    var sg = 0
                    var sb = 0
                    for (k in -radius..radius) {
                        val yy = (y + k).coerceIn(0, h - 1)
                        val p = tmp[yy * w + x]
                        sa += p ushr 24
                        sr += (p ushr 16) and 0xFF
                        sg += (p ushr 8) and 0xFF
                        sb += p and 0xFF
                    }
                    pixels[y * w + x] = ((sa / span) shl 24) or ((sr / span) shl 16) or
                        ((sg / span) shl 8) or (sb / span)
                }
            }
        }
    }

    /**
     * 瘦脸的行变换：把第 [y] 行从 [src] 反向映射写入 [dst]。
     *
     * 脸部椭圆取画面水平居中、垂直 42% 处，半径 0.32w × 0.34h；椭圆内离中线越远、
     * 越靠近中心行，像素越从更外侧采样（水平内收最多约 11% 偏移），椭圆外原样拷贝。
     */
    fun warpRow(src: IntArray, dst: IntArray, width: Int, height: Int, y: Int, amount: Float) {
        if (amount <= 0f || width < 2 || height < 2) {
            src.copyInto(dst, 0, 0, width)
            return
        }
        val cx = (width - 1) * 0.5f
        val rx = width * 0.32f
        val cy = height * 0.42f
        val ry = height * 0.34f
        val ny = (y - cy) / ry
        if (ny <= -1.6f || ny >= 1.6f) {
            src.copyInto(dst, 0, 0, width)
            return
        }
        val ny2 = ny * ny
        val k = amount.coerceIn(0f, 1f) * 0.20f
        for (x in 0 until width) {
            val dx = x - cx
            val nx = dx / rx
            val d = nx * nx + ny2
            if (d >= 1f) {
                dst[x] = src[x]
                continue
            }
            val fall = (1f - d) * (1f - d)
            val sx = x + dx * k * fall
            if (sx <= 0f || sx >= width - 1f) {
                dst[x] = src[x]
                continue
            }
            val x0 = sx.toInt()
            dst[x] = lerpArgb(src[x0], src[x0 + 1], sx - x0)
        }
    }
}

/**
 * 美颜成片处理器（v0.6.85）：在拍照保存阶段对解码转正后的成片做单帧后处理。
 *
 * 全程只有「原图 + 一张输出位图 + 一张 1/10 低频小图」的内存开销，按行读写避免
 * 整幅 IntArray 的额外 50MB 分配；任何异常都原样返回原图，绝不让保存失败。
 */
internal object BeautyProcessor {

    /** 返回处理后的新位图（不修改、不回收 [src]）；未启用或失败时原样返回 [src]。 */
    fun apply(src: Bitmap, settings: BeautySettings): Bitmap {
        val s = settings.clamped()
        if (!s.active) return src
        var out: Bitmap? = null
        return try {
            val w = src.width
            val h = src.height
            if (w <= 0 || h <= 0) return src
            val smooth = s.smooth / 100f
            val white = s.white / 100f
            val slim = s.slim / 100f
            val filterId = if (s.filter in 1 until BeautyFilters.count) s.filter else 0
            val filterK = s.filterStrength / 100f
            val useSmooth = smooth > 0f
            val useWhite = white > 0f
            val useFilter = filterId != 0 && filterK > 0f
            if (!useSmooth && !useWhite && !useFilter && slim <= 0f) return src

            // 1/10 低频小图（只在需要磨皮时生成）
            var sw = 1
            var sh = 1
            var lowPixels: IntArray? = null
            if (useSmooth) {
                sw = (w / 10).coerceAtLeast(1)
                sh = (h / 10).coerceAtLeast(1)
                if (sw > 1 && sh > 1) {
                    val small = Bitmap.createScaledBitmap(src, sw, sh, true)
                    val sp = IntArray(sw * sh)
                    small.getPixels(sp, 0, sw, 0, 0, sw, sh)
                    if (small !== src) small.recycle()
                    BeautyTone.boxBlur(sp, sw, sh, radius = 2, passes = 2)
                    lowPixels = sp
                }
            }

            val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out = dst
            val srcRow = IntArray(w)
            val warped = if (slim > 0f) IntArray(w) else null
            val outRow = IntArray(w)
            val low = lowPixels
            val scaleX = if (low != null && sw > 1) (sw - 1).toFloat() / (w - 1).coerceAtLeast(1) else 0f
            val scaleY = if (low != null && sh > 1) (sh - 1).toFloat() / (h - 1).coerceAtLeast(1) else 0f
            for (y in 0 until h) {
                src.getPixels(srcRow, 0, w, 0, y, w, 1)
                val inRow = if (warped != null) {
                    BeautyTone.warpRow(srcRow, warped, w, h, y, slim)
                    warped
                } else {
                    srcRow
                }
                when {
                    low != null -> {
                        val fy = y * scaleY
                        for (x in 0 until w) {
                            val blurred = BeautyTone.sampleBilinear(low, sw, sh, x * scaleX, fy)
                            outRow[x] = BeautyTone.beautifyPixel(
                                inRow[x], blurred, smooth, white, filterId, filterK,
                            )
                        }
                    }
                    useWhite || useFilter -> {
                        for (x in 0 until w) {
                            outRow[x] = BeautyTone.beautifyPixel(
                                inRow[x], inRow[x], 0f, white, filterId, filterK,
                            )
                        }
                    }
                    else -> inRow.copyInto(outRow, 0, 0, w)
                }
                dst.setPixels(outRow, 0, w, 0, y, w, 1)
            }
            dst
        } catch (t: Throwable) {
            out?.let { if (it !== src) it.recycle() }
            src
        }
    }
}

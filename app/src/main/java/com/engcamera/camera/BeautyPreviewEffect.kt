package com.engcamera.camera

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.camera.view.PreviewView
import com.engcamera.data.BeautySettings

/**
 * 美颜 / 滤镜的**实时取景**（v0.6.86，用户需求 2026-12-27）：打开美颜或滤镜后，
 * 取景器画面本身即时呈现效果，不再只在保存成片时生效。
 *
 * 实现：给 [PreviewView] 挂 [RenderEffect]（仅影响取景画面，水印浮层、按钮、构图线
 * 都在 PreviewView 之外，不会被套效果）。
 * - API 33+：AGSL [RuntimeShader]，按与成片 [BeautyTone] 相同的公式在 GPU 上做
 *   瘦脸（反向映射采样）→ 肤色蒙版磨皮（9 点低频采样）→ 美白 → 滤镜调色。
 *   PreviewView 走 COMPATIBLE（TextureView）模式，内容在 View 树内绘制，可以被 RenderEffect 处理。
 * - API 31–32：没有 AGSL，退化为 [android.graphics.ColorMatrix] 纯滤镜调色
 *   （磨皮 / 美白 / 瘦脸只在成片里生效）。
 * - API < 31：不支持 RenderEffect，保持原样（仅成片生效）。
 *
 * 取景器上只挂一个 [RuntimeShader] 实例，滑杆拖动时只更新 uniform，不重复编译。
 */
internal class BeautyPreviewController(private val view: PreviewView) {

    private var shader: RuntimeShader? = null
    private var shaderFailed = false
    private var matrixFailed = false
    private var last = BeautySettings()

    private val layoutListener = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        // 尺寸从 0 变为实际值，或横竖/画幅变化后分辨率变了：按新尺寸重下 uniform
        if ((r - l) != (or - ol) || (b - t) != (ob - ot)) apply(last)
    }

    init {
        view.addOnLayoutChangeListener(layoutListener)
    }

    /** 设置变化时调用：非激活则清掉取景效果，激活则按当前尺寸套上。 */
    fun update(settings: BeautySettings) {
        last = settings.clamped()
        apply(last)
    }

    private fun apply(s: BeautySettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!s.active) {
                clearEffect()
                return
            }
            if (view.width <= 0 || view.height <= 0) return
            applyShader(s)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyMatrix(s)
        }
    }

    /** 释放：摘掉布局监听并清掉取景效果。 */
    fun release() {
        view.removeOnLayoutChangeListener(layoutListener)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) clearEffect()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun applyShader(s: BeautySettings) {
        if (shaderFailed) return
        val sh = shader ?: runCatching { RuntimeShader(SHADER_SOURCE) }
            .onFailure { shaderFailed = true }
            .getOrNull()
            ?.also { shader = it }
            ?: return
        val p = s.shaderParams()
        runCatching {
            sh.setFloatUniform("resolution", view.width.toFloat(), view.height.toFloat())
            sh.setFloatUniform("smooth", p.smooth)
            sh.setFloatUniform("white", p.white)
            sh.setFloatUniform("slim", p.slim)
            sh.setFloatUniform("filterStrength", p.filterStrength)
            sh.setFloatUniform("saturation", p.saturation)
            sh.setFloatUniform("contrast", p.contrast)
            sh.setFloatUniform("lift", p.lift)
            sh.setFloatUniform("rTint", p.rTint)
            sh.setFloatUniform("gTint", p.gTint)
            sh.setFloatUniform("bTint", p.bTint)
            view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(sh, "frame"))
        }.onFailure {
            shaderFailed = true
            view.setRenderEffect(null)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyMatrix(s: BeautySettings) {
        val p = s.shaderParams()
        if (p.filterStrength <= 0f) {
            clearEffect()
            return
        }
        if (matrixFailed) return
        runCatching {
            val matrix = android.graphics.ColorMatrix(beautyFilterColorMatrix(p))
            view.setRenderEffect(
                RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)),
            )
        }.onFailure {
            matrixFailed = true
            view.setRenderEffect(null)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun clearEffect() {
        runCatching { view.setRenderEffect(null) }
    }

    companion object {
        /**
         * AGSL 着色器（与 [BeautyTone.beautifyPixel] / [BeautyTone.warpRow] 同一套公式）。
         *
         * 坐标 `p` 为 PreviewView 局部像素坐标，`resolution` 为其宽高；输入
         * `frame` 由 RenderEffect 自动绑定为 View 的绘制内容。所有采样坐标夹到
         * `[0.5, size-0.5]` 防止边缘越界。磨皮只在中心像素落在肤色椭圆内时才做
         * 9 点采样（非肤色像素直接跳过，省掉大部分取样的开销）。
         */
        const val SHADER_SOURCE: String = """
uniform shader frame;
uniform float2 resolution;
uniform float smooth;
uniform float white;
uniform float slim;
uniform float filterStrength;
uniform float saturation;
uniform float contrast;
uniform float lift;
uniform float rTint;
uniform float gTint;
uniform float bTint;

float skinMask(float3 c) {
    float r = c.r * 255.0;
    float g = c.g * 255.0;
    float b = c.b * 255.0;
    float cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b;
    float cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b;
    float dx = (cb - 103.0) / 30.0;
    float dy = (cr - 152.0) / 24.0;
    float d = dx * dx + dy * dy;
    float f = max(0.0, 1.0 - d);
    return f * f;
}

float3 tap(float2 p) {
    float2 lo = float2(0.5, 0.5);
    float2 hi = max(lo, resolution - float2(0.5, 0.5));
    float2 q = clamp(p, lo, hi);
    return float3(frame.eval(q).rgb);
}

half4 main(float2 p) {
    float2 size = max(resolution, float2(1.0, 1.0));
    float2 sp = p;
    // 瘦脸：画面中央椭圆内按高斯式权重水平内收（反向映射，最多 20% 幅度 × slim）
    if (slim > 0.0) {
        float cx = (size.x - 1.0) * 0.5;
        float rx = max(1.0, size.x * 0.32);
        float cy = size.y * 0.42;
        float ry = max(1.0, size.y * 0.34);
        float ny = (p.y - cy) / ry;
        if (ny > -1.6 && ny < 1.6) {
            float dx = p.x - cx;
            float nx = dx / rx;
            float d = nx * nx + ny * ny;
            if (d < 1.0) {
                float fall = (1.0 - d) * (1.0 - d);
                sp.x = p.x + dx * (slim * 0.20) * fall;
            }
        }
    }
    float3 c = tap(sp);
    // 磨皮：肤色区域与 8 邻域低频均值混合（约等于成片的 1/10 盒式模糊）
    if (smooth > 0.0) {
        float m = skinMask(c);
        if (m > 0.0) {
            float rr = max(2.0, size.x * 0.022);
            float dg = rr * 0.7;
            float3 acc = c * 2.0;
            acc += tap(sp + float2(rr, 0.0));
            acc += tap(sp + float2(-rr, 0.0));
            acc += tap(sp + float2(0.0, rr));
            acc += tap(sp + float2(0.0, -rr));
            acc += tap(sp + float2(dg, dg));
            acc += tap(sp + float2(-dg, dg));
            acc += tap(sp + float2(dg, -dg));
            acc += tap(sp + float2(-dg, -dg));
            float3 blurred = acc * 0.1;
            c += (blurred - c) * (m * smooth * 0.82);
        }
    }
    // 美白：肤色提亮（蓝通道略多去黄）并轻压饱和；背景只做中性轻提亮
    if (white > 0.0) {
        float mw = skinMask(c);
        float sk = 0.86 * mw * white;
        float bg = 0.12 * (1.0 - mw) * white;
        float3 add = float3(sk * 0.32 + bg * 0.34, sk * 0.33 + bg * 0.34, sk * 0.40 + bg * 0.34);
        float3 lit = c + (float3(1.0) - c) * add;
        float l = dot(lit, float3(0.299, 0.587, 0.114));
        c = mix(lit, float3(l), 0.10 * sk);
    }
    // 滤镜：饱和度 + 三通道色调 + 对比度 / 暗部抬升，按强度混合
    if (filterStrength > 0.0) {
        float l = dot(c, float3(0.299, 0.587, 0.114));
        float3 tinted = (l + (c - l) * saturation) * float3(rTint, gTint, bTint);
        float3 graded = (tinted - float3(0.5)) * contrast + float3(0.5 + lift);
        c = mix(c, clamp(graded, 0.0, 1.0), filterStrength);
    }
    return half4(clamp(c, 0.0, 1.0), 1.0);
}
"""
    }
}

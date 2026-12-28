package com.engcamera.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import android.util.Rational
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.CameraInfo
import androidx.camera.core.ZoomState
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.engcamera.data.FrameRatio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 拍照与录像分开绑定，标准照片保留独立的 4:3 取景范围。
 * 拍照水印走 Bitmap 烧录；录像水印由 VideoWatermarker 录后转码烧录。
 */
class CameraEngine(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
) {

    init {
        // 回到前台就开一个倍率校正窗口（v0.6.51）：切桌面/切别的 app 走 CameraX 的
        // bindToLifecycle 自动停启，`camera` 句柄不变、observeZoom 不会重挂，
        // 所以只能在这里重新开窗。
        lifecycleOwner.lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                openZoomRestoreWindow()
                // 会话恢复是异步的：前几拍 zoomState 可能还是旧会话残留值，
                // 所以隔 150ms 拍一次、最多 10 拍（1.5s），期间持续校正
                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                for (i in 1..10) {
                    handler.postDelayed({
                        val zs = camera?.cameraInfo?.zoomState?.value ?: return@postDelayed
                        applyDesiredZoom(zs)
                    }, 150L * i)
                }
            }
        })
    }

    /**
     * 后置镜头（焦段切换 / 广角 / 微距角色判定用）。
     * [focal] 物理焦距 mm；[eqFocal] 35mm 等效焦距（物理焦距 × 43.27 / 传感器对角线，缺物理尺寸退回物理焦距）。
     * [minFocusDiopter] 最近对焦距离（屈光度，越大能贴得越近；0 = 未知/定焦）。
     * [zoomMin]/[zoomMax] 该镜头自身支持的变焦倍率范围（逻辑多摄主摄可为 0.6× 起）。
     */
    data class BackLens(
        val cameraId: String,
        val label: String,
        val focal: Float = 0f,
        val eqFocal: Float = 0f,
        val minFocusDiopter: Float = 0f,
        val zoomMin: Float = 1f,
        val zoomMax: Float = 10f,
    )

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var analysisExecutor: ExecutorService? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var lastBindKey: String? = null

    /** 点击对焦测光用：绑定时的 PreviewView 坐标换算工厂（屏幕点→传感器测光区域） */
    private var meteringFactory: MeteringPointFactory? = null

    /** 成片目标旋转（跟随持机方向；倒置时 180，照片/视频按听筒朝下生成） */
    @Volatile
    var targetRotation: Int = android.view.Surface.ROTATION_0
        private set

    /** 持机方向变化时更新拍照/录像的目标旋转 */
    fun setTargetRotation(rotation: Int) {
        targetRotation = rotation
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
    }

    /** 变更后由 ViewModel 触发重绑，菜单、预览和输出共用同一份比例。 */
    var frameRatio: FrameRatio = FrameRatio.STANDARD

    data class VideoQuality(
        val label: String,
        val spec: String,
        val quality: Int,
        private val streamWidth: Int,
        private val streamHeight: Int,
    ) {
        // 切比例后显示尺寸会变，持久化时用稳定档位。兼容此前保存的 4:3 裁后尺寸和兜底原尺寸。
        val preferenceKey: String get() = "video:$quality"

        fun matchesPreference(saved: String): Boolean {
            if (saved == preferenceKey || saved == "${streamWidth}×${streamHeight}") return true
            val w = minOf(streamWidth, (streamHeight * (4f / 3f)).roundToInt())
            val h = minOf(streamHeight, (streamWidth / (4f / 3f)).roundToInt())
            return saved == "${w}×${h}"
        }
    }

    @Volatile
    var videoQuality = VideoQuality("960×720", "720p", 1, 1280, 720) // 1=HD

    /** label 显示裁后尺寸，width/height 保留传感器档位供分辨率策略与旧设置使用。 */
    data class PhotoQuality(val label: String, val spec: String, val width: Int, val height: Int) {
        val preferenceKey: String get() = "${width}×${height}"
    }

    /** 当前选中的照片画质；null = 不限制（引擎挑 4:3 最大） */
    @Volatile
    var photoQuality: PhotoQuality? = null

    /**
     * 可选画质列表：按当前镜头真实能力生成（档位来自 CameraX，尺寸来自编码器支持列表，
     * 再按 ViewPort 裁切算出成片实际尺寸），全失败退静态四档。
     */
    fun getSupportedVideoQualities(): List<VideoQuality> {
        val info = selectedLensCameraInfo()
        val supported = info?.let {
            runCatching { QualitySelector.getSupportedQualities(it).toSet() }.getOrNull()
        }
        // CamcorderProfile 只有 int cameraId 的 API（String 形式无），转数字；非常规 id 兜底 0 号机
        val legacyId = info
            ?.let { runCatching { Camera2CameraInfo.from(it).cameraId }.getOrNull() }
            ?.toIntOrNull() ?: 0
        // 编码器真实支持的输入尺寸（传感器横向系）；CameraX 各档按流高度就近选档
        val encoderSizes = info?.let {
            runCatching {
                Camera2CameraInfo.from(it)
                    .getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    ?.getOutputSizes(MediaRecorder::class.java)
                    ?.toList()
            }.getOrNull()
        } ?: emptyList()
        val list = mutableListOf<VideoQuality>()
        for (tier in qualityTiers) {
            if (supported != null && tier.cameraX !in supported) continue
            // 流尺寸：编码器同高最大 → 高度±16 兜底（如 1088）→ CamcorderProfile 申报值 → 标准目标值
            val stream = encoderSizes.filter { it.height == tier.streamHeight }.maxByOrNull { it.width * it.height }
                ?: encoderSizes.filter { abs(it.height - tier.streamHeight) <= 16 }.maxByOrNull { it.width * it.height }
                ?: profileSpec(legacyId, tier.profileQuality)?.first
                ?: Size(tier.fallbackW, tier.fallbackH)
            val fps = profileSpec(legacyId, tier.profileQuality)?.second
            list += videoOption(tier, stream, fps)
        }
        return list.ifEmpty {
            qualityTiers.map { videoOption(it, Size(it.fallbackW, it.fallbackH), null) }
        }
    }

    private fun videoOption(tier: QualityTier, stream: Size, fps: Int?): VideoQuality {
        // 当前档以 CameraX 实际裁切为准（编码器可能额外要求 8/16 像素对齐）。
        val crop = if (tier.id == (if (videoCompatibilityMode) 1 else videoQuality.quality)) videoCapture?.resolutionInfo?.cropRect else null
        val (width, height) = crop?.let { it.width() to it.height() }
            ?: frameRatio.croppedSize(stream.width, stream.height)
        return VideoQuality(
            label = "${width}×${height}",
            spec = tier.specName + (fps?.let { " · ${it}fps" } ?: ""),
            quality = tier.id,
            streamWidth = stream.width,
            streamHeight = stream.height,
        )
    }

    /** CamcorderProfile 设备申报规格 → (尺寸, 帧率)；不可得返回 null */
    private fun profileSpec(legacyId: Int, quality: Int): Pair<Size, Int>? {
        if (!CamcorderProfile.hasProfile(legacyId, quality)) return null
        val p = runCatching { CamcorderProfile.get(legacyId, quality) }.getOrNull() ?: return null
        if (p.videoFrameWidth < 2 || p.videoFrameHeight < 2) return null
        return Size(p.videoFrameWidth, p.videoFrameHeight) to p.videoFrameRate
    }

    /** 从 4:3 JPEG 源中挑最多四档，按所选比例估算裁后尺寸，不改变硬件选档。 */
    fun getSupportedPhotoQualities(): List<PhotoQuality> {
        val info = selectedLensCameraInfo() ?: return emptyList()
        val sizes = runCatching {
            Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?.getOutputSizes(android.graphics.ImageFormat.JPEG)
                ?.toList()
        }.getOrNull() ?: emptyList()
        val ratio43 = sizes
            .filter { abs(it.width.toFloat() / it.height - 4f / 3f) < 0.02f && it.height >= 480 }
            .sortedByDescending { it.width.toLong() * it.height }
        val picked = mutableListOf<Size>()
        for (s in ratio43) {
            if (picked.isEmpty() || s.height < picked.last().height * 0.7f) picked += s
            if (picked.size >= 4) break
        }
        val current = imageCapture?.resolutionInfo
        return picked.map { s ->
            // 优先显示实际协商的照片尺寸。无 ViewPort 的
            // 回退路径可能上报竖屏目标裁切框，此时用横向传感器尺寸重新估算。
            val crop = current?.takeIf { it.resolution == s }?.cropRect
                ?.takeIf { it.width() >= it.height() }
            val (width, height) = crop?.let { it.width() to it.height() }
                ?: frameRatio.croppedSize(s.width, s.height)
            val mp = width.toLong() * height / 1_000_000.0
            PhotoQuality(
                label = "${width}×${height}",
                spec = "约 %.1fMP · ${frameRatio.landscapeLabel}".format(mp),
                width = s.width,
                height = s.height,
            )
        }
    }

    /** 画质档位定义：内部 id ↔ CameraX Quality ↔ CamcorderProfile 常量 + 流高度（编码器选档基准）+ 兜底尺寸 */
    private class QualityTier(
        val id: Int,
        val cameraX: Quality,
        val profileQuality: Int,
        val streamHeight: Int,
        val fallbackW: Int,
        val fallbackH: Int,
        val specName: String,
    )

    private val qualityTiers = listOf(
        QualityTier(4, Quality.UHD, CamcorderProfile.QUALITY_2160P, 2160, 3840, 2160, "2160p"),
        QualityTier(3, Quality.FHD, CamcorderProfile.QUALITY_1080P, 1080, 1920, 1080, "1080p"),
        QualityTier(1, Quality.HD, CamcorderProfile.QUALITY_720P, 720, 1280, 720, "720p"),
        QualityTier(2, Quality.SD, CamcorderProfile.QUALITY_480P, 480, 720, 480, "480p"),
    )

    /** 当前镜头的 CameraInfo（随前后摄/焦段切换）；拿不到返回 null */
    private fun selectedLensCameraInfo(): CameraInfo? {
        val p = provider ?: return null
        return runCatching {
            p.availableCameraInfos.firstOrNull { info ->
                if (frontCamera) {
                    info.lensFacing == CameraSelector.LENS_FACING_FRONT
                } else {
                    val id = selectedLensId
                    if (id == null) {
                        info.lensFacing == CameraSelector.LENS_FACING_BACK
                    } else {
                        runCatching { Camera2CameraInfo.from(info).cameraId == id }.getOrDefault(false)
                    }
                }
            }
        }.getOrNull()
    }

    /** 将画质索引映射为 CameraX Quality 常量 */
    private fun qualityConst(q: VideoQuality): androidx.camera.video.Quality = when (q.quality) {
        4 -> androidx.camera.video.Quality.UHD
        3 -> androidx.camera.video.Quality.FHD
        2 -> androidx.camera.video.Quality.SD
        else -> androidx.camera.video.Quality.HD
    }

    // ---------- 电子变焦 ----------

    /** 当前变焦倍数（zoomState 回流，预览徽标显示用） */
    private val _zoomRatio = MutableStateFlow(1f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    /** 当前镜头支持的变焦范围（捏合夹取用） */
    private val _zoomMin = MutableStateFlow(1f)
    val zoomMin: StateFlow<Float> = _zoomMin.asStateFlow()
    private val _zoomMax = MutableStateFlow(1f)
    val zoomMax: StateFlow<Float> = _zoomMax.asStateFlow()

    private var zoomObserver: Observer<ZoomState>? = null
    private var zoomObservedInfo: CameraInfo? = null

    /** zoomState 是否已真正回流过一次（bind 完成后才有真范围；启动倍率等它再下发） */
    private val _zoomReady = MutableStateFlow(false)
    val zoomReady: StateFlow<Boolean> = _zoomReady.asStateFlow()

    /**
     * 用户**期望**的倍率（v0.6.51，用户反馈 2026-11-30）。
     *
     * 切桌面 / 切别的 app 走的是 CameraX 的 `bindToLifecycle` 自动停启——`ON_STOP` 关相机、
     * `ON_START` 重开，**新相机会话的倍率必然回到 1.0×**。这条路径不经过 ViewModel 的
     * `attachEngine`/`detachEngine`（引擎没被 release），也不触发 `onEngineBound`，
     * 所以那里挂的恢复逻辑根本不会被调用（上一轮只修了"导航返回"那条）。
     * 这里由引擎自己记住期望值，会话重建后补回去，与谁触发的重建无关。
     */
    @Volatile
    private var desiredZoom: Float? = null

    /** 设置电子变焦倍数（自动夹取到当前镜头支持范围）；同时记为用户期望值 */
    fun setZoomRatio(ratio: Float) {
        val cam = camera ?: return
        val zs = cam.cameraInfo.zoomState.value ?: return
        val clamped = ratio.coerceIn(zs.minZoomRatio, zs.maxZoomRatio)
        desiredZoom = clamped
        cam.cameraControl.setZoomRatio(clamped)
    }

    /**
     * 登记用户期望的倍率但不下发（会话还没就绪、或目标就是默认 1× 时用）。
     *
     * 与 [setZoomRatio] 的区别：后者要求 camera 已绑定才生效，绑定前调会被静默忽略；
     * 这里只写期望值，等 `zoomState` 回流时由 [applyDesiredZoom] 补。
     * 登记 1× 也有意义——用户手动回到 1× 后切后台再回来，不该被补成旧的非 1× 值。
     */
    fun rememberDesiredZoom(ratio: Float) {
        desiredZoom = ratio
    }

    /**
     * 会话重建后把期望倍率补回去（v0.6.51）。
     *
     * **时间窗内持续校正**（[zoomRestoreUntilMs]），不是"补一次就收工"：
     * 回到前台时 `camera` 可能还是旧会话的残留句柄、`zoomState` 也还是旧值（恰好等于
     * 期望值），一次性判断会误以为"已对上"从而放弃；等 CameraX 真正重开会话把倍率
     * 刷成 1.0× 时窗口已关，bug 照旧。窗口内只要发现实际值与期望值不符就补。
     *
     * 不会和用户捏合打架：捏合走 [setZoomRatio]，它同时把 [desiredZoom] 更新成新值，
     * 所以手势一开始，"期望值"就等于"实际值"，这里立刻不再插手。
     */
    private fun applyDesiredZoom(zs: ZoomState) {
        if (android.os.SystemClock.elapsedRealtime() > zoomRestoreUntilMs) return
        val want = desiredZoom ?: return
        val clamped = want.coerceIn(zs.minZoomRatio, zs.maxZoomRatio)
        if (abs(zs.zoomRatio - clamped) < 0.01f) return
        camera?.cameraControl?.setZoomRatio(clamped)
    }

    /** 倍率校正窗口的截止时刻（elapsedRealtime ms）；0 = 不在窗口内 */
    @Volatile
    private var zoomRestoreUntilMs = 0L

    /** 开一个校正窗口（[observeZoom] 挂新会话、[onStart] 回前台时调） */
    private fun openZoomRestoreWindow() {
        zoomRestoreUntilMs = android.os.SystemClock.elapsedRealtime() + 3000
    }

    /** 绑定成功后挂 zoomState 监听（换镜头/重绑时切换到新相机实例，旧监听移除） */
    private fun observeZoom() {
        val info = camera?.cameraInfo ?: return
        // 切换比例时可能复用同一个 CameraInfo，但新会话的变焦仍可能重置为 1×。
        openZoomRestoreWindow()
        if (info == zoomObservedInfo) return
        zoomObservedInfo?.let { old -> zoomObserver?.let { old.zoomState.removeObserver(it) } }
        _zoomReady.value = false
        val obs = Observer { zs: ZoomState ->
            _zoomRatio.value = zs.zoomRatio
            _zoomMin.value = zs.minZoomRatio
            _zoomMax.value = zs.maxZoomRatio
            _zoomReady.value = true
            applyDesiredZoom(zs)
        }
        zoomObserver = obs
        zoomObservedInfo = info
        info.zoomState.observe(lifecycleOwner, obs)
    }

    val backLenses = mutableListOf<BackLens>()

    /** 主摄：cameraIdList 里第一个后摄（与 CameraX DEFAULT_BACK_CAMERA 一致；逻辑多摄自带超广角变焦端） */
    var mainLensId: String? = null

    /** 独立广角物理镜头（等效焦距 ≤ 主摄 0.82×）；主摄逻辑变焦已覆盖广角时作兜底 */
    var wideLensId: String? = null

    /** 微距镜头：非主摄里最近对焦距离明显更近（≥ 主摄 1.8 倍屈光度）的后摄（本机 = 超广角物理镜头，3.5cm） */
    var macroLensId: String? = null

    /** null 表示使用 CameraX 默认后摄 */
    var selectedLensId: String? = null
    var frontCamera: Boolean = false

    // 自动模式保留 null 选择器，界面和跨镜头变焦按实际绑定的镜头定位。
    val activeBackLensIndex: Int
        get() {
            if (frontCamera) return -1
            val id = runCatching { camera?.cameraInfo?.let { Camera2CameraInfo.from(it).cameraId } }
                .getOrNull() ?: selectedLensId
            return backLenses.indexOfFirst { it.cameraId == id }
        }

    fun init(onReady: () -> Unit, onError: (Throwable) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    provider = future.get()
                    enumerateBackLenses()
                    onReady()
                } catch (t: Throwable) {
                    onError(t)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /** 主摄自身的变焦下限（<1 表示逻辑多摄自带超广角端） */
    val mainZoomMin: Float
        get() = backLenses.firstOrNull { it.cameraId == mainLensId }?.zoomMin ?: 1f

    /**
     * 枚举后置镜头并判定主摄 / 广角 / 微距角色。
     *
     * v0.6.79 修正：旧版把「焦距最短」的镜头当 1× 基准，本机（PLK110）于是把超广角物理镜头（id 4）
     * 当默认主摄，逻辑多摄主摄（id 0，变焦 0.67×~20×）反被标成 2.4×，广角 / 微距都失效。
     * 现在：主摄 = 第一个后摄；等价焦距用传感器物理尺寸换算（主摄 ≈ 24mm、超广角 ≈ 16mm）；
     * 微距 = 最近对焦距离（屈光度）显著大于主摄的后摄。失败则降级单镜头（走默认后摄）。
     */
    private fun enumerateBackLenses() {
        backLenses.clear()
        mainLensId = null
        wideLensId = null
        macroLensId = null
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            data class Raw(
                val id: String,
                val focal: Float,
                val eqFocal: Float,
                val minFocus: Float,
                val zoomMin: Float,
                val zoomMax: Float,
            )
            val raws = cm.cameraIdList.mapNotNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) != CameraMetadata.LENS_FACING_BACK) {
                    return@mapNotNull null
                }
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    ?.minOrNull() ?: return@mapNotNull null
                val eq = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let { sz ->
                    val diag = kotlin.math.hypot(sz.width.toDouble(), sz.height.toDouble()).toFloat()
                    if (diag > 0f) focal * 43.2666f / diag else focal
                } ?: focal
                val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val zr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                } else null
                Raw(id, focal, eq, minFocus, zr?.lower ?: 1f, zr?.upper ?: 10f)
            }
            if (raws.isEmpty()) return
            // 主摄 = 第一个后摄（cameraIdList 顺序；CameraX 默认后摄亦取第一颗）
            val main = raws.first()
            mainLensId = main.id
            // 标签按相对主摄的等效焦距倍率：主摄 1×、超广角 0.7×、长焦 2.2× …
            // 标签去重（v0.6.21）：重复倍率的追加位次后缀 1×·2 / 1×·3
            val usedLabels = mutableMapOf<String, Int>()
            raws.sortedBy { it.eqFocal }.forEach { r ->
                val ratio = (r.eqFocal / main.eqFocal * 10f).roundToInt() / 10f
                val base = if (ratio == ratio.toInt().toFloat()) "${ratio.toInt()}×" else "${ratio}×"
                val nth = (usedLabels[base] ?: 0) + 1
                usedLabels[base] = nth
                val label = if (nth == 1) base else "$base·$nth"
                backLenses += BackLens(r.id, label, r.focal, r.eqFocal, r.minFocus, r.zoomMin, r.zoomMax)
            }
            // 独立广角：明显广于主摄（≤ 0.82×）的另一颗后摄，取最广那颗
            wideLensId = raws.filter { it.id != main.id && it.eqFocal <= main.eqFocal * 0.82f }
                .minByOrNull { it.eqFocal }?.id
            // 微距：最近对焦距离（屈光度）至少为主摄 1.8 倍的非主摄后摄，取能贴得最近的那颗
            macroLensId = if (main.minFocus > 0f) {
                raws.filter { it.id != main.id && it.minFocus >= main.minFocus * 1.8f }
                    .maxByOrNull { it.minFocus }?.id
            } else null
            selectedLensId = main.id
        } catch (t: Throwable) {
            Log.w(TAG, "enumerateBackLenses failed", t)
            // 枚举失败：不显示焦段按钮，走默认后摄
        }
    }

    fun selectLens(cameraId: String?) {
        selectedLensId = cameraId
    }

    private fun selector(): CameraSelector {
        if (frontCamera) return CameraSelector.DEFAULT_FRONT_CAMERA
        val id = selectedLensId ?: return CameraSelector.DEFAULT_BACK_CAMERA
        return CameraSelector.Builder()
            .requireLensFacing(CameraMetadata.LENS_FACING_BACK)
            .addCameraFilter { infos ->
                infos.filter {
                    runCatching { Camera2CameraInfo.from(it).cameraId == id }.getOrDefault(false)
                }.ifEmpty { infos }
            }
            .build()
    }

    private fun resolution4x3(nativeOnly: Boolean, quality: PhotoQuality? = null): ResolutionSelector =
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (nativeOnly) AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_NONE)
                else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY,
            )
            .apply {
                if (quality != null) {
                    setResolutionStrategy(
                        ResolutionStrategy(
                            Size(quality.width, quality.height),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        ),
                    )
                }
            }
            .build()

    var videoCompatibilityMode = false
        private set

    private fun createVideo(native4x3: Boolean, safeMode: Boolean): VideoCapture<Recorder> {
        val quality = if (safeMode && videoQuality.quality >= 3) Quality.HD else qualityConst(videoQuality)
        val recorder = Recorder.Builder().apply {
            if (native4x3) {
                // 优先同档 4:3；不能为了满足比例静默降到低清档。
                setQualitySelector(QualitySelector.from(quality))
                setAspectRatio(AspectRatio.RATIO_4_3)
            } else {
                setQualitySelector(QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            }
        }.build()
        return VideoCapture.withOutput(recorder).also { it.targetRotation = targetRotation }
    }

    /** 模式切换时重新协商输出；同一会话的重复请求仍可去重。 */
    @SuppressLint("RestrictedApi")
    fun bind(
        previewView: PreviewView,
        videoMode: Boolean,
        analyzer: ImageAnalysis.Analyzer?,
        force: Boolean = false,
        previewTimeouts: Int = 0,
    ): Boolean {
        val p = provider ?: return false
        val ratio = frameRatio
        val displayRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
        val viewportRatio = Rational(ratio.portraitWidth, ratio.portraitHeight)
        val recovery = previewRecovery(videoMode, previewTimeouts)
        val scan = !videoMode && analyzer != null && !recovery.skipAnalysis
        val output = if (videoMode) videoQuality.preferenceKey else "photo:${photoQuality?.preferenceKey}"
        val bindKey = "$frontCamera|$selectedLensId|$output|$ratio|$displayRotation|$scan|$recovery"
        if (!force && bindKey == lastBindKey && camera != null) return true
        meteringFactory = previewView.meteringPointFactory

        fun attempt(plan: CameraStreamPlan, safeVideo: Boolean): Camera? {
            var analysis: ImageAnalysis? = null
            return try {
                p.unbindAll()
                val previewSelector = if (recovery.smallPreview || safeVideo) {
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(ResolutionStrategy(
                            Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        )).build()
                } else resolution4x3(plan.native4x3)
                // Let CameraX choose a compatible preview size on first timeout.
                val preview = Preview.Builder().apply {
                    if (previewTimeouts != 1 || safeVideo) setResolutionSelector(previewSelector)
                }.build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val group = UseCaseGroup.Builder().addUseCase(preview)
                val capture = if (plan.video) null else ImageCapture.Builder()
                    .setResolutionSelector(resolution4x3(plan.native4x3, photoQuality))
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build().also {
                        it.targetRotation = targetRotation
                        group.addUseCase(it)
                    }
                val video = if (plan.video) createVideo(plan.native4x3, safeVideo).also(group::addUseCase) else null
                if (plan.analysis && analyzer != null) {
                    val exec = analysisExecutor
                        ?: Executors.newSingleThreadExecutor().also { analysisExecutor = it }
                    analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolution4x3(nativeOnly = false))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(exec, analyzer)
                    group.addUseCase(analysis)
                }
                if (plan.sharedViewport) {
                    // ViewPort 使用锁定的显示方向，成片旋转独立跟随持机方向。
                    group.setViewPort(
                        ViewPort.Builder(viewportRatio, displayRotation)
                            .setScaleType(ViewPort.FILL_CENTER)
                            .build(),
                    )
                }
                val bound = p.bindToLifecycle(lifecycleOwner, selector(), group.build())
                if (capture != null && !plan.sharedViewport) {
                    val buffer = capture.resolutionInfo?.resolution
                    if (buffer == null || !ratio.matchesBuffer(buffer.width, buffer.height)) {
                        // 只处理非目标比例的源。此后 CameraX 会随 targetRotation 自动对调宽高。
                        capture.setCropAspectRatio(
                            if (targetRotation % 2 == displayRotation % 2) viewportRatio
                            else Rational(ratio.portraitHeight, ratio.portraitWidth),
                        )
                    }
                }
                val id = runCatching { Camera2CameraInfo.from(bound.cameraInfo).cameraId }.getOrNull()
                Log.i(TAG, "bound lens=$id retry=$previewTimeouts plan=$plan " +
                    "preview=${preview.resolutionInfo?.resolution} jpeg=${capture?.resolutionInfo?.resolution} " +
                    "video=${video?.resolutionInfo?.resolution}")
                imageCapture = capture
                videoCapture = video
                videoCompatibilityMode = safeVideo && videoQuality.quality >= 3
                bound
            } catch (e: Exception) {
                analysis?.clearAnalyzer()
                Log.w(TAG, "bind failed ($plan)", e)
                null
            }
        }

        imageCapture = null
        videoCapture = null
        val safeVideo = videoMode && previewTimeouts >= 2
        camera = cameraStreamPlans(ratio, videoMode, scan, previewTimeouts)
            .firstNotNullOfOrNull { attempt(it, safeVideo) }
        if (camera == null && videoMode && !safeVideo) {
            camera = attempt(CameraStreamPlan(video = true), safeVideo = true)
        }
        lastBindKey = if (camera != null) bindKey else null
        observeZoom()
        // 新相机会话不会继承上一会话的 CaptureRequestOptions，绑定后重发防抖/电子屏优化参数
        if (camera != null) applyCaptureTuning()
        return camera != null
    }

    /**
     * 夜景档当前由成片算法兜底提亮（没有低光增强硬件支持时）。拍照时按快门瞬间的值决定
     * 是否对成片调用 [NightEnhancer]。
     */
    @Volatile
    var nightSoftwareActive: Boolean = false
        private set

    // ---------- 拍照防抖 / 电子屏拍摄优化（v0.6.88，对齐今日水印相机） ----------
    /** 拍照防抖：优先开启 OIS 光学防抖；设备没有 OIS 时退回电子防抖（视频 stabilization 模式）。 */
    @Volatile
    var photoStabilization: Boolean = false
        private set

    /** 电子屏拍摄优化：锁定 50Hz 抗闪烁、关闭边缘锐化；成片侧另有轻量低通（ScreenOptimizer）。 */
    @Volatile
    var screenOptimize: Boolean = false
        private set

    /** 夜景场景模式是否已下发（CONTROL_SCENE_MODE_NIGHT）；与防抖/电子屏参数统一在 [applyCaptureTuning] 下发。 */
    private var nightSceneActive: Boolean = false

    fun setPhotoStabilization(enabled: Boolean) {
        if (photoStabilization == enabled) return
        photoStabilization = enabled
        applyCaptureTuning()
    }

    fun setScreenOptimize(enabled: Boolean) {
        if (screenOptimize == enabled) return
        screenOptimize = enabled
        applyCaptureTuning()
    }

    /**
     * 统一把拍摄参数下发给 Camera2 互通层（setCaptureRequestOptions 整组替换，
     * 因此夜景场景模式 / 防抖 / 电子屏优化的开关都在这里一次合成，避免互相清掉）：
     * - 夜景兜底：CONTROL_SCENE_MODE = NIGHT / DISABLED
     * - 拍照防抖：OIS ON（支持时）；不支持 OIS 则 CONTROL_VIDEO_STABILIZATION_MODE ON
     * - 电子屏优化：CONTROL_AE_ANTIBANDING_MODE 50Hz（不支持时 AUTO）+ EDGE_MODE OFF
     */
    private fun applyCaptureTuning() {
        val cam = camera ?: return
        runCatching {
            val chars = runCatching { Camera2CameraInfo.from(cam.cameraInfo) }.getOrNull()
            val builder = CaptureRequestOptions.Builder()
            if (chars != null) {
                if (supportsNightScene()) {
                    builder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_SCENE_MODE,
                        if (nightSceneActive) CaptureRequest.CONTROL_SCENE_MODE_NIGHT
                        else CaptureRequest.CONTROL_SCENE_MODE_DISABLED,
                    )
                }
                if (photoStabilization) {
                    val oisModes = chars.getCameraCharacteristic(
                        CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION,
                    )
                    if (oisModes?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true) {
                        builder.setCaptureRequestOption(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON,
                        )
                    } else {
                        val vsModes = chars.getCameraCharacteristic(
                            CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES,
                        )
                        if (vsModes?.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true) {
                            builder.setCaptureRequestOption(
                                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON,
                            )
                        }
                    }
                }
                if (screenOptimize) {
                    val abModes = chars.getCameraCharacteristic(
                        CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES,
                    )
                    val ab = when {
                        abModes?.contains(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ) == true ->
                            CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ
                        abModes?.contains(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO) == true ->
                            CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
                        else -> null
                    }
                    if (ab != null) {
                        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab)
                    }
                    val edgeModes = chars.getCameraCharacteristic(
                        CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES,
                    )
                    if (edgeModes?.contains(CaptureRequest.EDGE_MODE_OFF) == true) {
                        builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                    }
                }
            }
            Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(builder.build())
        }.onFailure { Log.w(TAG, "applyCaptureTuning failed", it) }
    }

    /**
     * 闪光灯档位：0 关闭 / 1 自动 / 2 打开 / 3 常亮 / 4 夜景。
     * 打开 = 拍照瞬间闪光；常亮 = 手电筒持续点亮。
     * 夜景（v0.6.82，对齐今日水印相机「任意设备可选」）三级兜底：
     * 1) 低光增强（CameraX LowLightBoost）；
     * 2) 设备申报了夜景场景模式则下发 CONTROL_SCENE_MODE_NIGHT；
     * 3) 以上都没有时 [nightSoftwareActive]=true，成片解码后单帧提亮。
     */
    fun setFlashMode(flashIndex: Int) {
        val mode = when (flashIndex) {
            1 -> ImageCapture.FLASH_MODE_AUTO
            2 -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        imageCapture?.flashMode = mode
        val control = camera?.cameraControl
        runCatching { control?.enableTorch(flashIndex == 3) }
        val night = flashIndex == 4
        val lowLightSupported = camera?.cameraInfo?.isLowLightBoostSupported == true
        if (lowLightSupported) {
            runCatching { control?.enableLowLightBoostAsync(night) }
        }
        nightSceneActive = night && !lowLightSupported && supportsNightScene()
        nightSoftwareActive = night && !lowLightSupported
        applyCaptureTuning()
    }

    /** 设备申报的场景模式里是否有 NIGHT（低光增强不可用时的第二级兜底） */
    private fun supportsNightScene(): Boolean = runCatching {
        val info = camera?.cameraInfo ?: return@runCatching false
        val modes = Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)
            ?: return@runCatching false
        modes.contains(CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
    }.getOrDefault(false)

    /**
     * 点击对焦测光：x/y 为预览控件内像素坐标，经 meteringPointFactory 换算成
     * 传感器测光区域，同时下发 AF/AE/AWB，4 秒后自动取消回连续模式。
     * 返回是否已下发（相机未就绪或设备不支持该组合时 false）。
     */
    fun focusMeter(x: Float, y: Float): Boolean {
        val cam = camera ?: return false
        val factory = meteringFactory ?: return false
        return try {
            val action = FocusMeteringAction.Builder(
                factory.createPoint(x, y),
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB,
            )
                .setAutoCancelDuration(4, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            if (cam.cameraInfo.isFocusMeteringSupported(action)) {
                cam.cameraControl.startFocusAndMetering(action)
                true
            } else {
                false
            }
        } catch (t: Throwable) {
            Log.w(TAG, "focusMeter failed", t)
            false
        }
    }

    fun takePhoto(file: File, onResult: (Boolean) -> Unit) {
        val cap = imageCapture
        if (cap == null) {
            onResult(false)
            return
        }
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        cap.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onResult(true)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "JPEG capture failed: ${exception.imageCaptureError}", exception)
                    onResult(false)
                }
            },
        )
    }

    fun startRecording(file: File, withAudio: Boolean, onEvent: (VideoRecordEvent) -> Unit): Recording? {
        val vc = videoCapture
        if (vc == null) return null
        return try {
            val pending = vc.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
            if (withAudio) pending.withAudioEnabled()
            pending.start(ContextCompat.getMainExecutor(context), onEvent)
        } catch (t: Throwable) {
            Log.w(TAG, "startRecording failed", t)
            null
        }
    }

    fun unbind() {
        provider?.unbindAll()
    }

    fun release() {
        zoomObservedInfo?.let { old -> zoomObserver?.let { old.zoomState.removeObserver(it) } }
        unbind()
        analysisExecutor?.shutdown()
        analysisExecutor = null
    }

    private companion object {
        const val TAG = "CameraEngine"
    }
}

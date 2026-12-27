package com.engcamera.camera

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * 声控拍照口令匹配（v0.6.88，纯 Kotlin 便于单测）。
 * 支持中文常用口令与英文近似说法；大小写、首尾空白不敏感。
 */
internal object VoicePhrases {
    private val KEYWORDS = listOf(
        "拍照", "拍一张", "茄子", "照相", "咔嚓", "开始拍照",
        "take photo", "take a photo", "capture", "cheese", "shoot",
    )

    fun matches(phrases: List<String>): Boolean = phrases.any { raw ->
        val s = raw.trim().lowercase()
        s.isNotEmpty() && KEYWORDS.any { s.contains(it) }
    }
}

/**
 * 声控拍照（v0.6.88，对齐今日水印相机）：常驻系统语音识别，听到「拍照 / 茄子」等口令触发快门。
 *
 * - 仅在相机页拍照取景、用户开启「声控拍照」且已授权麦克风时运行；
 * - 识别结束或出错后短延迟自动重启，形成持续监听；权限被拒等不可恢复错误直接停掉；
 * - 触发带冷却，避免同一次口令的 partial / final 结果连续拍多张。
 */
internal class VoiceShutter(
    private val context: Context,
    private val onTrigger: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var restarting = false
    private var lastTriggerAt = 0L

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            Log.d(TAG, "speech error $error")
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                error == SpeechRecognizer.ERROR_CLIENT && !running
            ) {
                stop()
                return
            }
            // RECOGNIZER_BUSY 等给更长一点的退避，其余 350ms 后重启
            scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 900L else RESTART_DELAY_MS)
        }

        override fun onResults(results: Bundle?) {
            handle(results)
            scheduleRestart(RESTART_DELAY_MS)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            handle(partialResults)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun start() {
        if (running) return
        if (!isAvailable(context)) {
            Log.w(TAG, "speech recognition unavailable on this device")
            return
        }
        running = true
        startListening()
    }

    fun stop() {
        running = false
        main.removeCallbacksAndMessages(null)
        restarting = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun startListening() {
        if (!running) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { startListening() }
            return
        }
        if (recognizer == null) {
            recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }
                .onFailure { Log.w(TAG, "createSpeechRecognizer failed", it) }
                .getOrNull()
            recognizer?.setRecognitionListener(listener)
        }
        val rec = recognizer ?: run {
            running = false
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        runCatching { rec.startListening(intent) }
            .onFailure {
                Log.w(TAG, "startListening failed", it)
                scheduleRestart(900L)
            }
    }

    private fun handle(results: Bundle?) {
        if (!running) return
        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (!VoicePhrases.matches(texts)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerAt < COOLDOWN_MS) return
        lastTriggerAt = now
        onTrigger()
        // 触发后取消当前识别并重启，避免同一句话的后续 partial/final 继续命中
        runCatching { recognizer?.cancel() }
        scheduleRestart(RESTART_DELAY_MS)
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!running || restarting) return
        restarting = true
        main.postDelayed({
            restarting = false
            if (running) startListening()
        }, delayMs)
    }

    companion object {
        private const val TAG = "VoiceShutter"
        const val COOLDOWN_MS = 1800L
        const val RESTART_DELAY_MS = 350L

        fun isAvailable(context: Context): Boolean =
            runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }
}

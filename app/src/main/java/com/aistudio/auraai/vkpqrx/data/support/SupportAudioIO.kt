package Shabaz.aura.ai.data.support

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Records compressed AAC `.m4a` voice messages for Support Chat with duration tracking,
 * cancellation cleanup, and safe resource teardown.
 */
class SupportAudioRecorder(
    private val context: Context,
) {
    companion object {
        const val MAX_DURATION_MS = 5 * 60 * 1000L
        const val MIN_DURATION_MS = 600L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAtMs: Long = 0L
    private var timerJob: Job? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    data class RecordedAudio(
        val file: File,
        val durationMs: Long,
    )

    fun start(onMaxDuration: () -> Unit = {}): Result<Unit> = runCatching {
        stopInternal(deleteFile = true)
        _error.value = null
        val dir = File(context.cacheDir, "support_recordings").apply { mkdirs() }
        val file = File(dir, "voice_${UUID.randomUUID().toString().take(12)}.m4a")

        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(96_000)
            mr.setAudioSamplingRate(44_100)
            mr.setMaxDuration(MAX_DURATION_MS.toInt())
            mr.setOutputFile(file.absolutePath)
            mr.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    onMaxDuration()
                }
            }
            mr.prepare()
            mr.start()
        } catch (t: Throwable) {
            runCatching { mr.reset() }
            runCatching { mr.release() }
            file.delete()
            _error.value = t.message ?: "Unable to start microphone recording."
            throw t
        }

        recorder = mr
        currentFile = file
        startedAtMs = System.currentTimeMillis()
        _elapsedMs.value = 0L
        _isRecording.value = true

        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _isRecording.value) {
                val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                _elapsedMs.value = elapsed
                if (elapsed >= MAX_DURATION_MS) {
                    onMaxDuration()
                    break
                }
                delay(150L)
            }
        }
    }

    fun stop(): Result<RecordedAudio> = runCatching {
        val file = currentFile
        val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(_elapsedMs.value)
        val stoppedCleanly = stopInternal(deleteFile = false)
        require(stoppedCleanly && file != null && file.isFile && file.length() > 0L) {
            file?.delete()
            "Voice recording failed or captured no audio."
        }
        if (elapsed < MIN_DURATION_MS) {
            file.delete()
            error("Voice recording was too short. Hold or speak for at least 1 second.")
        }
        RecordedAudio(file = file, durationMs = elapsed)
    }

    fun cancel() {
        stopInternal(deleteFile = true)
    }

    fun clearError() {
        _error.value = null
    }

    private fun stopInternal(deleteFile: Boolean): Boolean {
        timerJob?.cancel()
        timerJob = null
        val mr = recorder
        recorder = null
        val file = currentFile
        if (deleteFile) currentFile = null
        var stopped = true
        if (mr != null) {
            try {
                mr.stop()
            } catch (_: Throwable) {
                stopped = false
            } finally {
                runCatching { mr.reset() }
                runCatching { mr.release() }
            }
        } else {
            stopped = false
        }
        if (deleteFile) {
            file?.delete()
        } else {
            currentFile = null
        }
        _isRecording.value = false
        _elapsedMs.value = 0L
        return stopped
    }
}

/**
 * Single-active MediaPlayer controller for Support Chat voice message bubbles.
 */
class SupportAudioPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _activeMessageId = MutableStateFlow<String?>(null)
    val activeMessageId: StateFlow<String?> = _activeMessageId.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun togglePlay(messageId: String, file: File) {
        _error.value = null
        if (_activeMessageId.value == messageId && player != null) {
            val p = player ?: return
            if (_isPlaying.value) {
                runCatching { p.pause() }
                _isPlaying.value = false
                progressJob?.cancel()
            } else {
                runCatching { p.start() }
                _isPlaying.value = true
                startProgressLoop()
            }
            return
        }

        stop()
        if (!file.isFile || file.length() <= 0L) {
            _error.value = "Audio file is unavailable."
            return
        }

        val mp = MediaPlayer()
        try {
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener {
                _isPlaying.value = false
                _positionMs.value = 0L
                progressJob?.cancel()
                runCatching { it.seekTo(0) }
            }
            mp.setOnErrorListener { _, _, _ ->
                _error.value = "Could not play audio message."
                stop()
                true
            }
            mp.prepare()
            val total = mp.duration.toLong().coerceAtLeast(0L)
            player = mp
            _activeMessageId.value = messageId
            _durationMs.value = total
            _positionMs.value = 0L
            mp.start()
            _isPlaying.value = true
            startProgressLoop()
        } catch (t: Throwable) {
            runCatching { mp.release() }
            _error.value = t.message ?: "Unsupported audio format."
            stop()
        }
    }

    fun seekTo(messageId: String, targetMs: Long) {
        val p = player ?: return
        if (_activeMessageId.value != messageId) return
        val clamped = targetMs.coerceIn(0L, _durationMs.value.coerceAtLeast(0L))
        runCatching {
            p.seekTo(clamped.toInt())
            _positionMs.value = clamped
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        val p = player
        player = null
        if (p != null) {
            runCatching {
                if (p.isPlaying) p.stop()
            }
            runCatching { p.release() }
        }
        _activeMessageId.value = null
        _isPlaying.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
    }

    fun release() {
        stop()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive && _isPlaying.value) {
                val p = player ?: break
                runCatching {
                    _positionMs.value = p.currentPosition.toLong().coerceAtLeast(0L)
                    if (_durationMs.value <= 0L) {
                        _durationMs.value = p.duration.toLong().coerceAtLeast(0L)
                    }
                }
                delay(120L)
            }
        }
    }
}

internal fun formatAudioDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

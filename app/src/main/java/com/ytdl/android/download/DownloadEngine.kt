package com.ytdl.android.download

import android.content.Context
import android.net.Uri
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

data class FormatInfo(
    val formatId: String,
    val description: String,
    val extension: String,
    val height: Int,
    val vcodec: String
)

data class VideoMeta(
    val title: String,
    val thumbnail: String?,
    val duration: Int,
    val formats: List<FormatInfo>
)

enum class DownloadMode {
    VIDEO_WITH_AUDIO,  // MP4 with video + audio
    AUDIO_ONLY         // MP3 audio only
}

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Initializing(val step: String) : DownloadState()
    data class FetchingInfo(val url: String) : DownloadState()
    data class Ready(val info: VideoMeta) : DownloadState()
    data class Downloading(val progress: Float, val eta: String) : DownloadState()
    data class Done(val filePath: String) : DownloadState()
    data class Error(val message: String) : DownloadState()
}

class DownloadEngine(private val context: Context) {

    companion object {
        private const val TAG = "YTDL_Engine"
        private const val INIT_TIMEOUT = 120_000L
    }

    private val logFile = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "ytdl_log.txt")

    private fun log(msg: String) {
        Log.d(TAG, msg)
        try { logFile.appendText("${System.currentTimeMillis()} | $msg\n") } catch (_: Exception) {}
    }

    private fun logError(msg: String, e: Throwable) {
        Log.e(TAG, msg, e)
        try {
            logFile.appendText("${System.currentTimeMillis()} | ERROR: $msg\n")
            logFile.appendText("${System.currentTimeMillis()} |   ${e.javaClass.simpleName}: ${e.message}\n")
            e.cause?.let {
                logFile.appendText("${System.currentTimeMillis()} |   Caused by: ${it.javaClass.simpleName}: ${it.message}\n")
            }
        } catch (_: Exception) {}
    }

    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state

    @Volatile
    private var isInitialized = false

    @Volatile
    private var currentProcessId: String? = null

    private suspend fun init() = withContext(Dispatchers.IO) {
        if (isInitialized) return@withContext

        log("Starting yt-dlp initialization...")
        _state.value = DownloadState.Initializing("Setting up yt-dlp engine...")

        try {
            withTimeout(INIT_TIMEOUT) {
                YoutubeDL.getInstance().init(context)
            }
            val ver = YoutubeDL.getInstance().version(context)
            isInitialized = true
            log("yt-dlp initialized: v$ver")
        } catch (e: Exception) {
            logError("init() threw", e)
            isInitialized = false
            _state.value = DownloadState.Error("Init failed:\n${e.message}")
            return@withContext
        }

        // Try update
        _state.value = DownloadState.Initializing("Updating yt-dlp...")
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context)
            val newVer = YoutubeDL.getInstance().version(context)
            log("yt-dlp updated to: v$newVer")
        } catch (e: Exception) {
            logError("update failed, using existing", e)
        }

        // Initialize FFmpeg (needed for audio extraction / merging)
        _state.value = DownloadState.Initializing("Setting up ffmpeg...")
        try {
            FFmpeg.getInstance().init(context)
            log("ffmpeg initialized OK")
        } catch (e: Exception) {
            logError("ffmpeg init failed", e)
            // Not fatal — video-only downloads may still work
        }
    }

    suspend fun fetchVideoInfo(url: String) = withContext(Dispatchers.IO) {
        init()
        if (!isInitialized) return@withContext

        _state.value = DownloadState.FetchingInfo(url)
        try {
            val info = YoutubeDL.getInstance().getInfo(url)

            val formats = (info.formats ?: emptyList())
                .filter { f: VideoFormat -> f.height > 0 && f.vcodec != null && f.vcodec != "none" && f.vcodec?.isNotEmpty() == true }
                .distinctBy { f: VideoFormat -> f.height }
                .sortedByDescending { f: VideoFormat -> f.height }
                .map { f: VideoFormat ->
                    FormatInfo(
                        formatId = f.formatId ?: "",
                        description = "${f.height}p${if (f.fps > 0) " ${f.fps}fps" else ""}",
                        extension = f.ext ?: "mp4",
                        height = f.height,
                        vcodec = f.vcodec ?: ""
                    )
                }

            val meta = VideoMeta(
                title = info.title ?: "Unknown",
                thumbnail = info.thumbnail,
                duration = info.duration,
                formats = formats
            )
            _state.value = DownloadState.Ready(meta)
        } catch (e: Exception) {
            logError("fetchVideoInfo failed", e)
            _state.value = DownloadState.Error(e.message ?: "Failed to fetch info")
        }
    }

    suspend fun download(
        url: String,
        quality: Int = 720,
        mode: DownloadMode = DownloadMode.VIDEO_WITH_AUDIO,
        customOutputDir: String? = null
    ) = withContext(Dispatchers.IO) {
        init()
        if (!isInitialized) return@withContext

        try {
            val outputDir = if (customOutputDir != null) {
                File(customOutputDir).also { it.mkdirs() }
            } else {
                getOutputDir()
            }
            currentProcessId = "ytdl_${System.currentTimeMillis()}"

            val request = YoutubeDLRequest(url)

            when (mode) {
                DownloadMode.AUDIO_ONLY -> {
                    request.addOption("-x")  // extract audio
                    request.addOption("--audio-format", "mp3")
                    request.addOption("--audio-quality", "0")  // best
                    request.addOption("--embed-thumbnail")
                    request.addOption("-o", "${outputDir.absolutePath}/%(title)s.%(ext)s")
                }
                DownloadMode.VIDEO_WITH_AUDIO -> {
                    // Use progressive formats (video+audio already combined)
                    // avoids the merge step entirely since ffmpeg may not work in the library
                    request.addOption("-f",
                        "b[height<=$quality][ext=mp4]/b[height<=$quality]/b[ext=mp4]/b"
                    )
                    request.addOption("--remux-video", "mp4")
                    request.addOption("-o", "${outputDir.absolutePath}/%(title)s.%(ext)s")
                }
            }

            request.addOption("--no-mtime")
            request.addOption("--no-check-certificates")

            val pid = currentProcessId!!

            YoutubeDL.getInstance().execute(request, pid) { progress: Float, etaInSeconds: Long, line: String ->
                val percent = progress / 100f
                val etaSec = etaInSeconds.toInt()
                val eta = if (etaSec > 60) "%dm %ds".format(etaSec / 60, etaSec % 60) else "${etaSec}s"
                _state.value = DownloadState.Downloading(percent, eta)
            }

            if (currentProcessId == null) {
                _state.value = DownloadState.Idle
                return@withContext
            }

            // Find the downloaded file
            val ext = if (mode == DownloadMode.AUDIO_ONLY) "mp3" else "mp4"
            val files = outputDir.listFiles()?.filter { it.extension == ext && it.length() > 0 }
            val file = files?.maxByOrNull { it.lastModified() }
            _state.value = DownloadState.Done(file?.absolutePath ?: outputDir.absolutePath)
        } catch (e: YoutubeDLException) {
            _state.value = DownloadState.Error(e.message ?: "Download failed")
        } catch (e: InterruptedException) {
            _state.value = DownloadState.Idle
        } catch (e: Exception) {
            logError("download failed", e)
            _state.value = DownloadState.Error(e.message ?: "Download failed")
        }
    }

    fun cancelDownload() {
        currentProcessId?.let {
            YoutubeDL.getInstance().destroyProcessById(it)
        }
        currentProcessId = null
        _state.value = DownloadState.Idle
    }

    private fun getOutputDir(): File {
        val dir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), "ytdl")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun reset() {
        _state.value = DownloadState.Idle
    }
}

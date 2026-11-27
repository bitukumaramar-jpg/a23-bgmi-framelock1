package com.a23.bgmiframelock.engine

import android.os.SystemClock
import com.a23.bgmiframelock.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FpsTelemetry(val fps: Float, val frameTimeMs: Float, val activeLayer: String?)

class SurfaceFlingerFpsReader {
    private var lastLayerName: String? = null
    private var lastTotalFrames: Long = -1L
    private var lastSampleTimeMs: Long = 0L

    suspend fun enableTimeStats() = withContext(Dispatchers.IO) {
        resetState()
        ShizukuBridge.runCommand("dumpsys SurfaceFlinger --timestats -clear -enable")
    }

    fun resetState() {
        lastLayerName = null; lastTotalFrames = -1L; lastSampleTimeMs = 0L
    }

    suspend fun sample(): FpsTelemetry = withContext(Dispatchers.IO) {
        val nowMs = SystemClock.elapsedRealtime()
        val res = ShizukuBridge.runCommand("dumpsys SurfaceFlinger --timestats -dump")
        if (!res.isSuccess || res.output.isBlank()) return@withContext FpsTelemetry(0f, 0f, null)

        val candidates = parseBgmiLayerFrames(res.output)
        if (candidates.isEmpty()) return@withContext FpsTelemetry(0f, 0f, null)

        val (layerName, totalFrames) = candidates.sortedWith(
            compareByDescending<Pair<String, Long>> { it.first.contains("SurfaceView", ignoreCase = true) }
                .thenByDescending { it.second }
        ).first()

        if (lastLayerName != layerName || lastTotalFrames < 0L || totalFrames < lastTotalFrames) {
            lastLayerName = layerName; lastTotalFrames = totalFrames; lastSampleTimeMs = nowMs
            return@withContext FpsTelemetry(0f, 0f, layerName)
        }

        val elapsedSec = (nowMs - lastSampleTimeMs) / 1000f
        val deltaFrames = totalFrames - lastTotalFrames
        lastTotalFrames = totalFrames; lastSampleTimeMs = nowMs

        if (elapsedSec <= 0.05f || deltaFrames <= 0L) return@withContext FpsTelemetry(0f, 0f, layerName)
        val fps = (deltaFrames / elapsedSec).coerceIn(0f, 90f)
        FpsTelemetry(fps, if (fps > 0.1f) 1000f / fps else 0f, layerName)
    }

    private fun parseBgmiLayerFrames(dump: String): List<Pair<String, Long>> {
        val results = mutableListOf<Pair<String, Long>>()
        var currentLayer: String? = null
        var isTarget = false
        for (rawLine in dump.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("layerName")) {
                val name = line.substringAfter("=", "").trim()
                currentLayer = name
                isTarget = name.contains(BgmiTweakEngine.BGMI_PKG, ignoreCase = true) ||
                    (name.contains("SurfaceView", ignoreCase = true) && name.contains("pubg", ignoreCase = true))
            } else if (isTarget && line.startsWith("totalFrames")) {
                line.substringAfter("=", "").trim().toLongOrNull()?.let { c ->
                    currentLayer?.let { results.add(it to c) }
                }
            }
        }
        return results
    }
}

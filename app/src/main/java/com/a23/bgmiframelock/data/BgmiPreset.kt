package com.a23.bgmiframelock.data

import kotlin.math.roundToInt

enum class BgmiPreset(val title: String, val ratio: Float, val pixelReductionLabel: String, val useCase: String) {
    CLASSIC_SHARP_60("Classic Sharp 60", 0.75f, "-44% pixels", "Erangel / Miramar long-range spotting"),
    HARDCORE_COMBAT_60("Hardcore Combat 60", 0.65f, "-58% pixels", "Hot drops, Bootcamp, TDM, heavy squad fights (Default)"),
    EXTREME_THERMAL_SURVIVAL("Extreme Thermal Survival", 0.55f, "-70% pixels", "Final circles, hot ambient temps (>35°C room)");

    fun effectiveResolutionLabel(): String = "~${(2408 * ratio).roundToInt()} x ${(1080 * ratio).roundToInt()}"

    companion object {
        fun effectiveResolutionFor(ratio: Float): String {
            val c = ratio.coerceIn(0.50f, 0.90f)
            return "~${(2408 * c).roundToInt()} x ${(1080 * c).roundToInt()} (-${((1f - c * c) * 100f).roundToInt()}% pixels)"
        }
    }
}

data class UserSettings(
    val downscaleRatio: Float = BgmiPreset.HARDCORE_COMBAT_60.ratio,
    val hudLocked: Boolean = false,
    val frozenPackages: Set<String> = emptySet(),
    val completedGuideSteps: Set<String> = emptySet()
)

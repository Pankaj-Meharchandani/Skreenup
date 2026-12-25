package com.example.skreenup.ui.models

import kotlinx.serialization.Serializable

@Serializable
data class EditorConfig(
    val selectedDeviceName: String,
    val screenshotUris: List<String> = emptyList(),
    val deviceLayers: List<DeviceLayer> = emptyList(),
    val backgroundType: String,
    val backgroundColor: Int,
    val gradientColors: List<Int>,
    val backgroundImageUri: String? = null,
    val backgroundImageOffsetX: Float = 0f,
    val backgroundImageOffsetY: Float = 0f,
    val backgroundImageScale: Float = 1.0f,
    val backgroundImageBlur: Float = 0f,
    val backgroundPattern: String = "NONE",
    val patternColor: Int = 0xFFFFFFFF.toInt(),
    val patternAlpha: Float = 0.1f,
    val patternScale: Float = 1.0f,
    val screenBackgroundColor: Int,
    val textLayers: List<OverlayLayer> = emptyList(),
    // Legacy fields for migration
    val heading: String = "",
    val subheading: String = "",
    val headingFont: String = "POPPINS",
    val subheadingFont: String = "POPPINS",
    val headingSize: Float = 60f,
    val subheadingSize: Float = 40f,
    val textGap: Float = 20f,
    val textOffsetX: Float = 0f,
    val textOffsetY: Float = 0f,
    val textColor: Int = -1,
    val textAlign: String = "CENTER",
    val textAlignment: String = "CENTER",
    val headingBold: Boolean = true,
    val subheadingBold: Boolean = false,
    val textShadow: Boolean = true,
    val textZIndex: Int = 1,
    // End legacy
    val scale: Float = 0.8f,
    val imageScale: Float = 1.0f,
    val screenshotRotation: Float = 0f,
    val aspectRatio: String,
    val customAspectRatioWidth: Float = 1f,
    val customAspectRatioHeight: Float = 1f,
    val frameOffsetX: Float = 0f,
    val frameOffsetY: Float = 0f,
    val screenshotOffsetX: Float = 0f,
    val screenshotOffsetY: Float = 0f,
    val rotation: Float = 0f,
    val showReflection: Boolean = true,
    val shadowIntensity: Float = 0.3f,
    val shadowSoftness: Float = 1.0f,
    val deviceFramePosition: Int = -1, // -1 means at the bottom (behind all)
    val showWatermark: Boolean = false,
    val watermarkText: String = "Made with Skreenup"
)

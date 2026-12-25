package com.example.skreenup.ui.models

import androidx.compose.runtime.Immutable

@Immutable
enum class FrameType {
    ANDROID_PHONE,
    IPHONE,
    TABLET,
    LAPTOP,
    DESKTOP
}

@Immutable
enum class DeviceCategory(val label: String) {
    PHONE("Phone"),
    TABLET("Tablet"),
    LAPTOP("Laptop"),
    WEB("Web"),
    PC("PC")
}

@Immutable
enum class BackgroundType {
    SOLID,
    GRADIENT,
    IMAGE,
    TRANSPARENT
}

@Immutable
enum class BackgroundPattern(val label: String) {
    NONE("None"),
    DOTS("Dots"),
    GRID("Grid"),
    WAVY("Wavy"),
    STRIPES("Stripes"),
    CHECKERED("Checkered"),
    NOISE("Noise")
}

@Immutable
enum class CompositionAspectRatio(val ratio: Float, val label: String) {
    SQUARE(1f, "1:1"),
    PORTRAIT(9f / 16f, "9:16"),
    LANDSCAPE(16f / 9f, "16:9"),
    TABLET(4f / 3f, "4:3"),
    CUSTOM(1f, "Custom")
}

@Immutable
enum class TextFont(val label: String, val family: String) {
    POPPINS("Poppins", "sans-serif"),
    INTER("Inter", "sans-serif-medium"),
    BEBAS("Bebas (Bold)", "sans-serif-black"),
    PACIFICO("Pacifico (Script)", "cursive"),
    CASUAL("Casual (Friendly)", "casual"),
    ROBOTO_MONO("Roboto (Tech)", "monospace"),
    TIMES("Times (Classic)", "serif"),
    OSWALD("Oswald (Narrow)", "sans-serif-condensed")
}

@Immutable
enum class TextAlignLabel(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@Immutable
enum class TextBackgroundStyle {
    NONE,
    FILLED,
    OUTLINED,
    GLASS
}

@Immutable
enum class OverlayType {
    TEXT,
    IMAGE,
    SHAPE,
    ARROW,
    BUBBLE,
    STICKER
}

@Immutable
enum class DecorationShape {
    SQUARE,
    CIRCLE,
    RECTANGLE,
    TRIANGLE,
    STAR,
    PENTAGON,
    HEXAGON,
    HEART,
    CHAT_BUBBLE,
    ARROW
}

@kotlinx.serialization.Serializable
data class DeviceLayer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val deviceName: String = "iPhone 17 Pro Max",
    val screenshotUri: String? = null,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 0.8f,
    val imageScale: Float = 1.0f,
    val rotation: Float = 0f,
    val screenshotRotation: Float = 0f,
    val screenshotOffsetX: Float = 0f,
    val screenshotOffsetY: Float = 0f,
    val zIndex: Int = 0,
    val isVisible: Boolean = true,
    val screenBackgroundColor: Int = 0xFF2C2C2C.toInt()
)

@kotlinx.serialization.Serializable
data class OverlayLayer(
    val id: String = java.util.UUID.randomUUID().toString(),
    val type: OverlayType = OverlayType.TEXT,
    
    // Text specific
    val heading: String = "",
    val subheading: String = "",
    val headingFont: String = TextFont.POPPINS.name,
    val subheadingFont: String = TextFont.POPPINS.name,
    val headingSize: Float = 60f,
    val subheadingSize: Float = 40f,
    val textGap: Float = 20f,
    val textAlign: String = TextAlignLabel.CENTER.name,
    val textAlignment: String = TextAlignLabel.CENTER.name,
    val headingBold: Boolean = true,
    val subheadingBold: Boolean = false,
    val textShadow: Boolean = true,

    // Decoration specific (Shape, Arrow, Bubble)
    val shape: DecorationShape = DecorationShape.CIRCLE,
    val thickness: Float = 4f,
    val cornerRadius: Float = 16f,
    val arrowHeadSize: Float = 20f,
    val curvature: Float = 0f, // For curved arrows

    // Sticker specific
    val stickerResName: String? = null,

    // Image / logo specific
    val imageUri: String? = null,

    // Shared properties
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val alpha: Float = 1f,
    val zIndex: Int = 1,
    val isVisible: Boolean = true,
    
    // Background (mostly for text/bubbles)
    val backgroundStyle: String = TextBackgroundStyle.NONE.name,
    val backgroundColor: Int = 0xFF000000.toInt(),
    val backgroundAlpha: Float = 0.5f,
    val backgroundPadding: Float = 24f,
    val backgroundCornerRadius: Float = 16f
)

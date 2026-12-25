package com.example.skreenup.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import com.example.skreenup.ui.models.BackgroundType
import com.example.skreenup.ui.models.BackgroundPattern
import com.example.skreenup.ui.models.CompositionAspectRatio
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.core.graphics.drawable.toBitmap
import com.example.skreenup.ui.models.DeviceModel
import com.example.skreenup.ui.models.DeviceModels
import com.example.skreenup.ui.models.DeviceLayer
import com.example.skreenup.ui.models.TextFont
import com.example.skreenup.ui.models.TextAlignLabel
import com.example.skreenup.ui.models.TextBackgroundStyle
import com.example.skreenup.ui.models.OverlayLayer
import com.example.skreenup.ui.models.OverlayType
import com.example.skreenup.ui.models.DecorationShape
import kotlinx.coroutines.Dispatchers
import com.example.skreenup.data.Project
import com.example.skreenup.data.Preset
import com.example.skreenup.data.SkreenupDatabase
import com.example.skreenup.ui.models.EditorConfig
import com.example.skreenup.data.PRESET_TEMPLATES
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import com.example.skreenup.data.SettingsManager
import com.example.skreenup.ui.components.ColorPickerBus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SkreenupDatabase.getDatabase(application)
    private val presetDao = db.presetDao()
    private val projectDao = db.projectDao()
    private val settingsManager = SettingsManager.getInstance(application)

    init {
        viewModelScope.launch {
            ColorPickerBus.events.collect { (tag, color) ->
                when (tag) {
                    "background_solid" -> setBackgroundColor(Color(color))
                    "gradient_start" -> setGradientColors(listOf(Color(color), gradientColors.value[1]))
                    "gradient_end" -> setGradientColors(listOf(gradientColors.value[0], Color(color)))
                    "screen_color" -> setScreenBackgroundColor(Color(color))
                    "text_color" -> setOverlayColor(Color(color).copy(alpha = 1f))
                    "text_bg_color" -> setOverlayBackgroundColor(Color(color))
                    "pattern_color" -> setPatternColor(Color(color))
                }
            }
        }
    }

    private var initialConfig: EditorConfig? = null

    private val _deviceLayers = MutableStateFlow<List<DeviceLayer>>(listOf(DeviceLayer()))
    val deviceLayers: StateFlow<List<DeviceLayer>> = _deviceLayers.asStateFlow()

    private val _selectedDeviceId = MutableStateFlow<String?>(_deviceLayers.value.firstOrNull()?.id)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId.asStateFlow()

    private val _deviceBitmaps = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val deviceBitmaps: StateFlow<Map<String, ImageBitmap>> = _deviceBitmaps.asStateFlow()

    private val _selectedDevice = MutableStateFlow(DeviceModels.first())
    val selectedDevice: StateFlow<DeviceModel> = _selectedDevice.asStateFlow()

    private val _screenshots = MutableStateFlow<List<ImageBitmap>>(emptyList())
    val screenshots: StateFlow<List<ImageBitmap>> = _screenshots.asStateFlow()

    private val _screenshotUris = MutableStateFlow<List<String>>(emptyList())
    val screenshotUris: StateFlow<List<String>> = _screenshotUris.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _smartPalette = MutableStateFlow<List<Color>>(emptyList())
    val smartPalette: StateFlow<List<Color>> = _smartPalette.asStateFlow()

    // Background State
    private val _backgroundType = MutableStateFlow(BackgroundType.GRADIENT)
    val backgroundType: StateFlow<BackgroundType> = _backgroundType.asStateFlow()

    private val _backgroundColor = MutableStateFlow(Color(0xFF3F51B5))
    val backgroundColor: StateFlow<Color> = _backgroundColor.asStateFlow()

    private val _gradientColors = MutableStateFlow(listOf(Color(0xFF3F51B5), Color(0xFF006A6A)))
    val gradientColors: StateFlow<List<Color>> = _gradientColors.asStateFlow()

    private val _backgroundImage = MutableStateFlow<ImageBitmap?>(null)
    val backgroundImage: StateFlow<ImageBitmap?> = _backgroundImage.asStateFlow()

    private val _backgroundImageUri = MutableStateFlow<String?>(null)
    val backgroundImageUri: StateFlow<String?> = _backgroundImageUri.asStateFlow()

    private val _backgroundImageOffsetX = MutableStateFlow(0f)
    val backgroundImageOffsetX: StateFlow<Float> = _backgroundImageOffsetX.asStateFlow()

    private val _backgroundImageOffsetY = MutableStateFlow(0f)
    val backgroundImageOffsetY: StateFlow<Float> = _backgroundImageOffsetY.asStateFlow()

    private val _backgroundImageScale = MutableStateFlow(1.0f)
    val backgroundImageScale: StateFlow<Float> = _backgroundImageScale.asStateFlow()

    private val _backgroundImageBlur = MutableStateFlow(0f)
    val backgroundImageBlur: StateFlow<Float> = _backgroundImageBlur.asStateFlow()

    private val _backgroundPattern = MutableStateFlow(BackgroundPattern.NONE)
    val backgroundPattern: StateFlow<BackgroundPattern> = _backgroundPattern.asStateFlow()

    private val _patternColor = MutableStateFlow(Color.White)
    val patternColor: StateFlow<Color> = _patternColor.asStateFlow()

    private val _patternAlpha = MutableStateFlow(0.1f)
    val patternAlpha: StateFlow<Float> = _patternAlpha.asStateFlow()

    private val _patternScale = MutableStateFlow(1.0f)
    val patternScale: StateFlow<Float> = _patternScale.asStateFlow()

    private val _screenBackgroundColor = MutableStateFlow(Color(0xFF2C2C2C))
    val screenBackgroundColor: StateFlow<Color> = _screenBackgroundColor.asStateFlow()

    // Overlay State
    private val _overlayLayers = MutableStateFlow<List<OverlayLayer>>(emptyList())
    val overlayLayers: StateFlow<List<OverlayLayer>> = _overlayLayers.asStateFlow()

    private val _overlayImageBitmaps = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val overlayImageBitmaps: StateFlow<Map<String, ImageBitmap>> = _overlayImageBitmaps.asStateFlow()

    private val _selectedOverlayId = MutableStateFlow<String?>(null)
    val selectedOverlayId: StateFlow<String?> = _selectedOverlayId.asStateFlow()

    enum class OverlayTab { TEXT, IMAGES, DECORATIONS }
    private val _activeOverlayTab = MutableStateFlow(OverlayTab.TEXT)
    val activeOverlayTab: StateFlow<OverlayTab> = _activeOverlayTab.asStateFlow()

    // Text State (Synced with selected overlay if type is TEXT)
    private val _heading = MutableStateFlow("")
    val heading: StateFlow<String> = _heading.asStateFlow()

    private val _subheading = MutableStateFlow("")
    val subheading: StateFlow<String> = _subheading.asStateFlow()

    private val _headingFont = MutableStateFlow(TextFont.POPPINS)
    val headingFont: StateFlow<TextFont> = _headingFont.asStateFlow()

    private val _subheadingFont = MutableStateFlow(TextFont.POPPINS)
    val subheadingFont: StateFlow<TextFont> = _subheadingFont.asStateFlow()

    private val _headingSize = MutableStateFlow(60f)
    val headingSize: StateFlow<Float> = _headingSize.asStateFlow()

    private val _subheadingSize = MutableStateFlow(40f)
    val subheadingSize: StateFlow<Float> = _subheadingSize.asStateFlow()

    private val _textGap = MutableStateFlow(20f)
    val textGap: StateFlow<Float> = _textGap.asStateFlow()

    private val _textOffsetX = MutableStateFlow(0f)
    val textOffsetX: StateFlow<Float> = _textOffsetX.asStateFlow()

    private val _textOffsetY = MutableStateFlow(0f)
    val textOffsetY: StateFlow<Float> = _textOffsetY.asStateFlow()

    private val _textColor = MutableStateFlow(Color.White)
    val textColor: StateFlow<Color> = _textColor.asStateFlow()

    private val _textAlign = MutableStateFlow(TextAlignLabel.CENTER)
    val textAlign: StateFlow<TextAlignLabel> = _textAlign.asStateFlow()

    private val _textAlignment = MutableStateFlow(TextAlignLabel.CENTER)
    val textAlignment: StateFlow<TextAlignLabel> = _textAlignment.asStateFlow()

    private val _textBackgroundStyle = MutableStateFlow(TextBackgroundStyle.NONE)
    val textBackgroundStyle: StateFlow<TextBackgroundStyle> = _textBackgroundStyle.asStateFlow()

    private val _textBackgroundColor = MutableStateFlow(Color.Black)
    val textBackgroundColor: StateFlow<Color> = _textBackgroundColor.asStateFlow()

    private val _textBackgroundAlpha = MutableStateFlow(0.5f)
    val textBackgroundAlpha: StateFlow<Float> = _textBackgroundAlpha.asStateFlow()

    private val _textBackgroundPadding = MutableStateFlow(24f)
    val textBackgroundPadding: StateFlow<Float> = _textBackgroundPadding.asStateFlow()

    private val _textBackgroundCornerRadius = MutableStateFlow(16f)
    val textBackgroundCornerRadius: StateFlow<Float> = _textBackgroundCornerRadius.asStateFlow()

    private val _headingBold = MutableStateFlow(true)
    val headingBold: StateFlow<Boolean> = _headingBold.asStateFlow()

    private val _subheadingBold = MutableStateFlow(false)
    val subheadingBold: StateFlow<Boolean> = _subheadingBold.asStateFlow()

    // Decoration State (Synced with selected overlay if type is SHAPE/ARROW/BUBBLE)
    private val _selectedShape = MutableStateFlow(DecorationShape.CIRCLE)
    val selectedShape: StateFlow<DecorationShape> = _selectedShape.asStateFlow()

    private val _thickness = MutableStateFlow(4f)
    val thickness: StateFlow<Float> = _thickness.asStateFlow()

    private val _cornerRadius = MutableStateFlow(16f)
    val cornerRadius: StateFlow<Float> = _cornerRadius.asStateFlow()

    private val _arrowHeadSize = MutableStateFlow(20f)
    val arrowHeadSize: StateFlow<Float> = _arrowHeadSize.asStateFlow()

    private val _curvature = MutableStateFlow(0f)
    val curvature: StateFlow<Float> = _curvature.asStateFlow()

    private val _overlayScale = MutableStateFlow(1f)
    val overlayScale: StateFlow<Float> = _overlayScale.asStateFlow()

    private val _overlayRotation = MutableStateFlow(0f)
    val overlayRotation: StateFlow<Float> = _overlayRotation.asStateFlow()

    private val _overlayAlpha = MutableStateFlow(1f)
    val overlayAlpha: StateFlow<Float> = _overlayAlpha.asStateFlow()

    // Adjust State
    private val _scale = MutableStateFlow(0.8f)
    val scale: StateFlow<Float> = _scale.asStateFlow()

    private val _imageScale = MutableStateFlow(1.0f)
    val imageScale: StateFlow<Float> = _imageScale.asStateFlow()

    private val _screenshotRotation = MutableStateFlow(0f)
    val screenshotRotation: StateFlow<Float> = _screenshotRotation.asStateFlow()

    private val _aspectRatio = MutableStateFlow(CompositionAspectRatio.SQUARE)
    val aspectRatio: StateFlow<CompositionAspectRatio> = _aspectRatio.asStateFlow()

    private val _customAspectRatioWidth = MutableStateFlow(1f)
    val customAspectRatioWidth: StateFlow<Float> = _customAspectRatioWidth.asStateFlow()

    private val _customAspectRatioHeight = MutableStateFlow(1f)
    val customAspectRatioHeight: StateFlow<Float> = _customAspectRatioHeight.asStateFlow()

    private val _frameOffsetX = MutableStateFlow(0f)
    val frameOffsetX: StateFlow<Float> = _frameOffsetX.asStateFlow()

    private val _frameOffsetY = MutableStateFlow(0f)
    val frameOffsetY: StateFlow<Float> = _frameOffsetY.asStateFlow()

    private val _screenshotOffsetX = MutableStateFlow(0f)
    val screenshotOffsetX: StateFlow<Float> = _screenshotOffsetX.asStateFlow()

    private val _screenshotOffsetY = MutableStateFlow(0f)
    val screenshotOffsetY: StateFlow<Float> = _screenshotOffsetY.asStateFlow()

    // Rotation State
    private val _rotation = MutableStateFlow(0f)
    val rotation: StateFlow<Float> = _rotation.asStateFlow()

    private val _deviceFramePosition = MutableStateFlow(-1)
    val deviceFramePosition: StateFlow<Int> = _deviceFramePosition.asStateFlow()

    private val _showReflection = MutableStateFlow(true)
    val showReflection: StateFlow<Boolean> = _showReflection.asStateFlow()

    private val _shadowIntensity = MutableStateFlow(0.3f)
    val shadowIntensity: StateFlow<Float> = _shadowIntensity.asStateFlow()

    private val _shadowSoftness = MutableStateFlow(1.0f)
    val shadowSoftness: StateFlow<Float> = _shadowSoftness.asStateFlow()

    private val _textShadow = MutableStateFlow(true)
    val textShadow: StateFlow<Boolean> = _textShadow.asStateFlow()

    private val _textZIndex = MutableStateFlow(1)
    val textZIndex: StateFlow<Int> = _textZIndex.asStateFlow()

    private val _showWatermark = MutableStateFlow(settingsManager.showWatermark.value)
    val showWatermark: StateFlow<Boolean> = _showWatermark.asStateFlow()

    private val _watermarkText = MutableStateFlow(settingsManager.customWatermark.value)
    val watermarkText: StateFlow<String> = _watermarkText.asStateFlow()

    private val _hexColorSolid = MutableStateFlow("#3F51B5")
    val hexColorSolid: StateFlow<String> = _hexColorSolid.asStateFlow()

    private val _hexColorGradientStart = MutableStateFlow("#3F51B5")
    val hexColorGradientStart: StateFlow<String> = _hexColorGradientStart.asStateFlow()

    private val _hexColorGradientEnd = MutableStateFlow("#006A6A")
    val hexColorGradientEnd: StateFlow<String> = _hexColorGradientEnd.asStateFlow()

    private val _hexColorScreen = MutableStateFlow("#2C2C2C")
    val hexColorScreen: StateFlow<String> = _hexColorScreen.asStateFlow()

    fun addDevice() {
        if (_deviceLayers.value.size >= 4) return
        val currentDeviceName = _selectedDevice.value.name
        val maxZ = (_deviceLayers.value.map { it.zIndex } + _overlayLayers.value.map { it.zIndex }).maxOrNull() ?: 0
        val newLayer = DeviceLayer(
            deviceName = currentDeviceName,
            offsetX = 0f,
            offsetY = 0f,
            scale = 0.7f,
            rotation = 0f,
            zIndex = maxZ + 1,
            screenBackgroundColor = _screenBackgroundColor.value.toArgb()
        )
        _deviceLayers.value = _deviceLayers.value + newLayer
        _selectedDeviceId.value = newLayer.id
        _isSaved.value = false
    }

    fun removeDevice(id: String) {
        val updated = _deviceLayers.value.filter { it.id != id }
        _deviceLayers.value = if (updated.isEmpty()) listOf(DeviceLayer()) else updated
        _deviceBitmaps.value = _deviceBitmaps.value - id
        _screenshotUris.value = _deviceLayers.value.mapNotNull { it.screenshotUri }
        _screenshots.value = _deviceBitmaps.value.values.toList()
        if (_selectedDeviceId.value == id) {
            selectDeviceLayer(_deviceLayers.value.lastOrNull()?.id)
        }
        _isSaved.value = false
    }

    fun selectDeviceLayer(id: String?) {
        _selectedDeviceId.value = id
        val layer = _deviceLayers.value.find { it.id == id }
        if (layer != null) {
            _selectedDevice.value = DeviceModels.find { it.name == layer.deviceName } ?: DeviceModels.first()
            _scale.value = layer.scale
            _rotation.value = layer.rotation
            _frameOffsetX.value = layer.offsetX
            _frameOffsetY.value = layer.offsetY
            _screenBackgroundColor.value = Color(layer.screenBackgroundColor)
            _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and layer.screenBackgroundColor)
        }
    }

    fun updateSelectedDeviceLayer(update: (DeviceLayer) -> DeviceLayer) {
        val targetId = _selectedDeviceId.value ?: _deviceLayers.value.firstOrNull()?.id ?: return
        _deviceLayers.value = _deviceLayers.value.map {
            if (it.id == targetId) update(it) else it
        }
        val updatedLayer = _deviceLayers.value.find { it.id == targetId }
        if (updatedLayer != null) {
            _scale.value = updatedLayer.scale
            _rotation.value = updatedLayer.rotation
            _frameOffsetX.value = updatedLayer.offsetX
            _frameOffsetY.value = updatedLayer.offsetY
            _screenBackgroundColor.value = Color(updatedLayer.screenBackgroundColor)
            _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and updatedLayer.screenBackgroundColor)
        }
        _isSaved.value = false
    }

    fun setDeviceScreenshot(id: String, uri: Uri) {
        val uriStr = uri.toString()
        _deviceLayers.value = _deviceLayers.value.map {
            if (it.id == id) it.copy(screenshotUri = uriStr) else it
        }
        _screenshotUris.value = _deviceLayers.value.mapNotNull { it.screenshotUri }
        _isSaved.value = false
        viewModelScope.launch {
            val bitmap = ImageLoaderHelper.loadBitmapFromUri(getApplication(), uri)?.asImageBitmap()
            if (bitmap != null) {
                _deviceBitmaps.value = _deviceBitmaps.value + (id to bitmap)
                _screenshots.value = _deviceBitmaps.value.values.toList()
                val extractedColor = extractProminentColor(bitmap.asAndroidBitmap())
                _deviceLayers.value = _deviceLayers.value.map {
                    if (it.id == id) it.copy(screenBackgroundColor = extractedColor) else it
                }
                if (_selectedDeviceId.value == id || _selectedDeviceId.value == null) {
                    _screenBackgroundColor.value = Color(extractedColor)
                    _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and extractedColor)
                }
                extractSmartPalette(bitmap.asAndroidBitmap())
            }
        }
    }

    fun clearDeviceScreenshot(id: String) {
        _deviceLayers.value = _deviceLayers.value.map {
            if (it.id == id) it.copy(screenshotUri = null) else it
        }
        _deviceBitmaps.value = _deviceBitmaps.value - id
        _screenshotUris.value = _deviceLayers.value.mapNotNull { it.screenshotUri }
        _screenshots.value = _deviceBitmaps.value.values.toList()
        _isSaved.value = false
    }

    fun selectDevice(device: DeviceModel) {
        _selectedDevice.value = device
        updateSelectedDeviceLayer { it.copy(deviceName = device.name) }
        _isSaved.value = false
    }

    fun setScreenshots(uris: List<Uri>) {
        if (uris.isEmpty()) return
        
        _screenshotUris.value = uris.map { it.toString() }
        _currentIndex.value = 0
        _isSaved.value = false
        
        viewModelScope.launch {
            val loadedBitmaps = mutableListOf<ImageBitmap>()
            uris.forEach { uri ->
                val bitmap = ImageLoaderHelper.loadBitmapFromUri(getApplication(), uri)?.asImageBitmap()
                if (bitmap != null) {
                    loadedBitmaps.add(bitmap)
                }
            }
            _screenshots.value = loadedBitmaps
            
            if (_deviceLayers.value.size > 1) {
                val bitmapMap = _deviceBitmaps.value.toMutableMap()
                val updatedLayers = _deviceLayers.value.mapIndexed { index, layer ->
                    if (index < uris.size) {
                        val bp = loadedBitmaps.getOrNull(index)
                        val color = bp?.let { extractProminentColor(it.asAndroidBitmap()) } ?: layer.screenBackgroundColor
                        if (bp != null) {
                            bitmapMap[layer.id] = bp
                        }
                        layer.copy(screenshotUri = uris[index].toString(), screenBackgroundColor = color)
                    } else layer
                }
                _deviceLayers.value = updatedLayers
                _deviceBitmaps.value = bitmapMap
                val selLayer = updatedLayers.find { it.id == _selectedDeviceId.value } ?: updatedLayers.firstOrNull()
                selLayer?.let {
                    _screenBackgroundColor.value = Color(it.screenBackgroundColor)
                    _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and it.screenBackgroundColor)
                }
            } else {
                val firstLayerId = _deviceLayers.value.firstOrNull()?.id
                if (firstLayerId != null && uris.isNotEmpty()) {
                    val firstUriStr = uris.first().toString()
                    val firstBp = loadedBitmaps.firstOrNull()
                    val extractedColor = firstBp?.let { extractProminentColor(it.asAndroidBitmap()) } ?: 0xFF2C2C2C.toInt()
                    _deviceLayers.value = _deviceLayers.value.mapIndexed { index, layer ->
                        if (index == 0) layer.copy(screenshotUri = firstUriStr, screenBackgroundColor = extractedColor) else layer
                    }
                    if (firstBp != null) {
                        _deviceBitmaps.value = _deviceBitmaps.value + (firstLayerId to firstBp)
                        _screenBackgroundColor.value = Color(extractedColor)
                        _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and extractedColor)
                    }
                }
            }
            
            loadedBitmaps.firstOrNull()?.let { bp ->
                val extractedColor = extractProminentColor(bp.asAndroidBitmap())
                setScreenBackgroundColor(Color(extractedColor))
                extractSmartPalette(bp.asAndroidBitmap())
            }
        }
    }

    fun nextScreenshot() {
        if (_screenshots.value.isNotEmpty()) {
            _currentIndex.value = (_currentIndex.value + 1) % _screenshots.value.size
        }
    }

    fun previousScreenshot() {
        if (_screenshots.value.isNotEmpty()) {
            _currentIndex.value = if (_currentIndex.value > 0) {
                _currentIndex.value - 1
            } else {
                _screenshots.value.size - 1
            }
        }
    }

    private fun extractSmartPalette(bitmap: Bitmap) {
        Palette.from(bitmap).generate { palette ->
            palette?.let {
                val colors = mutableListOf<Color>()
                
                // Add swatches if available, limited to 6
                it.vibrantSwatch?.rgb?.let { colors.add(Color(it)) }
                it.darkVibrantSwatch?.rgb?.let { colors.add(Color(it)) }
                it.lightVibrantSwatch?.rgb?.let { colors.add(Color(it)) }
                it.mutedSwatch?.rgb?.let { colors.add(Color(it)) }
                it.darkMutedSwatch?.rgb?.let { colors.add(Color(it)) }
                it.lightMutedSwatch?.rgb?.let { colors.add(Color(it)) }

                // If we don't have enough colors from swatches, add from top colors
                if (colors.size < 4) {
                    it.swatches.sortedByDescending { s -> s.population }
                        .take(6)
                        .forEach { swatch ->
                            val color = Color(swatch.rgb)
                            if (!colors.contains(color)) {
                                colors.add(color)
                            }
                        }
                }
                
                _smartPalette.value = colors.take(6)
            }
        }
    }

    private fun extractProminentColor(bitmap: Bitmap): Int {
        // We pick a few sample points that are likely to represent the app's background
        // 1. Top center (often status bar/app bar)
        // 2. Middle (often content background)
        // 3. Bottom center (often navigation bar/content background)
        val points = listOf(
            Pair(bitmap.width / 2, bitmap.height / 20),
            Pair(bitmap.width / 2, bitmap.height / 2),
            Pair(bitmap.width / 2, bitmap.height - (bitmap.height / 20))
        )
        
        // Return the color of the top point as default, as it's most common for "app color"
        return bitmap.getPixel(points[0].first, points[0].second)
    }

    fun applyColorFromPalette(color: Color) {
        if (_backgroundType.value != BackgroundType.SOLID && _backgroundType.value != BackgroundType.GRADIENT) {
            _backgroundType.value = BackgroundType.SOLID
        }

        if (_backgroundType.value == BackgroundType.GRADIENT) {
            // Create a gradient using the selected color and another from the palette
            val palette = _smartPalette.value
            val index = palette.indexOf(color)
            
            val secondaryColor = if (palette.size > 1) {
                // Pick the next color in the palette, or the previous if it's the last one
                if (index != -1 && index < palette.size - 1) {
                    palette[index + 1]
                } else {
                    palette[0]
                }
            } else {
                // Fallback: create a darker version of the same color
                Color(
                    red = (color.red * 0.7f).coerceIn(0f, 1f),
                    green = (color.green * 0.7f).coerceIn(0f, 1f),
                    blue = (color.blue * 0.7f).coerceIn(0f, 1f),
                    alpha = color.alpha
                )
            }
            setGradientColors(listOf(color, secondaryColor))
        } else {
            setBackgroundColor(color)
        }
    }

    fun setBackgroundType(type: BackgroundType) {
        _backgroundType.value = type
        _isSaved.value = false
    }

    fun setBackgroundColor(color: Color) {
        _backgroundColor.value = color
        _hexColorSolid.value = "#" + String.format("%06X", 0xFFFFFF and color.toArgb())
        _isSaved.value = false
    }

    fun setGradientColors(colors: List<Color>) {
        _gradientColors.value = colors
        _hexColorGradientStart.value = "#" + String.format("%06X", 0xFFFFFF and colors[0].toArgb())
        _hexColorGradientEnd.value = "#" + String.format("%06X", 0xFFFFFF and colors[1].toArgb())
        _isSaved.value = false
    }

    fun swapGradientColors() {
        val colors = _gradientColors.value
        if (colors.size >= 2) {
            setGradientColors(listOf(colors[1], colors[0]))
        }
    }

    fun setBackgroundImage(uri: Uri) {
        _backgroundImageUri.value = uri.toString()
        viewModelScope.launch {
            val bitmap = ImageLoaderHelper.loadBitmapFromUri(getApplication(), uri)
            _backgroundImage.value = bitmap?.asImageBitmap()
            _backgroundType.value = BackgroundType.IMAGE
        }
    }

    fun setBackgroundImageOffsetX(value: Float) {
        _backgroundImageOffsetX.value = value
    }

    fun setBackgroundImageOffsetY(value: Float) {
        _backgroundImageOffsetY.value = value
    }

    fun setBackgroundImageScale(value: Float) {
        _backgroundImageScale.value = value
    }

    fun setBackgroundImageBlur(value: Float) {
        _backgroundImageBlur.value = value
    }

    fun setBackgroundPattern(pattern: BackgroundPattern) {
        _backgroundPattern.value = pattern
        _isSaved.value = false
    }

    fun setPatternColor(color: Color) {
        _patternColor.value = color
        _isSaved.value = false
    }

    fun setPatternAlpha(value: Float) {
        _patternAlpha.value = value
        _isSaved.value = false
    }

    fun setPatternScale(value: Float) {
        _patternScale.value = value
        _isSaved.value = false
    }

    fun setPresetBackgroundImage(url: String) {
        val sanitizedUrl = sanitizeImageUrl(url)
        _backgroundImageUri.value = sanitizedUrl
        viewModelScope.launch {
            val bitmap = ImageLoaderHelper.loadBitmapFromUrl(getApplication(), sanitizedUrl)
            _backgroundImage.value = bitmap?.asImageBitmap()
            _backgroundType.value = BackgroundType.IMAGE
        }
    }

    private fun sanitizeImageUrl(url: String): String {
        // Remove whitespace and common trailing punctuation like dots or slashes
        var trimmed = url.trim().removeSuffix("/").removeSuffix(".")
        
        // 1. Handle Unsplash Page Links
        // Format: unsplash.com/photos/slug-ID or unsplash.com/photos/ID
        if (trimmed.contains("unsplash.com/photos/")) {
            val parts = trimmed.split("/")
            // Get the segment after /photos/
            val photoSegment = parts.getOrNull(parts.indexOf("photos") + 1)?.split("?")?.firstOrNull() ?: ""
            // The ID is the alphanumeric string at the end (usually 11 chars)
            // It might be preceded by a slug with hyphens.
            val id = photoSegment.split("-").lastOrNull() ?: photoSegment
            
            if (id.isNotEmpty()) {
                return "https://unsplash.com/photos/$id/download?force=true&w=2000"
            }
        }

        // 2. Handle Unsplash Short/Direct Links
        if (trimmed.contains("unsplash.com/") && !trimmed.contains("images.unsplash.com")) {
            val id = trimmed.split("/").lastOrNull()?.split("?")?.firstOrNull() ?: ""
            if (id.length >= 5) {
                return "https://unsplash.com/photos/$id/download?force=true&w=2000"
            }
        }

        // 3. Handle Pexels (Direct image usually needed, but let's try to detect page links)
        if (trimmed.contains("pexels.com/photo/")) {
            // Pexels is harder to reverse-engineer without an API, 
            // but usually the ID is the number at the end.
            val id = trimmed.split("/").filter { it.all { char -> char.isDigit() } }.lastOrNull()
            if (id != null) {
                // This is a guess but works for some pexels structures
                return "https://images.pexels.com/photos/$id/pexels-photo-$id.jpeg?auto=compress&cs=tinysrgb&w=2000"
            }
        }

        return trimmed
    }

    fun setScale(value: Float) {
        _scale.value = value
        updateSelectedDeviceLayer { it.copy(scale = value) }
        _isSaved.value = false
    }

    fun setImageScale(value: Float) {
        _imageScale.value = value
        updateSelectedDeviceLayer { it.copy(imageScale = value) }
        _isSaved.value = false
    }

    fun setScreenshotRotation(value: Float) {
        _screenshotRotation.value = value
        updateSelectedDeviceLayer { it.copy(screenshotRotation = value) }
        _isSaved.value = false
    }

    fun setAspectRatio(ratio: CompositionAspectRatio) {
        _aspectRatio.value = ratio
        _isSaved.value = false
    }

    fun setCustomAspectRatioWidth(value: Float) {
        _customAspectRatioWidth.value = value
        _isSaved.value = false
    }

    fun setCustomAspectRatioHeight(value: Float) {
        _customAspectRatioHeight.value = value
        _isSaved.value = false
    }

    fun swapCustomAspectRatio() {
        val temp = _customAspectRatioWidth.value
        _customAspectRatioWidth.value = _customAspectRatioHeight.value
        _customAspectRatioHeight.value = temp
        _isSaved.value = false
    }

    fun setFrameOffsetX(value: Float) {
        _frameOffsetX.value = value
        updateSelectedDeviceLayer { it.copy(offsetX = value) }
        _isSaved.value = false
    }

    fun setFrameOffsetY(value: Float) {
        _frameOffsetY.value = value
        updateSelectedDeviceLayer { it.copy(offsetY = value) }
        _isSaved.value = false
    }

    fun setScreenshotOffsetX(value: Float) {
        _screenshotOffsetX.value = value
        updateSelectedDeviceLayer { it.copy(screenshotOffsetX = value) }
        _isSaved.value = false
    }

    fun setScreenshotOffsetY(value: Float) {
        _screenshotOffsetY.value = value
        updateSelectedDeviceLayer { it.copy(screenshotOffsetY = value) }
        _isSaved.value = false
    }

    // Rotation with snap
    fun setRotation(degrees: Float) {
        _rotation.value = degrees
        updateSelectedDeviceLayer { it.copy(rotation = degrees) }
        _isSaved.value = false
    }

    fun setHexColorSolid(value: String) {
        _hexColorSolid.value = value
        parseHexColor(value)?.let { _backgroundColor.value = it }
    }

    fun setHexColorGradientStart(value: String) {
        _hexColorGradientStart.value = value
        parseHexColor(value)?.let { start ->
            _gradientColors.value = listOf(start, _gradientColors.value[1])
        }
    }

    fun setHexColorGradientEnd(value: String) {
        _hexColorGradientEnd.value = value
        parseHexColor(value)?.let { end ->
            _gradientColors.value = listOf(_gradientColors.value[0], end)
        }
    }

    fun setScreenBackgroundColor(color: Color) {
        _screenBackgroundColor.value = color
        val colorInt = color.toArgb()
        _hexColorScreen.value = "#" + String.format("%06X", 0xFFFFFF and colorInt)
        updateSelectedDeviceLayer { it.copy(screenBackgroundColor = colorInt) }
    }

    fun setHexColorScreen(value: String) {
        _hexColorScreen.value = value
        parseHexColor(value)?.let {
            _screenBackgroundColor.value = it
            val colorInt = it.toArgb()
            updateSelectedDeviceLayer { dev -> dev.copy(screenBackgroundColor = colorInt) }
        }
    }

    // Overlay Management
    fun addOverlay(layer: OverlayLayer = OverlayLayer()) {
        val maxZ = (_deviceLayers.value.map { it.zIndex } + _overlayLayers.value.map { it.zIndex }).maxOrNull() ?: 0
        val newLayer = layer.copy(zIndex = maxZ + 1)
        _overlayLayers.value = _overlayLayers.value + newLayer
        _selectedOverlayId.value = newLayer.id
        _isSaved.value = false
    }

    fun addImageOverlay(uri: Uri) {
        val uriString = uri.toString()
        addOverlay(OverlayLayer(type = OverlayType.IMAGE, imageUri = uriString))
        viewModelScope.launch {
            ImageLoaderHelper.loadBitmapFromUri(getApplication(), uri)?.asImageBitmap()?.let { bitmap ->
                _overlayImageBitmaps.value = _overlayImageBitmaps.value + (uriString to bitmap)
            }
        }
    }

    fun removeOverlay(id: String) {
        _overlayLayers.value = _overlayLayers.value.filter { it.id != id }
        if (_selectedOverlayId.value == id) {
            _selectedOverlayId.value = _overlayLayers.value.lastOrNull()?.id
            _selectedOverlayId.value?.let { selectOverlay(it) } ?: run {
                // Clear state if no overlay selected
            }
        }
        _isSaved.value = false
    }

    fun selectOverlay(id: String?) {
        _selectedOverlayId.value = id
        val layer = _overlayLayers.value.find { it.id == id }
        if (layer != null) {
            // Update UI state from layer
            if (layer.type == OverlayType.TEXT) {
                _heading.value = layer.heading
                _subheading.value = layer.subheading
                _headingFont.value = try { TextFont.valueOf(layer.headingFont) } catch(e: Exception) { TextFont.POPPINS }
                _subheadingFont.value = try { TextFont.valueOf(layer.subheadingFont) } catch(e: Exception) { TextFont.POPPINS }
                _headingSize.value = layer.headingSize
                _subheadingSize.value = layer.subheadingSize
                _textGap.value = layer.textGap
                _textAlign.value = try { TextAlignLabel.valueOf(layer.textAlign) } catch(e: Exception) { TextAlignLabel.CENTER }
                // Migration: if textAlignment is default but textAlign isn't, match it
                _textAlignment.value = try { 
                    if (layer.textAlignment == TextAlignLabel.CENTER.name && layer.textAlign != TextAlignLabel.CENTER.name) {
                        TextAlignLabel.valueOf(layer.textAlign)
                    } else {
                        TextAlignLabel.valueOf(layer.textAlignment)
                    }
                } catch(e: Exception) { TextAlignLabel.CENTER }
                _headingBold.value = layer.headingBold
                _subheadingBold.value = layer.subheadingBold
                _textShadow.value = layer.textShadow
                _activeOverlayTab.value = OverlayTab.TEXT
            } else {
                _selectedShape.value = layer.shape
                _thickness.value = layer.thickness
                _cornerRadius.value = layer.cornerRadius
                _arrowHeadSize.value = layer.arrowHeadSize
                _curvature.value = layer.curvature
                _activeOverlayTab.value = if (layer.type == OverlayType.IMAGE) {
                    OverlayTab.IMAGES
                } else {
                    OverlayTab.DECORATIONS
                }
            }
            
            _textOffsetX.value = layer.offsetX
            _textOffsetY.value = layer.offsetY
            _overlayScale.value = layer.scale
            _overlayRotation.value = layer.rotation
            _textColor.value = Color(layer.color)
            _overlayAlpha.value = layer.alpha
            
            _textBackgroundStyle.value = try { TextBackgroundStyle.valueOf(layer.backgroundStyle) } catch(e: Exception) { TextBackgroundStyle.NONE }
            _textBackgroundColor.value = Color(layer.backgroundColor)
            _textBackgroundAlpha.value = layer.backgroundAlpha
            _textBackgroundPadding.value = layer.backgroundPadding
            _textBackgroundCornerRadius.value = layer.backgroundCornerRadius
            _textZIndex.value = layer.zIndex
        }
    }

    fun setOverlayZIndex(id: String, zIndex: Int) {
        _overlayLayers.value = _overlayLayers.value.map {
            if (it.id == id) it.copy(zIndex = zIndex) else it
        }
        _isSaved.value = false
    }

    fun updateSelectedOverlay(update: (OverlayLayer) -> OverlayLayer) {
        val selectedId = _selectedOverlayId.value ?: return
        _overlayLayers.value = _overlayLayers.value.map {
            if (it.id == selectedId) update(it) else it
        }
        _isSaved.value = false
    }

    fun setOverlayVisibility(id: String, visible: Boolean) {
        _overlayLayers.value = _overlayLayers.value.map {
            if (it.id == id) it.copy(isVisible = visible) else it
        }
        _isSaved.value = false
    }

    fun setDeviceFramePosition(position: Int) {
        _deviceFramePosition.value = position
        _isSaved.value = false
    }

    private fun updateZIndices() {
        // No-op: z-indices are managed directly by moveLayer and layer addition
    }

    fun setDeviceVisibility(id: String, visible: Boolean) {
        _deviceLayers.value = _deviceLayers.value.map {
            if (it.id == id) it.copy(isVisible = visible) else it
        }
        _isSaved.value = false
    }

    fun moveLayer(fromIndex: Int, toIndex: Int) {
        val list = mutableListOf<Any>()
        list.addAll(_deviceLayers.value)
        list.addAll(_overlayLayers.value)
        list.sortByDescending { item ->
            when (item) {
                is DeviceLayer -> item.zIndex
                is OverlayLayer -> item.zIndex
                else -> 0
            }
        }

        if (fromIndex in list.indices && toIndex in list.indices) {
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)

            val total = list.size
            list.forEachIndexed { index, el ->
                val newZ = total - index
                if (el is DeviceLayer) {
                    _deviceLayers.value = _deviceLayers.value.map {
                        if (it.id == el.id) it.copy(zIndex = newZ) else it
                    }
                } else if (el is OverlayLayer) {
                    _overlayLayers.value = _overlayLayers.value.map {
                        if (it.id == el.id) it.copy(zIndex = newZ) else it
                    }
                }
            }
            _isSaved.value = false
        }
    }

    fun moveOverlay(fromIndex: Int, toIndex: Int) {
        val list = _overlayLayers.value.toMutableList()
        if (fromIndex in list.indices && toIndex in list.indices) {
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            _overlayLayers.value = list
            updateZIndices()
            _isSaved.value = false
        }
    }

    fun setOverlayTab(tab: OverlayTab) {
        _activeOverlayTab.value = tab
    }

    // Text Setters
    fun setHeading(value: String) { 
        _heading.value = value 
        updateSelectedOverlay { it.copy(heading = value) }
        _isSaved.value = false
    }
    fun setSubheading(value: String) { 
        _subheading.value = value 
        updateSelectedOverlay { it.copy(subheading = value) }
        _isSaved.value = false
    }
    fun setHeadingFont(value: TextFont) { 
        _headingFont.value = value 
        updateSelectedOverlay { it.copy(headingFont = value.name) }
    }
    fun setSubheadingFont(value: TextFont) { 
        _subheadingFont.value = value 
        updateSelectedOverlay { it.copy(subheadingFont = value.name) }
    }
    fun setHeadingSize(value: Float) { 
        _headingSize.value = value 
        updateSelectedOverlay { it.copy(headingSize = value) }
        _isSaved.value = false
    }
    fun setSubheadingSize(value: Float) { 
        _subheadingSize.value = value 
        updateSelectedOverlay { it.copy(subheadingSize = value) }
        _isSaved.value = false
    }
    fun setTextGap(value: Float) { 
        _textGap.value = value 
        updateSelectedOverlay { it.copy(textGap = value) }
        _isSaved.value = false
    }
    fun setOverlayOffsetX(value: Float) {
        _textOffsetX.value = value
        updateSelectedOverlay { it.copy(offsetX = value) }
        _isSaved.value = false
    }
    fun setOverlayOffsetY(value: Float) {
        _textOffsetY.value = value
        updateSelectedOverlay { it.copy(offsetY = value) }
        _isSaved.value = false
    }
    fun setOverlayScale(value: Float) {
        _overlayScale.value = value
        updateSelectedOverlay { it.copy(scale = value) }
        _isSaved.value = false
    }
    fun setOverlayRotation(value: Float) {
        _overlayRotation.value = value
        updateSelectedOverlay { it.copy(rotation = value) }
        _isSaved.value = false
    }
    fun setOverlayAlpha(value: Float) {
        _overlayAlpha.value = value
        updateSelectedOverlay { it.copy(alpha = value) }
        _isSaved.value = false
    }
    fun setOverlayColor(color: Color) { 
        _textColor.value = color 
        updateSelectedOverlay { it.copy(color = color.toArgb()) }
        _isSaved.value = false
    }
    fun setTextAlign(value: TextAlignLabel) { 
        _textAlign.value = value 
        updateSelectedOverlay { it.copy(textAlign = value.name) }
        _isSaved.value = false
    }

    fun setTextAlignment(value: TextAlignLabel) {
        _textAlignment.value = value
        updateSelectedOverlay { it.copy(textAlignment = value.name) }
        _isSaved.value = false
    }

    // Decoration Setters
    fun setDecorationShape(value: DecorationShape) {
        _selectedShape.value = value
        updateSelectedOverlay { it.copy(shape = value) }
        _isSaved.value = false
    }

    fun setDecorationThickness(value: Float) {
        _thickness.value = value
        updateSelectedOverlay { it.copy(thickness = value) }
        _isSaved.value = false
    }

    fun setDecorationCornerRadius(value: Float) {
        _cornerRadius.value = value
        updateSelectedOverlay { it.copy(cornerRadius = value) }
        _isSaved.value = false
    }

    fun setArrowHeadSize(value: Float) {
        _arrowHeadSize.value = value
        updateSelectedOverlay { it.copy(arrowHeadSize = value) }
        _isSaved.value = false
    }

    fun setDecorationCurvature(value: Float) {
        _curvature.value = value
        updateSelectedOverlay { it.copy(curvature = value) }
        _isSaved.value = false
    }

    fun setOverlayBackgroundStyle(value: TextBackgroundStyle) {
        _textBackgroundStyle.value = value
        updateSelectedOverlay { it.copy(backgroundStyle = value.name) }
        _isSaved.value = false
    }

    fun setOverlayBackgroundColor(color: Color) {
        _textBackgroundColor.value = color
        updateSelectedOverlay { it.copy(backgroundColor = color.toArgb()) }
        _isSaved.value = false
    }

    fun setOverlayBackgroundAlpha(value: Float) {
        _textBackgroundAlpha.value = value
        updateSelectedOverlay { it.copy(backgroundAlpha = value) }
        _isSaved.value = false
    }

    fun setOverlayBackgroundPadding(value: Float) {
        _textBackgroundPadding.value = value
        updateSelectedOverlay { it.copy(backgroundPadding = value) }
        _isSaved.value = false
    }

    fun setOverlayBackgroundCornerRadius(value: Float) {
        _textBackgroundCornerRadius.value = value
        updateSelectedOverlay { it.copy(backgroundCornerRadius = value) }
        _isSaved.value = false
    }

    fun setHeadingBold(value: Boolean) { 
        _headingBold.value = value 
        updateSelectedOverlay { it.copy(headingBold = value) }
        _isSaved.value = false
    }
    fun setSubheadingBold(value: Boolean) { 
        _subheadingBold.value = value 
        updateSelectedOverlay { it.copy(subheadingBold = value) }
        _isSaved.value = false
    }

    fun setShowReflection(value: Boolean) { 
        _showReflection.value = value 
        _isSaved.value = false
    }

    fun setShadowIntensity(value: Float) { 
        _shadowIntensity.value = value 
        _isSaved.value = false
    }

    fun setShadowSoftness(value: Float) { 
        _shadowSoftness.value = value 
        _isSaved.value = false
    }

    fun setTextShadow(value: Boolean) { 
        _textShadow.value = value 
        updateSelectedOverlay { it.copy(textShadow = value) }
        _isSaved.value = false
    }

    fun setOverlayZIndex(value: Int) { 
        _textZIndex.value = value 
        updateSelectedOverlay { it.copy(zIndex = value) }
        _isSaved.value = false
    }

    fun setShowWatermark(value: Boolean) {
        _showWatermark.value = value
        _isSaved.value = false
    }

    fun setWatermarkText(value: String) {
        _watermarkText.value = value
        _isSaved.value = false
    }

    fun resetFrameTab() {
        initialConfig?.let { config ->
            _selectedDevice.value = DeviceModels.find { it.name == config.selectedDeviceName } ?: DeviceModels.first()
            _showReflection.value = config.showReflection
            setScreenBackgroundColor(Color(config.screenBackgroundColor))
        } ?: run {
            _selectedDevice.value = DeviceModels.first()
            _showReflection.value = true
            setScreenBackgroundColor(Color(0xFF2C2C2C))
        }
        _deviceLayers.value = listOf(DeviceLayer(deviceName = _selectedDevice.value.name))
        _selectedDeviceId.value = _deviceLayers.value.first().id
        _deviceBitmaps.value = emptyMap()
        _screenshots.value = emptyList()
        _screenshotUris.value = emptyList()
        _currentIndex.value = 0
        _smartPalette.value = emptyList()
    }

    fun resetBackgroundTab() {
        initialConfig?.let { config ->
            _backgroundType.value = BackgroundType.valueOf(config.backgroundType)
            setBackgroundColor(Color(config.backgroundColor))
            setGradientColors(config.gradientColors.map { Color(it) })
            _backgroundImageOffsetX.value = config.backgroundImageOffsetX
            _backgroundImageOffsetY.value = config.backgroundImageOffsetY
            _backgroundImageScale.value = config.backgroundImageScale
            _backgroundImageBlur.value = config.backgroundImageBlur
            _backgroundPattern.value = try { BackgroundPattern.valueOf(config.backgroundPattern) } catch(e: Exception) { BackgroundPattern.NONE }
            _patternColor.value = Color(config.patternColor)
            _patternAlpha.value = config.patternAlpha
            _patternScale.value = config.patternScale
        } ?: run {
            _backgroundType.value = BackgroundType.GRADIENT
            setBackgroundColor(Color(0xFF3F51B5))
            setGradientColors(listOf(Color(0xFF3F51B5), Color(0xFF006A6A)))
            _backgroundImageOffsetX.value = 0f
            _backgroundImageOffsetY.value = 0f
            _backgroundImageScale.value = 1.0f
            _backgroundImageBlur.value = 0f
            _backgroundPattern.value = BackgroundPattern.NONE
            _patternColor.value = Color.White
            _patternAlpha.value = 0.1f
            _patternScale.value = 1.0f
        }
        _backgroundImage.value = null
        _backgroundImageUri.value = null
    }

    fun resetAdjustTab() {
        initialConfig?.let { config ->
            _scale.value = config.scale
            _imageScale.value = config.imageScale
            _screenshotRotation.value = config.screenshotRotation
            _aspectRatio.value = CompositionAspectRatio.valueOf(config.aspectRatio)
            _frameOffsetX.value = config.frameOffsetX
            _frameOffsetY.value = config.frameOffsetY
            _screenshotOffsetX.value = config.screenshotOffsetX
            _screenshotOffsetY.value = config.screenshotOffsetY
            _rotation.value = config.rotation
            _shadowIntensity.value = config.shadowIntensity
            _shadowSoftness.value = config.shadowSoftness
        } ?: run {
            _scale.value = 0.8f
            _imageScale.value = 1.0f
            _screenshotRotation.value = 0f
            _aspectRatio.value = CompositionAspectRatio.SQUARE
            _frameOffsetX.value = 0f
            _frameOffsetY.value = 0f
            _screenshotOffsetX.value = 0f
            _screenshotOffsetY.value = 0f
            _rotation.value = 0f
            _shadowIntensity.value = 0.3f
            _shadowSoftness.value = 1.0f
        }
    }

    fun resetTextTab() {
        initialConfig?.let { config ->
            _heading.value = config.heading
            _subheading.value = config.subheading
            _headingSize.value = config.headingSize
            _subheadingSize.value = config.subheadingSize
            _textGap.value = config.textGap
            _textOffsetX.value = config.textOffsetX
            _textOffsetY.value = config.textOffsetY
            val colorVal = if (config.textColor == -1) Color.White.toArgb() else config.textColor
            _textColor.value = Color(colorVal)
            _textAlign.value = TextAlignLabel.valueOf(config.textAlign)
            _textShadow.value = config.textShadow
            _headingFont.value = TextFont.valueOf(config.headingFont)
            _subheadingFont.value = TextFont.valueOf(config.subheadingFont)
            _headingBold.value = config.headingBold
            _subheadingBold.value = config.subheadingBold
            _textZIndex.value = config.textZIndex
            _textBackgroundStyle.value = TextBackgroundStyle.NONE
            _textBackgroundColor.value = Color.Black
            _textBackgroundAlpha.value = 0.5f
            _textBackgroundPadding.value = 24f
            _textBackgroundCornerRadius.value = 16f
            _showWatermark.value = if (config.watermarkText == "Made with Skreenup") settingsManager.showWatermark.value else config.showWatermark
            _watermarkText.value = if (config.watermarkText == "Made with Skreenup") settingsManager.customWatermark.value else config.watermarkText
            
            // Sync with text layers
            updateSelectedOverlay { it.copy(
                heading = config.heading,
                subheading = config.subheading,
                headingSize = config.headingSize,
                subheadingSize = config.subheadingSize,
                textGap = config.textGap,
                offsetX = config.textOffsetX,
                offsetY = config.textOffsetY,
                color = colorVal,
                textAlign = config.textAlign,
                textShadow = config.textShadow,
                headingFont = config.headingFont,
                subheadingFont = config.subheadingFont,
                headingBold = config.headingBold,
                subheadingBold = config.subheadingBold,
                zIndex = config.textZIndex,
                backgroundStyle = TextBackgroundStyle.NONE.name,
                backgroundColor = Color.Black.toArgb(),
                backgroundAlpha = 0.5f,
                backgroundPadding = 24f,
                backgroundCornerRadius = 16f,
                isVisible = true
            ) }
        } ?: run {
            _heading.value = ""
            _subheading.value = ""
            _headingSize.value = 60f
            _subheadingSize.value = 40f
            _textGap.value = 20f
            _textOffsetX.value = 0f
            _textOffsetY.value = 0f
            _textColor.value = Color.White
            _textAlign.value = TextAlignLabel.CENTER
            _textShadow.value = true
            _headingFont.value = TextFont.POPPINS
            _subheadingFont.value = TextFont.POPPINS
            _headingBold.value = true
            _subheadingBold.value = false
            _textZIndex.value = 1
            _textBackgroundStyle.value = TextBackgroundStyle.NONE
            _textBackgroundColor.value = Color.Black
            _textBackgroundAlpha.value = 0.5f
            _textBackgroundPadding.value = 24f
            _textBackgroundCornerRadius.value = 16f
            _showWatermark.value = settingsManager.showWatermark.value
            _watermarkText.value = settingsManager.customWatermark.value

            // Sync with text layers
            updateSelectedOverlay { it.copy(
                heading = "",
                subheading = "",
                headingSize = 60f,
                subheadingSize = 40f,
                textGap = 20f,
                offsetX = 0f,
                offsetY = 0f,
                color = Color.White.toArgb(),
                textAlign = TextAlignLabel.CENTER.name,
                textShadow = true,
                headingFont = TextFont.POPPINS.name,
                subheadingFont = TextFont.POPPINS.name,
                headingBold = true,
                subheadingBold = false,
                zIndex = 1,
                backgroundStyle = TextBackgroundStyle.NONE.name,
                backgroundColor = Color.Black.toArgb(),
                backgroundAlpha = 0.5f,
                backgroundPadding = 24f,
                backgroundCornerRadius = 16f,
                isVisible = true
            ) }
        }
    }

    fun resetAll() {
        resetFrameTab()
        resetBackgroundTab()
        resetAdjustTab()
        resetTextTab()
        _deviceFramePosition.value = -1
    }

    fun clearInitialConfig() {
        initialConfig = null
    }

    private val _isSaved = MutableStateFlow(true)
    val isSaved: StateFlow<Boolean> = _isSaved.asStateFlow()

    fun loadPreset(id: Long) {
        viewModelScope.launch {
            presetDao.getAllPresets().first().find { it.id == id }?.let { p ->
                val config = Json.decodeFromString<EditorConfig>(p.configJson)
                initialConfig = config
                applyConfig(config)
                _isSaved.value = true
            }
        }
    }

    fun loadStaticTemplate(id: String) {
        PRESET_TEMPLATES.find { it.id == id }?.let { template ->
            initialConfig = template.config
            applyConfig(template.config)
            _isSaved.value = true
        }
    }

    // Better to use a direct query for single item
    fun loadProject(id: Long) {
        viewModelScope.launch {
            projectDao.getProjectById(id)?.let { p ->
                val config = Json.decodeFromString<EditorConfig>(p.configJson)
                initialConfig = config
                applyConfig(config)
                _isSaved.value = true
            }
        }
    }

    fun loadLastProject() {
        settingsManager.getLastEditorConfig()?.let { json ->
            try {
                val config = Json.decodeFromString<EditorConfig>(json)
                applyConfig(config)
                _isSaved.value = false // Last unsaved state
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun saveStateToPrefs() {
        if (settingsManager.continueLastProject.value) {
            val config = getCurrentConfig()
            settingsManager.saveLastEditorConfig(Json.encodeToString(config))
        }
    }

    private fun getCurrentConfig(): EditorConfig {
        return EditorConfig(
            selectedDeviceName = _selectedDevice.value.name,
            screenshotUris = _screenshotUris.value,
            deviceLayers = _deviceLayers.value,
            backgroundType = _backgroundType.value.name,
            backgroundColor = _backgroundColor.value.toArgb(),
            gradientColors = _gradientColors.value.map { it.toArgb() },
            backgroundImageUri = _backgroundImageUri.value,
            backgroundImageOffsetX = _backgroundImageOffsetX.value,
            backgroundImageOffsetY = _backgroundImageOffsetY.value,
            backgroundImageScale = _backgroundImageScale.value,
            backgroundImageBlur = _backgroundImageBlur.value,
            backgroundPattern = _backgroundPattern.value.name,
            patternColor = _patternColor.value.toArgb(),
            patternAlpha = _patternAlpha.value,
            patternScale = _patternScale.value,
            screenBackgroundColor = _screenBackgroundColor.value.toArgb(),
            textLayers = _overlayLayers.value,
            // Legacy support
            heading = _heading.value,
            subheading = _subheading.value,
            headingFont = _headingFont.value.name,
            subheadingFont = _subheadingFont.value.name,
            headingSize = _headingSize.value,
            subheadingSize = _subheadingSize.value,
            textGap = _textGap.value,
            textOffsetX = _textOffsetX.value,
            textOffsetY = _textOffsetY.value,
            textColor = _textColor.value.toArgb(),
            textAlign = _textAlign.value.name,
            textAlignment = _textAlignment.value.name,
            headingBold = _headingBold.value,
            subheadingBold = _subheadingBold.value,
            textShadow = _textShadow.value,
            textZIndex = _textZIndex.value,
            // End legacy
            scale = _scale.value,
            imageScale = _imageScale.value,
            screenshotRotation = _screenshotRotation.value,
            aspectRatio = _aspectRatio.value.name,
            customAspectRatioWidth = _customAspectRatioWidth.value,
            customAspectRatioHeight = _customAspectRatioHeight.value,
            frameOffsetX = _frameOffsetX.value,
            frameOffsetY = _frameOffsetY.value,
            screenshotOffsetX = _screenshotOffsetX.value,
            screenshotOffsetY = _screenshotOffsetY.value,
            rotation = _rotation.value,
            showReflection = _showReflection.value,
            shadowIntensity = _shadowIntensity.value,
            shadowSoftness = _shadowSoftness.value,
            deviceFramePosition = _deviceFramePosition.value,
            showWatermark = _showWatermark.value,
            watermarkText = _watermarkText.value
        )
    }

    fun applyConfig(config: EditorConfig) {
        _selectedDevice.value = DeviceModels.find { it.name == config.selectedDeviceName } ?: DeviceModels.first()
        _backgroundType.value = BackgroundType.valueOf(config.backgroundType)
        _backgroundColor.value = Color(config.backgroundColor)
        _gradientColors.value = config.gradientColors.map { Color(it) }
        
        if (config.deviceLayers.isNotEmpty()) {
            _deviceLayers.value = config.deviceLayers
        } else {
            val legacyLayer = DeviceLayer(
                id = "default_device",
                deviceName = config.selectedDeviceName,
                screenshotUri = config.screenshotUris.firstOrNull(),
                offsetX = config.frameOffsetX,
                offsetY = config.frameOffsetY,
                scale = config.scale,
                imageScale = config.imageScale,
                rotation = config.rotation,
                screenshotRotation = config.screenshotRotation,
                screenshotOffsetX = config.screenshotOffsetX,
                screenshotOffsetY = config.screenshotOffsetY
            )
            _deviceLayers.value = listOf(legacyLayer)
        }

        val firstLayer = _deviceLayers.value.firstOrNull()
        if (firstLayer != null) {
            _selectedDeviceId.value = firstLayer.id
            _selectedDevice.value = DeviceModels.find { it.name == firstLayer.deviceName } ?: DeviceModels.first()
            _scale.value = firstLayer.scale
            _rotation.value = firstLayer.rotation
            _frameOffsetX.value = firstLayer.offsetX
            _frameOffsetY.value = firstLayer.offsetY
        }

        _screenshotUris.value = _deviceLayers.value.mapNotNull { it.screenshotUri }
        viewModelScope.launch {
            val bitmapMap = mutableMapOf<String, ImageBitmap>()
            _deviceLayers.value.forEach { layer ->
                layer.screenshotUri?.let { uriStr ->
                    val bitmap = ImageLoaderHelper.loadBitmapFromUri(getApplication(), Uri.parse(uriStr))?.asImageBitmap()
                    if (bitmap != null) {
                        bitmapMap[layer.id] = bitmap
                    }
                }
            }
            _deviceBitmaps.value = bitmapMap
            _screenshots.value = bitmapMap.values.toList()
            bitmapMap.values.firstOrNull()?.let { extractSmartPalette(it.asAndroidBitmap()) }
        }

        _backgroundImageUri.value = config.backgroundImageUri
        config.backgroundImageUri?.let { uriStr ->
            viewModelScope.launch {
                val bitmap = if (uriStr.startsWith("http")) {
                    ImageLoaderHelper.loadBitmapFromUrl(getApplication(), uriStr)
                } else {
                    ImageLoaderHelper.loadBitmapFromUri(getApplication(), Uri.parse(uriStr))
                }
                _backgroundImage.value = bitmap?.asImageBitmap()
            }
        }

        _backgroundImageOffsetX.value = config.backgroundImageOffsetX
        _backgroundImageOffsetY.value = config.backgroundImageOffsetY
        _backgroundImageScale.value = config.backgroundImageScale
        _backgroundImageBlur.value = config.backgroundImageBlur
        
        _backgroundPattern.value = try {
            BackgroundPattern.valueOf(config.backgroundPattern)
        } catch (e: Exception) {
            BackgroundPattern.NONE
        }
        _patternColor.value = Color(config.patternColor)
        _patternAlpha.value = config.patternAlpha
        _patternScale.value = config.patternScale
        
        _screenBackgroundColor.value = Color(config.screenBackgroundColor)

        _aspectRatio.value = try {
            CompositionAspectRatio.valueOf(config.aspectRatio)
        } catch (e: Exception) {
            CompositionAspectRatio.SQUARE
        }
        _customAspectRatioWidth.value = config.customAspectRatioWidth
        _customAspectRatioHeight.value = config.customAspectRatioHeight

        if (config.textLayers.isNotEmpty()) {
            _overlayLayers.value = config.textLayers.map { layer ->
                if (layer.textAlignment == "CENTER" && layer.textAlign != "CENTER") {
                    layer.copy(textAlignment = layer.textAlign)
                } else layer
            }
            loadOverlayImages(_overlayLayers.value)
            config.textLayers.firstOrNull()?.let { selectOverlay(it.id) }
        } else {
            // Migration from legacy
            val legacyLayer = OverlayLayer(
                heading = config.heading,
                subheading = config.subheading,
                headingFont = config.headingFont,
                subheadingFont = config.subheadingFont,
                headingSize = config.headingSize,
                subheadingSize = config.subheadingSize,
                textGap = config.textGap,
                offsetX = config.textOffsetX,
                offsetY = config.textOffsetY,
                color = if (config.textColor == -1) Color.White.toArgb() else config.textColor,
                textAlign = config.textAlign,
                textAlignment = if (config.textAlignment == "CENTER" && config.textAlign != "CENTER") config.textAlign else config.textAlignment,
                headingBold = config.headingBold,
                subheadingBold = config.subheadingBold,
                textShadow = config.textShadow,
                zIndex = config.textZIndex
            )
            _overlayLayers.value = listOf(legacyLayer)
            selectOverlay(legacyLayer.id)
        }

        _scale.value = config.scale
        _imageScale.value = config.imageScale
        _screenshotRotation.value = config.screenshotRotation
        _aspectRatio.value = CompositionAspectRatio.valueOf(config.aspectRatio)
        _frameOffsetX.value = config.frameOffsetX
        _frameOffsetY.value = config.frameOffsetY
        _screenshotOffsetX.value = config.screenshotOffsetX
        _screenshotOffsetY.value = config.screenshotOffsetY
        _rotation.value = config.rotation
        _showReflection.value = config.showReflection
        _shadowIntensity.value = config.shadowIntensity
        _shadowSoftness.value = config.shadowSoftness
        _deviceFramePosition.value = config.deviceFramePosition
        _textShadow.value = config.textShadow
        _textZIndex.value = config.textZIndex
        _showWatermark.value = if (config.watermarkText == "Made with Skreenup") settingsManager.showWatermark.value else config.showWatermark
        _watermarkText.value = if (config.watermarkText == "Made with Skreenup") settingsManager.customWatermark.value else config.watermarkText
    }

    private fun loadOverlayImages(layers: List<OverlayLayer>) {
        _overlayImageBitmaps.value = emptyMap()
        val imageUris = layers.filter { it.type == OverlayType.IMAGE }.mapNotNull { it.imageUri }.distinct()
        imageUris.forEach { uriString ->
            viewModelScope.launch {
                ImageLoaderHelper.loadBitmapFromUri(getApplication(), Uri.parse(uriString))?.asImageBitmap()?.let { bitmap ->
                    _overlayImageBitmaps.value = _overlayImageBitmaps.value + (uriString to bitmap)
                }
            }
        }
    }

    fun saveTemplate(name: String = "My Template", previewUri: String? = null) {
        viewModelScope.launch {
            val currentConfig = getCurrentConfig()
            val templateConfig = currentConfig.copy(screenshotUris = emptyList())
            val templateConfigJson = Json.encodeToString(templateConfig)
            val historyConfigJson = Json.encodeToString(currentConfig)
            
            // Save to Presets (Templates) without screenshot
            val preset = Preset(
                name = name,
                configJson = templateConfigJson,
                previewUri = previewUri
            )
            presetDao.insertPreset(preset)

            // Also Save to History (Projects) with screenshot
            val project = Project(
                name = name,
                configJson = historyConfigJson,
                previewUri = previewUri
            )
            projectDao.insertProject(project)

            _isSaved.value = true
        }
    }

    fun saveToHistory(previewUri: String? = null) {
        viewModelScope.launch {
            val config = getCurrentConfig()
            val project = Project(
                name = "Recent Project ${System.currentTimeMillis()}",
                configJson = Json.encodeToString(config),
                previewUri = previewUri
            )
            projectDao.insertProject(project)
        }
    }

    private fun parseHexColor(hex: String): Color? {
        return try {
            val h = if (hex.startsWith("#")) hex else "#$hex"
            Color(android.graphics.Color.parseColor(h))
        } catch (e: Exception) {
            null
        }
    }
}

object ImageLoaderHelper {
    private var singletonLoader: ImageLoader? = null

    private fun getLoader(context: android.content.Context): ImageLoader {
        return singletonLoader ?: synchronized(this) {
            singletonLoader ?: ImageLoader.Builder(context.applicationContext)
                .crossfade(true)
                .allowHardware(false)
                .components { add(SvgDecoder.Factory()) }
                .build().also { singletonLoader = it }
        }
    }

    suspend fun loadBitmapFromUri(context: android.content.Context, uri: Uri): android.graphics.Bitmap? {
        return withContext(Dispatchers.IO) {
            val loader = getLoader(context)
            val request = ImageRequest.Builder(context)
                .data(uri)
                .build()

            val result = loader.execute(request)
            if (result is SuccessResult) {
                runCatching { result.drawable.toBitmap() }.getOrNull()
            } else {
                null
            }
        }
    }

    suspend fun loadBitmapFromUrl(context: android.content.Context, url: String): android.graphics.Bitmap? {
        return withContext(Dispatchers.IO) {
            val loader = getLoader(context)
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(1024, 1024) // Optimized size for backgrounds
                .build()

            val result = loader.execute(request)
            if (result is SuccessResult) {
                runCatching { result.drawable.toBitmap() }.getOrNull()
            } else {
                null
            }
        }
    }
}

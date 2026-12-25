package com.example.skreenup.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.skreenup.ui.models.BackgroundType
import com.example.skreenup.ui.models.CompositionAspectRatio
import com.example.skreenup.ui.models.CutoutType
import com.example.skreenup.ui.models.DeviceModel
import com.example.skreenup.ui.models.DeviceModels
import com.example.skreenup.ui.models.DeviceLayer
import com.example.skreenup.ui.models.FrameType
import com.example.skreenup.ui.models.OverlayLayer
import com.example.skreenup.ui.models.OverlayType
import com.example.skreenup.ui.models.DecorationShape
import com.example.skreenup.ui.models.TextBackgroundStyle
import android.graphics.Typeface
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint as NativePaint
import android.content.Context
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.request.SuccessResult
import android.graphics.drawable.Drawable
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.pill
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.CornerRounding
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin

object MockupRenderer {
    // Caching for performance during animations/interaction
    private var lastBlurSource: ImageBitmap? = null
    private var lastBlurRadius: Float = -1f
    private var cachedBlurredBitmap: ImageBitmap? = null

    private var lastShadowIntensity: Float = -1f
    private var lastShadowSoftness: Float = -1f
    private var lastPixelScale: Float = -1f
    private val shadowPaints = arrayOfNulls<NativePaint>(3)

    fun DrawScope.drawMockup(
        screenshot: ImageBitmap?,
        deviceModel: DeviceModel,
        backgroundType: BackgroundType,
        backgroundColor: Color,
        gradientColors: List<Color>,
        backgroundImage: ImageBitmap?,
        backgroundImageOffsetX: Float = 0f,
        backgroundImageOffsetY: Float = 0f,
        backgroundImageScale: Float = 1.0f,
        backgroundImageBlur: Float = 0f,
        backgroundPattern: com.example.skreenup.ui.models.BackgroundPattern = com.example.skreenup.ui.models.BackgroundPattern.NONE,
        patternColor: Color = Color.White,
        patternAlpha: Float = 0.1f,
        patternScale: Float = 1.0f,
        scale: Float,
        imageScale: Float,
        frameOffsetX: Float,
        frameOffsetY: Float,
        screenshotOffsetX: Float,
        screenshotOffsetY: Float,
        aspectRatio: CompositionAspectRatio,
        customAspectRatioWidth: Float = 1f,
        customAspectRatioHeight: Float = 1f,
        screenBackgroundColor: Color = Color(0xFF2C2C2C),
        isExport: Boolean = false,
        rotationDegrees: Float = 0f,
        screenshotRotation: Float = 0f,
        textLayers: List<OverlayLayer> = emptyList(),
        selectedTextLayerId: String? = null,
        editingTextLayerId: String? = null,
        showReflection: Boolean = true,
        shadowIntensity: Float = 0.3f,
        shadowSoftness: Float = 1.0f,
        showWatermark: Boolean = false,
        watermarkText: String = "",
        deviceLayers: List<com.example.skreenup.ui.models.DeviceLayer> = emptyList(),
        deviceBitmaps: Map<String, ImageBitmap> = emptyMap(),
        overlayImageBitmaps: Map<String, ImageBitmap> = emptyMap(),
        context: Context? = null
    ) {
        val effectiveRatio = if (aspectRatio == CompositionAspectRatio.CUSTOM) {
            customAspectRatioWidth / customAspectRatioHeight
        } else {
            aspectRatio.ratio
        }

        val canvasWidth = size.width
        val canvasHeight = size.height

        // Calculate composition area based on aspect ratio
        val compWidth: Float
        val compHeight: Float
        if (canvasWidth / canvasHeight > effectiveRatio) {
            compHeight = canvasHeight
            compWidth = compHeight * effectiveRatio
        } else {
            compWidth = canvasWidth
            compHeight = compWidth / effectiveRatio
        }

        val compLeft = (canvasWidth - compWidth) / 2
        val compTop = (canvasHeight - compHeight) / 2
        val compRect = Rect(Offset(compLeft, compTop), Size(compWidth, compHeight))

        // Normalized Scaling Factor: Base everything on a 1000px width "design space"
        // This ensures the preview and export are visually identical regardless of resolution.
        val resolutionScale = compWidth / 1000f

        // 1. Draw Background (STRICTLY FIRST)
        clipPath(Path().apply { addRect(compRect) }) {
            when (backgroundType) {
                BackgroundType.SOLID -> {
                    drawRect(color = backgroundColor, topLeft = Offset(compLeft, compTop), size = Size(compWidth, compHeight))
                }
                BackgroundType.GRADIENT -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = gradientColors,
                            start = Offset(compLeft, compTop),
                            end = Offset(compLeft + compWidth, compTop + compHeight)
                        ),
                        topLeft = Offset(compLeft, compTop),
                        size = Size(compWidth, compHeight)
                    )
                }
                BackgroundType.IMAGE -> {
                    if (backgroundImage != null) {
                        val imgAspectRatio = backgroundImage.width.toFloat() / backgroundImage.height.toFloat()
                        val compAspectRatio = compWidth / compHeight

                        var drawWidth: Float
                        var drawHeight: Float

                        if (imgAspectRatio > compAspectRatio) {
                            drawHeight = compHeight * backgroundImageScale
                            drawWidth = drawHeight * imgAspectRatio
                        } else {
                            drawWidth = compWidth * backgroundImageScale
                            drawHeight = drawWidth / imgAspectRatio
                        }

                        val drawLeft = compLeft + (compWidth - drawWidth) / 2 + (backgroundImageOffsetX * resolutionScale)
                        val drawTop = compTop + (compHeight - drawHeight) / 2 + (backgroundImageOffsetY * resolutionScale)

                        val useBlur = backgroundImageBlur > 0

                        val imageToDraw = if (useBlur) {
                            if (backgroundImage === lastBlurSource && backgroundImageBlur == lastBlurRadius && cachedBlurredBitmap != null) {
                                cachedBlurredBitmap!!
                            } else {
                                // Recycle old blurred bitmap if it exists
                                // cachedBlurredBitmap?.asAndroidBitmap()?.recycle() 
                                // ^ Careful with recycling if it might still be in use by another frame
                                
                                val blurred = applyBlurToBitmap(backgroundImage.asAndroidBitmap(), backgroundImageBlur)
                                    ?.asImageBitmap() ?: backgroundImage
                                
                                lastBlurSource = backgroundImage
                                lastBlurRadius = backgroundImageBlur
                                cachedBlurredBitmap = blurred
                                blurred
                            }
                        } else {
                            backgroundImage
                        }

                        drawImage(
                            image = imageToDraw,
                            dstOffset = IntOffset(drawLeft.toInt(), drawTop.toInt()),
                            dstSize = IntSize(drawWidth.toInt(), drawHeight.toInt()),
                            blendMode = BlendMode.SrcOver
                        )
                    } else {
                        drawRect(color = Color.LightGray, topLeft = Offset(compLeft, compTop), size = Size(compWidth, compHeight))
                    }
                }
                BackgroundType.TRANSPARENT -> {
                    // Do nothing, leave it transparent
                }
            }

            // Draw Background Pattern
            if (backgroundPattern != com.example.skreenup.ui.models.BackgroundPattern.NONE) {
                drawBackgroundPattern(
                    pattern = backgroundPattern,
                    color = patternColor,
                    alpha = patternAlpha,
                    scale = patternScale,
                    compRect = compRect,
                    resScale = resolutionScale
                )
            }
        }

        // Draw Canvas Border for Editor
        if (!isExport) {
            drawRect(
                color = Color.White.copy(alpha = 0.2f),
                topLeft = Offset(compLeft, compTop),
                size = Size(compWidth, compHeight),
                style = Stroke(width = 1f * resolutionScale)
            )
        }

        // 2. Calculate frame dimensions
        val frameAspectRatio = deviceModel.aspectRatio
        var frameWidth: Float
        var frameHeight: Float

        if (compWidth / compHeight > frameAspectRatio) {
            frameHeight = compHeight * scale
            frameWidth = frameHeight * frameAspectRatio
        } else {
            frameWidth = compWidth * scale
            frameHeight = frameWidth / frameAspectRatio
        }

        val currentFrameOffsetX = frameOffsetX * resolutionScale
        val currentFrameOffsetY = frameOffsetY * resolutionScale
        val currentScreenshotOffsetX = screenshotOffsetX * resolutionScale
        val currentScreenshotOffsetY = screenshotOffsetY * resolutionScale

        val frameLeft = compLeft + (compWidth - frameWidth) / 2 + currentFrameOffsetX
        val frameTop = compTop + (compHeight - frameHeight) / 2 + currentFrameOffsetY

        val pixelScale = frameWidth / deviceModel.widthMm
        val cornerRadiusPx = (deviceModel.cornerRadiusDp * 0.3527f) * pixelScale

        // Pivot for rotation = center of frame + chassis area
        val isLaptop = deviceModel.type == FrameType.LAPTOP && deviceModel.hasChassis
        val chassisTotalHeight = if (isLaptop) 14f * pixelScale else 0f
        val pivotX = frameLeft + frameWidth / 2
        val pivotY = frameTop + (frameHeight + chassisTotalHeight) / 2

        // ── 3. Prepare All Layers for Drawing Sorted by Z-Index ──
        val effectiveDeviceLayers = if (deviceLayers.isNotEmpty()) {
            deviceLayers.filter { it.isVisible }
        } else {
            listOf(
                com.example.skreenup.ui.models.DeviceLayer(
                    id = "default",
                    deviceName = deviceModel.name,
                    offsetX = frameOffsetX,
                    offsetY = frameOffsetY,
                    scale = scale,
                    imageScale = imageScale,
                    rotation = rotationDegrees,
                    screenshotRotation = screenshotRotation,
                    screenshotOffsetX = screenshotOffsetX,
                    screenshotOffsetY = screenshotOffsetY
                )
            )
        }

        val allCanvasLayers: List<Any> = (effectiveDeviceLayers + textLayers.filter { it.isVisible && it.id != editingTextLayerId })
            .sortedBy { layer ->
                when (layer) {
                    is DeviceLayer -> layer.zIndex
                    is OverlayLayer -> layer.zIndex
                    else -> 0
                }
            }

        // ── 4. Draw Content based on Z-Index ──
        clipPath(Path().apply { addRect(compRect) }) {
            allCanvasLayers.forEach { canvasLayer ->
                when (canvasLayer) {
                    is DeviceLayer -> {
                        val devLayer = canvasLayer
                        val devModel = DeviceModels.find { it.name == devLayer.deviceName } ?: deviceModel
                        val devScreenshot = if (effectiveDeviceLayers.size == 1) (screenshot ?: deviceBitmaps[devLayer.id]) else (deviceBitmaps[devLayer.id] ?: screenshot)
                        
                        val devFrameAspectRatio = devModel.aspectRatio
                        var devFrameWidth: Float
                        var devFrameHeight: Float

                        if (compWidth / compHeight > devFrameAspectRatio) {
                            devFrameHeight = compHeight * devLayer.scale
                            devFrameWidth = devFrameHeight * devFrameAspectRatio
                        } else {
                            devFrameWidth = compWidth * devLayer.scale
                            devFrameHeight = devFrameWidth / devFrameAspectRatio
                        }

                        val devFrameOffsetX = devLayer.offsetX * resolutionScale
                        val devFrameOffsetY = devLayer.offsetY * resolutionScale
                        val devScreenshotOffsetX = devLayer.screenshotOffsetX * resolutionScale
                        val devScreenshotOffsetY = devLayer.screenshotOffsetY * resolutionScale

                        val devFrameLeft = compLeft + (compWidth - devFrameWidth) / 2 + devFrameOffsetX
                        val devFrameTop = compTop + (compHeight - devFrameHeight) / 2 + devFrameOffsetY

                        val devPixelScale = devFrameWidth / devModel.widthMm
                        val devCornerRadiusPx = (devModel.cornerRadiusDp * 0.3527f) * devPixelScale

                        val devIsLaptop = devModel.type == FrameType.LAPTOP && devModel.hasChassis
                        val devChassisTotalHeight = if (devIsLaptop) 14f * devPixelScale else 0f
                        val devPivotX = devFrameLeft + devFrameWidth / 2
                        val devPivotY = devFrameTop + (devFrameHeight + devChassisTotalHeight) / 2

                        withTransform({
                            rotate(degrees = devLayer.rotation, pivot = Offset(devPivotX, devPivotY))
                        }) {
                            drawDeviceAndContent(
                                deviceModel = devModel,
                                screenshot = devScreenshot,
                                imageScale = devLayer.imageScale,
                                frameLeft = devFrameLeft,
                                frameTop = devFrameTop,
                                frameWidth = devFrameWidth,
                                frameHeight = devFrameHeight,
                                pixelScale = devPixelScale,
                                cornerRadiusPx = devCornerRadiusPx,
                                currentScreenshotOffsetX = devScreenshotOffsetX,
                                currentScreenshotOffsetY = devScreenshotOffsetY,
                                screenshotRotation = devLayer.screenshotRotation,
                                screenBackgroundColor = Color(devLayer.screenBackgroundColor),
                                showReflection = showReflection,
                                shadowIntensity = shadowIntensity,
                                shadowSoftness = shadowSoftness
                            )
                        }
                    }
                    is OverlayLayer -> {
                        val layer = canvasLayer
                        if (layer.type == OverlayType.TEXT) {
                            drawTextOverlay(this, layer, compLeft, compTop, compWidth, compHeight, resolutionScale)
                        } else {
                            drawDecorationOverlay(this, layer, compLeft, compTop, compWidth, compHeight, resolutionScale, overlayImageBitmaps, context)
                        }
                    }
                }
            }
        }

        // 5. Draw Watermark
        if (showWatermark && watermarkText.isNotEmpty()) {
            val bgColorAtBottom = when (backgroundType) {
                BackgroundType.SOLID -> backgroundColor
                BackgroundType.GRADIENT -> gradientColors.lastOrNull() ?: backgroundColor
                else -> Color.Black // Default for images/transparent to show white text
            }
            
            val isBgLight = bgColorAtBottom.red * 0.299 + bgColorAtBottom.green * 0.587 + bgColorAtBottom.blue * 0.114 > 0.5
            val watermarkColor = if (isBgLight) Color.Black else Color.White
            
            val watermarkPaint = android.graphics.Paint().apply {
                color = watermarkColor.copy(alpha = 0.35f).toArgb()
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textSize = 14f * resolutionScale
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            
            val x = compLeft + compWidth / 2
            val y = compTop + compHeight - (20f * resolutionScale)
            drawContext.canvas.nativeCanvas.drawText(watermarkText, x, y, watermarkPaint)
        }
    }

    /**
     * Draws the complete device: chassis, body, shadow, screenshot, frame border, cutouts, and highlights.
     */
    private fun DrawScope.drawDeviceAndContent(
        deviceModel: DeviceModel,
        screenshot: ImageBitmap?,
        imageScale: Float,
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        frameHeight: Float,
        pixelScale: Float,
        cornerRadiusPx: Float,
        currentScreenshotOffsetX: Float,
        currentScreenshotOffsetY: Float,
        screenshotRotation: Float,
        screenBackgroundColor: Color,
        showReflection: Boolean,
        shadowIntensity: Float,
        shadowSoftness: Float
    ) {
        val frameRect = Rect(Offset(frameLeft, frameTop), Size(frameWidth, frameHeight))

        val framePath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = frameRect,
                    cornerRadius = CornerRadius(cornerRadiusPx)
                )
            )
        }

        val isLaptop = deviceModel.type == FrameType.LAPTOP && deviceModel.hasChassis

        // ── 2.1 Draw Laptop Chassis (MacBook-style) ──
        if (isLaptop) {
            drawLaptopChassis(frameLeft, frameTop, frameWidth, frameHeight, pixelScale)
        } else if (deviceModel.hasChassis && deviceModel.type == FrameType.DESKTOP) {
            // PC Monitor stand
            drawMonitorStand(frameLeft, frameTop, frameWidth, frameHeight, pixelScale)
        }

        // ── 3. Realistic Multi-layered Soft Shadow ──
        // We use the native canvas for BlurMaskFilter which provides much more realistic shadows
        if (shadowIntensity > 0) {
            val needsNewPaints = shadowIntensity != lastShadowIntensity || 
                                shadowSoftness != lastShadowSoftness || 
                                pixelScale != lastPixelScale ||
                                shadowPaints[0] == null

            if (needsNewPaints) {
                lastShadowIntensity = shadowIntensity
                lastShadowSoftness = shadowSoftness
                lastPixelScale = pixelScale

                // Layer 1: Ambient Occlusion (Close, dark)
                shadowPaints[0] = NativePaint().apply {
                    color = android.graphics.Color.BLACK
                    isAntiAlias = true
                    alpha = (255 * shadowIntensity * 0.8f).toInt()
                    maskFilter = BlurMaskFilter((2 * pixelScale * shadowSoftness).coerceAtLeast(0.1f), BlurMaskFilter.Blur.NORMAL)
                }

                // Layer 2: Main Drop Shadow
                shadowPaints[1] = NativePaint().apply {
                    color = android.graphics.Color.BLACK
                    isAntiAlias = true
                    alpha = (255 * shadowIntensity * 0.4f).toInt()
                    maskFilter = BlurMaskFilter((10 * pixelScale * shadowSoftness).coerceAtLeast(0.1f), BlurMaskFilter.Blur.NORMAL)
                }

                // Layer 3: Distant Soft Shadow
                shadowPaints[2] = NativePaint().apply {
                    color = android.graphics.Color.BLACK
                    isAntiAlias = true
                    alpha = (255 * shadowIntensity * 0.2f).toInt()
                    maskFilter = BlurMaskFilter((25 * pixelScale * shadowSoftness).coerceAtLeast(0.1f), BlurMaskFilter.Blur.NORMAL)
                }
            }

            // Draw shadow layers using cached paints
            drawContext.canvas.nativeCanvas.drawRoundRect(
                frameLeft, frameTop + 1 * pixelScale,
                frameLeft + frameWidth, frameTop + frameHeight + 1 * pixelScale,
                cornerRadiusPx, cornerRadiusPx, shadowPaints[0]!!
            )

            drawContext.canvas.nativeCanvas.drawRoundRect(
                frameLeft + 4 * pixelScale, frameTop + 8 * pixelScale,
                frameLeft + frameWidth + 4 * pixelScale, frameTop + frameHeight + 8 * pixelScale,
                cornerRadiusPx, cornerRadiusPx, shadowPaints[1]!!
            )

            drawContext.canvas.nativeCanvas.drawRoundRect(
                frameLeft + 10 * pixelScale, frameTop + 20 * pixelScale,
                frameLeft + frameWidth + 10 * pixelScale, frameTop + frameHeight + 20 * pixelScale,
                cornerRadiusPx, cornerRadiusPx, shadowPaints[2]!!
            )
        }

        // ── 4. Draw device body with metallic depth ──
        drawPath(
            path = framePath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E), Color(0xFF2C2C2E)),
                start = Offset(frameLeft, frameTop),
                end = Offset(frameLeft + frameWidth, frameTop + frameHeight)
            ),
            style = Fill
        )

        // ── 4.1 Subtle Rim Highlight (Makes it look 3D) ──
        drawPath(
            path = framePath,
            color = Color.White.copy(alpha = 0.1f),
            style = Stroke(width = 1f * pixelScale)
        )

        // ── 5. Clip and Draw Screenshot ──
        clipPath(framePath) {
            drawRect(
                color = screenBackgroundColor,
                topLeft = Offset(frameLeft, frameTop),
                size = Size(frameWidth, frameHeight)
            )

            if (screenshot != null) {
                val theta = java.lang.Math.toRadians(screenshotRotation.toDouble())
                val cosTheta = java.lang.Math.abs(java.lang.Math.cos(theta))
                val sinTheta = java.lang.Math.abs(java.lang.Math.sin(theta))
                val w = screenshot.width.toFloat()
                val h = screenshot.height.toFloat()
                val rotatedW = (w * cosTheta + h * sinTheta).toFloat()
                val rotatedH = (w * sinTheta + h * cosTheta).toFloat()
                val rotatedAspectRatio = rotatedW / rotatedH

                val s = if (frameWidth / frameHeight > rotatedAspectRatio) {
                    (frameHeight * imageScale) / rotatedH
                } else {
                    (frameWidth * imageScale) / rotatedW
                }

                val imgWidth = w * s
                val imgHeight = h * s

                val imgLeft = frameLeft + (frameWidth - imgWidth) / 2 + currentScreenshotOffsetX
                val imgTop = frameTop + (frameHeight - imgHeight) / 2 + currentScreenshotOffsetY

                withTransform({
                    rotate(degrees = screenshotRotation, pivot = Offset(imgLeft + imgWidth / 2, imgTop + imgHeight / 2))
                }) {
                    drawImage(
                        image = screenshot,
                        dstOffset = IntOffset(imgLeft.toInt(), imgTop.toInt()),
                        dstSize = IntSize(imgWidth.toInt(), imgHeight.toInt()),
                        blendMode = BlendMode.SrcOver
                    )
                }

                // Screen Inner depth (Subtle shadow on the edges of the screenshot)
                drawPath(
                    path = framePath,
                    color = Color.Black.copy(alpha = 0.15f),
                    style = Stroke(width = 2 * pixelScale)
                )

                // Reflection Effect (Glossy Diagonal Slash)
                if (showReflection) {
                    drawRect(
                        brush = Brush.linearGradient(
                            0.3f to Color.Transparent,
                            0.45f to Color.White.copy(alpha = 0.15f),
                            0.5f to Color.White.copy(alpha = 0.25f),
                            0.55f to Color.White.copy(alpha = 0.15f),
                            0.7f to Color.Transparent,
                            start = Offset(frameLeft, frameTop),
                            end = Offset(frameLeft + frameWidth, frameTop + frameHeight)
                        ),
                        topLeft = Offset(frameLeft, frameTop),
                        size = Size(frameWidth, frameHeight),
                        blendMode = BlendMode.Screen
                    )
                    
                    // Subtle top-down gradient to simulate ambient light
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                            startY = frameTop,
                            endY = frameTop + frameHeight * 0.5f
                        ),
                        topLeft = Offset(frameLeft, frameTop),
                        size = Size(frameWidth, frameHeight),
                        blendMode = BlendMode.Plus
                    )
                }
            } else {
                // Black screen with plus icon (default empty mobile frame)
                val screenCenterX = frameLeft + frameWidth / 2 + currentScreenshotOffsetX
                val screenCenterY = frameTop + frameHeight / 2 + currentScreenshotOffsetY
                
                val plusRadius = (18f * pixelScale).coerceAtLeast(12f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = plusRadius,
                    center = Offset(screenCenterX, screenCenterY)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.2f),
                    radius = plusRadius,
                    center = Offset(screenCenterX, screenCenterY),
                    style = Stroke(width = 1.5f * pixelScale)
                )
                
                val plusSize = (8f * pixelScale).coerceAtLeast(6f)
                val plusColor = Color.White.copy(alpha = 0.5f)
                drawLine(
                    color = plusColor,
                    start = Offset(screenCenterX - plusSize, screenCenterY),
                    end = Offset(screenCenterX + plusSize, screenCenterY),
                    strokeWidth = 2f * pixelScale
                )
                drawLine(
                    color = plusColor,
                    start = Offset(screenCenterX, screenCenterY - plusSize),
                    end = Offset(screenCenterX, screenCenterY + plusSize),
                    strokeWidth = 2f * pixelScale
                )

                if (frameWidth > 80f * pixelScale) {
                    val textPaint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        alpha = (255 * 0.4f).toInt()
                        typeface = Typeface.create("sans-serif", Typeface.BOLD)
                        textSize = (10f * pixelScale).coerceAtLeast(8f)
                        isAntiAlias = true
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "TAP TO ADD",
                        screenCenterX,
                        screenCenterY + plusRadius + 14f * pixelScale,
                        textPaint
                    )
                }
            }
        }

        // 6. Draw Frame Border and Cutouts ──
        val isHandheld = deviceModel.type == FrameType.IPHONE || 
                         deviceModel.type == FrameType.ANDROID_PHONE || 
                         deviceModel.type == FrameType.TABLET
        val strokeWidth = 5 * (frameWidth / 300f)

        // 6a. Frame (Outer Rim)
        val frameOutlineColor = if (deviceModel.cutoutType == CutoutType.SAFARI) {
            Color.White
        } else {
            Color(0xFF2C2C2C)
        }

        drawPath(
            path = framePath,
            color = frameOutlineColor,
            style = Stroke(width = if (isHandheld) strokeWidth else 2 * pixelScale)
        )

        // 6b. Inner Bezel (Deep Black)
        val bezelWidthPx = (deviceModel.bezelWidthDp * 0.3527f) * pixelScale
        drawPath(
            path = framePath,
            color = Color.Black,
            style = Stroke(width = bezelWidthPx)
        )

        // 6c. Cutouts
        when (deviceModel.cutoutType) {
            CutoutType.DYNAMIC_ISLAND -> {
                val islandWidthPx = 18 * pixelScale
                val islandHeightPx = 5 * pixelScale
                val islandRect = Rect(
                    offset = Offset(frameLeft + (frameWidth - islandWidthPx) / 2, frameTop + 4 * pixelScale),
                    size = Size(islandWidthPx, islandHeightPx)
                )
                drawRoundRect(
                    color = Color.Black,
                    topLeft = islandRect.topLeft,
                    size = islandRect.size,
                    cornerRadius = CornerRadius(islandHeightPx / 2)
                )
            }
            CutoutType.NOTCH -> {
                val notchWidthPx = 34 * pixelScale
                val notchHeightPx = 5.5f * pixelScale
                val notchRect = Rect(
                    offset = Offset(frameLeft + (frameWidth - notchWidthPx) / 2, frameTop),
                    size = Size(notchWidthPx, notchHeightPx)
                )
                val notchPath = Path().apply {
                    moveTo(notchRect.left, notchRect.top)
                    lineTo(notchRect.right, notchRect.top)
                    lineTo(notchRect.right, notchRect.bottom - 2 * pixelScale)
                    quadraticTo(notchRect.right, notchRect.bottom, notchRect.right - 2 * pixelScale, notchRect.bottom)
                    lineTo(notchRect.left + 2 * pixelScale, notchRect.bottom)
                    quadraticTo(notchRect.left, notchRect.bottom, notchRect.left, notchRect.bottom - 2 * pixelScale)
                    close()
                }
                drawPath(path = notchPath, color = Color.Black)
            }
            CutoutType.DOT -> {
                val dotDiameterPx = 4 * pixelScale
                drawCircle(
                    color = Color.Black,
                    radius = dotDiameterPx / 2,
                    center = Offset(frameLeft + frameWidth / 2, frameTop + 4 * pixelScale)
                )
            }
            CutoutType.LAPTOP_NOTCH -> {
                // Small webcam notch at top-center of screen
                val notchWidthPx = 8f * pixelScale
                val notchHeightPx = 3.5f * pixelScale
                drawRoundRect(
                    color = Color(0xFF0A0A0A),
                    topLeft = Offset(
                        frameLeft + (frameWidth - notchWidthPx) / 2,
                        frameTop + 1.5f * pixelScale
                    ),
                    size = Size(notchWidthPx, notchHeightPx),
                    cornerRadius = CornerRadius(notchHeightPx / 2)
                )
                // Camera dot
                val dotRadius = 1.2f * pixelScale
                drawCircle(
                    color = Color(0xFF333333),
                    radius = dotRadius,
                    center = Offset(
                        frameLeft + frameWidth / 2,
                        frameTop + 1.5f * pixelScale + notchHeightPx / 2
                    )
                )
            }
            CutoutType.SAFARI -> {
                drawSafariHeader(frameLeft, frameTop, frameWidth, pixelScale, cornerRadiusPx)
            }
            CutoutType.CHROME -> {
                drawChromeHeader(frameLeft, frameTop, frameWidth, pixelScale, cornerRadiusPx)
            }
            CutoutType.OPERA -> {
                drawOperaHeader(frameLeft, frameTop, frameWidth, frameHeight, pixelScale, cornerRadiusPx)
            }
            CutoutType.NONE -> {}
        }
    }

    /**
     * Draws a MacBook-style chassis: lid edge, wedge base with metallic gradient,
     * front lip, and subtle trackpad indent.
     */
    private fun DrawScope.drawLaptopChassis(
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        frameHeight: Float,
        pixelScale: Float
    ) {
        val chassisOverhang = frameWidth * 0.03f
        val chassisWidth = frameWidth + chassisOverhang * 2
        val chassisLeft = frameLeft - chassisOverhang
        val chassisTopY = frameTop + frameHeight

        // ── Lid hinge edge (thin dark line between screen and base) ──
        val hingeHeight = 2f * pixelScale
        drawRoundRect(
            color = Color(0xFF1C1C1E),
            topLeft = Offset(chassisLeft, chassisTopY),
            size = Size(chassisWidth, hingeHeight),
            cornerRadius = CornerRadius(0f)
        )

        // ── Main base body (wedge: thicker at rear, thinner at front) ──
        val baseHeight = 8f * pixelScale
        val baseTopY = chassisTopY + hingeHeight
        val baseFrontRadius = 2f * pixelScale
        val baseRearRadius = 1f * pixelScale

        val basePath = Path().apply {
            // Top-left (rear, slightly rounded)
            moveTo(chassisLeft + baseRearRadius, baseTopY)
            // Top edge
            lineTo(chassisLeft + chassisWidth - baseRearRadius, baseTopY)
            // Top-right corner
            quadraticTo(
                chassisLeft + chassisWidth, baseTopY,
                chassisLeft + chassisWidth, baseTopY + baseRearRadius
            )
            // Right edge to bottom-right
            lineTo(chassisLeft + chassisWidth - chassisOverhang * 0.3f, baseTopY + baseHeight - baseFrontRadius)
            quadraticTo(
                chassisLeft + chassisWidth - chassisOverhang * 0.3f, baseTopY + baseHeight,
                chassisLeft + chassisWidth - chassisOverhang * 0.3f - baseFrontRadius, baseTopY + baseHeight
            )
            // Bottom edge
            lineTo(chassisLeft + chassisOverhang * 0.3f + baseFrontRadius, baseTopY + baseHeight)
            // Bottom-left corner
            quadraticTo(
                chassisLeft + chassisOverhang * 0.3f, baseTopY + baseHeight,
                chassisLeft + chassisOverhang * 0.3f, baseTopY + baseHeight - baseFrontRadius
            )
            // Left edge to top-left
            lineTo(chassisLeft, baseTopY + baseRearRadius)
            quadraticTo(chassisLeft, baseTopY, chassisLeft + baseRearRadius, baseTopY)
            close()
        }

        // Metallic gradient fill for the base
        drawPath(
            path = basePath,
            brush = Brush.verticalGradient(
                0.0f to Color(0xFFD4D4D8),
                0.3f to Color(0xFFE8E8ED),
                0.5f to Color(0xFFC7C7CC),
                0.8f to Color(0xFFB0B0B5),
                1.0f to Color(0xFFA0A0A5),
                startY = baseTopY,
                endY = baseTopY + baseHeight
            )
        )

        // Top highlight on the base
        drawLine(
            brush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.2f to Color.White.copy(alpha = 0.5f),
                0.5f to Color.White.copy(alpha = 0.7f),
                0.8f to Color.White.copy(alpha = 0.5f),
                1.0f to Color.Transparent,
                startX = chassisLeft,
                endX = chassisLeft + chassisWidth
            ),
            start = Offset(chassisLeft + chassisOverhang, baseTopY + 0.5f * pixelScale),
            end = Offset(chassisLeft + chassisWidth - chassisOverhang, baseTopY + 0.5f * pixelScale),
            strokeWidth = 1f * pixelScale
        )

        // ── Front lip / opening notch ──
        val lipWidth = chassisWidth * 0.14f
        val lipHeight = 1.5f * pixelScale
        val lipLeft = chassisLeft + (chassisWidth - lipWidth) / 2
        val lipTop = baseTopY + baseHeight - lipHeight
        drawRoundRect(
            color = Color(0xFF8E8E93),
            topLeft = Offset(lipLeft, lipTop),
            size = Size(lipWidth, lipHeight),
            cornerRadius = CornerRadius(lipHeight / 2)
        )

        // Base edge outline
        drawPath(
            path = basePath,
            color = Color(0xFF8A8A8E),
            style = Stroke(width = 0.5f * pixelScale)
        )

        // ── Bottom shadow (under laptop) ──
        val laptopShadowWidth = chassisWidth * 0.95f
        val laptopShadowHeight = 4f * pixelScale
        drawOval(
            brush = Brush.radialGradient(
                0.0f to Color.Black.copy(alpha = 0.12f),
                1.0f to Color.Transparent,
                center = Offset(chassisLeft + chassisWidth / 2, baseTopY + baseHeight),
                radius = laptopShadowWidth / 2
            ),
            topLeft = Offset(chassisLeft + (chassisWidth - laptopShadowWidth) / 2, baseTopY + baseHeight - laptopShadowHeight / 2),
            size = Size(laptopShadowWidth, laptopShadowHeight)
        )
    }

    private fun DrawScope.drawMonitorStand(
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        frameHeight: Float,
        pixelScale: Float
    ) {
        val neckWidth = frameWidth * 0.08f
        val neckHeight = 12f * pixelScale
        val neckLeft = frameLeft + (frameWidth - neckWidth) / 2
        val neckTop = frameTop + frameHeight

        val baseWidth = frameWidth * 0.35f
        val baseHeight = 3f * pixelScale
        val baseLeft = frameLeft + (frameWidth - baseWidth) / 2
        val baseTop = neckTop + neckHeight

        // ── 1. Floor Shadow (Below the stand base) ──
        // This creates the contact point on the "table" surface.
        val shadowWidth = baseWidth * 1.6f
        val shadowHeight = 8f * pixelScale
        drawOval(
            brush = Brush.radialGradient(
                0.0f to Color.Black.copy(alpha = 0.3f),
                0.6f to Color.Black.copy(alpha = 0.1f),
                1.0f to Color.Transparent,
                center = Offset(baseLeft + baseWidth / 2, baseTop + baseHeight),
                radius = shadowWidth / 2
            ),
            topLeft = Offset(baseLeft + baseWidth / 2 - shadowWidth / 2, baseTop + baseHeight - shadowHeight / 2),
            size = Size(shadowWidth, shadowHeight)
        )

        // ── 2. Ambient Occlusion Shadow (Under the monitor screen) ──
        // Softens the area where the monitor's bulk hangs over the surface.
        drawOval(
            brush = Brush.radialGradient(
                0.0f to Color.Black.copy(alpha = 0.15f),
                1.0f to Color.Transparent,
                center = Offset(frameLeft + frameWidth / 2, neckTop),
                radius = frameWidth * 0.6f
            ),
            topLeft = Offset(frameLeft - frameWidth * 0.1f, neckTop - 4f * pixelScale),
            size = Size(frameWidth * 1.2f, 16f * pixelScale)
        )

        // 3. Neck
        drawRect(
            brush = Brush.horizontalGradient(
                0.0f to Color(0xFFA0A0A5),
                0.5f to Color(0xFFD4D4D8),
                1.0f to Color(0xFFA0A0A5),
                startX = neckLeft,
                endX = neckLeft + neckWidth
            ),
            topLeft = Offset(neckLeft, neckTop),
            size = Size(neckWidth, neckHeight)
        )

        // 4. Base
        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to Color(0xFFD4D4D8),
                1.0f to Color(0xFFA0A0A5),
                startY = baseTop,
                endY = baseTop + baseHeight
            ),
            topLeft = Offset(baseLeft, baseTop),
            size = Size(baseWidth, baseHeight),
            cornerRadius = CornerRadius(baseHeight / 2)
        )
    }

    private fun DrawScope.drawSafariHeader(
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        pixelScale: Float,
        cornerRadiusPx: Float
    ) {
        val headerHeight = 16f * pixelScale
        // Draw header background
        val headerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset(frameLeft, frameTop), Size(frameWidth, headerHeight + cornerRadiusPx)),
                    topLeft = CornerRadius(cornerRadiusPx),
                    topRight = CornerRadius(cornerRadiusPx)
                )
            )
        }
        
        // Use a slight gradient for the Safari header
        drawPath(
            path = headerPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFF6F6F6), Color(0xFFEBEBEB)),
                startY = frameTop,
                endY = frameTop + headerHeight
            )
        )

        // Bottom border of the header
        drawLine(
            color = Color(0xFFD1D1D1),
            start = Offset(frameLeft, frameTop + headerHeight),
            end = Offset(frameLeft + frameWidth, frameTop + headerHeight),
            strokeWidth = 0.5f * pixelScale
        )

        // Window controls (Red, Yellow, Green)
        val btnRadius = 2.2f * pixelScale
        val btnY = frameTop + headerHeight / 2
        val startX = frameLeft + 8f * pixelScale
        val spacing = 6f * pixelScale

        drawCircle(Color(0xFFFF5F56), radius = btnRadius, center = Offset(startX, btnY))
        drawCircle(Color(0xFFFFBD2E), radius = btnRadius, center = Offset(startX + spacing, btnY))
        drawCircle(Color(0xFF27C93F), radius = btnRadius, center = Offset(startX + spacing * 2, btnY))

        // URL Bar
        val urlBarWidth = frameWidth * 0.55f
        val urlBarHeight = 10f * pixelScale
        val urlBarLeft = frameLeft + (frameWidth - urlBarWidth) / 2
        val urlBarTop = frameTop + (headerHeight - urlBarHeight) / 2

        drawRoundRect(
            color = Color.White.copy(alpha = 0.8f),
            topLeft = Offset(urlBarLeft, urlBarTop),
            size = Size(urlBarWidth, urlBarHeight),
            cornerRadius = CornerRadius(3f * pixelScale)
        )
        
        // Subtle border for URL Bar
        drawRoundRect(
            color = Color(0xFFD1D1D1),
            topLeft = Offset(urlBarLeft, urlBarTop),
            size = Size(urlBarWidth, urlBarHeight),
            cornerRadius = CornerRadius(3f * pixelScale),
            style = Stroke(width = 0.3f * pixelScale)
        )

        // Search icon (simplified magnifying glass)
        val iconSize = 2.5f * pixelScale
        val iconX = urlBarLeft + 4f * pixelScale
        val iconY = urlBarTop + urlBarHeight / 2
        drawCircle(
            color = Color(0xFF999999),
            radius = iconSize / 2,
            center = Offset(iconX, iconY),
            style = Stroke(width = 0.5f * pixelScale)
        )
        drawLine(
            color = Color(0xFF999999),
            start = Offset(iconX + iconSize / 2.5f, iconY + iconSize / 2.5f),
            end = Offset(iconX + iconSize / 1.5f, iconY + iconSize / 1.5f),
            strokeWidth = 0.5f * pixelScale
        )
    }

    private fun DrawScope.drawChromeHeader(
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        pixelScale: Float,
        cornerRadiusPx: Float
    ) {
        val tabAreaHeight = 14f * pixelScale
        val navAreaHeight = 16f * pixelScale
        val totalHeaderHeight = tabAreaHeight + navAreaHeight
        
        // 1. Background for the whole header
        val headerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset(frameLeft, frameTop), Size(frameWidth, totalHeaderHeight + cornerRadiusPx)),
                    topLeft = CornerRadius(cornerRadiusPx),
                    topRight = CornerRadius(cornerRadiusPx)
                )
            )
        }
        
        drawPath(
            path = headerPath,
            color = Color(0xFF202124) // Dark Chrome background
        )

        // 2. Active Tab
        val tabWidth = 80f * pixelScale
        val tabHeight = 11f * pixelScale
        val tabLeft = frameLeft + 4f * pixelScale
        val tabTop = frameTop + 3f * pixelScale
        
        // Complex tab shape with rounded bottom "wings"
        val tabPath = Path().apply {
            moveTo(tabLeft - 4f * pixelScale, frameTop + tabAreaHeight)
            quadraticTo(tabLeft, frameTop + tabAreaHeight, tabLeft, frameTop + tabAreaHeight - 4f * pixelScale)
            lineTo(tabLeft, tabTop + 3f * pixelScale)
            quadraticTo(tabLeft, tabTop, tabLeft + 3f * pixelScale, tabTop)
            lineTo(tabLeft + tabWidth - 3f * pixelScale, tabTop)
            quadraticTo(tabLeft + tabWidth, tabTop, tabLeft + tabWidth, tabTop + 3f * pixelScale)
            lineTo(tabLeft + tabWidth, frameTop + tabAreaHeight - 4f * pixelScale)
            quadraticTo(tabLeft + tabWidth, frameTop + tabAreaHeight, tabLeft + tabWidth + 4f * pixelScale, frameTop + tabAreaHeight)
            close()
        }
        drawPath(path = tabPath, color = Color(0xFF35363A))

        // Tab Text "New tab" (Simplified as lines/dots)
        val textY = tabTop + tabHeight / 2
        // Favicon placeholder
        drawCircle(Color.White.copy(0.4f), radius = 1.2f * pixelScale, center = Offset(tabLeft + 6f * pixelScale, textY))
        // Text line
        drawLine(
            color = Color.White.copy(0.8f),
            start = Offset(tabLeft + 10f * pixelScale, textY),
            end = Offset(tabLeft + 35f * pixelScale, textY),
            strokeWidth = 1f * pixelScale
        )
        // Tab close 'x'
        val xSize = 1.5f * pixelScale
        val xCenterX = tabLeft + tabWidth - 6f * pixelScale
        drawLine(Color.White.copy(0.6f), Offset(xCenterX - xSize, textY - xSize), Offset(xCenterX + xSize, textY + xSize), 0.5f * pixelScale)
        drawLine(Color.White.copy(0.6f), Offset(xCenterX + xSize, textY - xSize), Offset(xCenterX - xSize, textY + xSize), 0.5f * pixelScale)

        // New Tab '+' Button
        val plusX = tabLeft + tabWidth + 8f * pixelScale
        val plusY = frameTop + tabAreaHeight / 2 + 1f * pixelScale
        val plusSize = 2f * pixelScale
        drawLine(Color.White.copy(0.7f), Offset(plusX - plusSize, plusY), Offset(plusX + plusSize, plusY), 0.8f * pixelScale)
        drawLine(Color.White.copy(0.7f), Offset(plusX, plusY - plusSize), Offset(plusX, plusY + plusSize), 0.8f * pixelScale)

        // 3. Navigation/URL Bar Area
        drawRect(
            color = Color(0xFF35363A),
            topLeft = Offset(frameLeft, frameTop + tabAreaHeight),
            size = Size(frameWidth, navAreaHeight)
        )

        val navBtnY = frameTop + tabAreaHeight + navAreaHeight / 2
        val navBtnStartX = frameLeft + 10f * pixelScale
        val navBtnSpacing = 12f * pixelScale
        val navIconSize = 2.5f * pixelScale

        // Back Arrow
        drawLine(Color.White.copy(0.7f), Offset(navBtnStartX - navIconSize, navBtnY), Offset(navBtnStartX + navIconSize, navBtnY), 1f * pixelScale)
        drawLine(Color.White.copy(0.7f), Offset(navBtnStartX - navIconSize, navBtnY), Offset(navBtnStartX, navBtnY - navIconSize), 1f * pixelScale)
        drawLine(Color.White.copy(0.7f), Offset(navBtnStartX - navIconSize, navBtnY), Offset(navBtnStartX, navBtnY + navIconSize), 1f * pixelScale)

        // Forward Arrow
        val fwdX = navBtnStartX + navBtnSpacing
        drawLine(Color.White.copy(0.4f), Offset(fwdX - navIconSize, navBtnY), Offset(fwdX + navIconSize, navBtnY), 1f * pixelScale)
        drawLine(Color.White.copy(0.4f), Offset(fwdX + navIconSize, navBtnY), Offset(fwdX, navBtnY - navIconSize), 1f * pixelScale)
        drawLine(Color.White.copy(0.4f), Offset(fwdX + navIconSize, navBtnY), Offset(fwdX, navBtnY + navIconSize), 1f * pixelScale)

        // Refresh Icon
        val refreshX = fwdX + navBtnSpacing
        drawArc(
            color = Color.White.copy(0.7f),
            startAngle = 0f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(refreshX - navIconSize, navBtnY - navIconSize),
            size = Size(navIconSize * 2, navIconSize * 2),
            style = Stroke(1f * pixelScale)
        )
        // Refresh Arrow Head
        val path = Path().apply {
            moveTo(refreshX + navIconSize, navBtnY)
            lineTo(refreshX + navIconSize + 1.5f * pixelScale, navBtnY - 1.5f * pixelScale)
            lineTo(refreshX + navIconSize - 1.5f * pixelScale, navBtnY - 1.5f * pixelScale)
            close()
        }
        drawPath(path, color = Color.White.copy(0.7f))

        // URL Bar
        val urlBarLeft = refreshX + navBtnSpacing + 4f * pixelScale
        val urlBarWidth = frameWidth - (urlBarLeft - frameLeft) - 12f * pixelScale
        val urlBarHeight = 10f * pixelScale
        val urlBarTop = frameTop + tabAreaHeight + (navAreaHeight - urlBarHeight) / 2

        drawRoundRect(
            color = Color(0xFF202124),
            topLeft = Offset(urlBarLeft, urlBarTop),
            size = Size(urlBarWidth, urlBarHeight),
            cornerRadius = CornerRadius(urlBarHeight / 2)
        )

        // Search icon in URL bar
        val searchIconX = urlBarLeft + 4f * pixelScale
        val searchIconY = urlBarTop + urlBarHeight / 2
        val sSize = 1.2f * pixelScale
        drawCircle(Color.White.copy(0.4f), radius = sSize, center = Offset(searchIconX, searchIconY), style = Stroke(0.5f * pixelScale))
        drawLine(Color.White.copy(0.4f), Offset(searchIconX + sSize * 0.7f, searchIconY + sSize * 0.7f), Offset(searchIconX + sSize * 1.5f, searchIconY + sSize * 1.5f), 0.5f * pixelScale)

        // 4. Window Controls (Right side)
        val controlWidth = 14f * pixelScale
        val controlHeight = tabAreaHeight
        val rightEdge = frameLeft + frameWidth

        // Close button (Transparent background now)
        val cx = rightEdge - controlWidth / 2
        val cy = frameTop + controlHeight / 2
        val xs = 2f * pixelScale
        drawLine(Color.White.copy(0.8f), Offset(cx - xs, cy - xs), Offset(cx + xs, cy + xs), 0.8f * pixelScale)
        drawLine(Color.White.copy(0.8f), Offset(cx + xs, cy - xs), Offset(cx - xs, cy + xs), 0.8f * pixelScale)

        // Maximize
        val mx = rightEdge - controlWidth * 2 + controlWidth / 2
        drawRect(
            color = Color.White.copy(0.8f),
            topLeft = Offset(mx - 2f * pixelScale, cy - 2f * pixelScale),
            size = Size(4f * pixelScale, 4f * pixelScale),
            style = Stroke(0.5f * pixelScale)
        )

        // Minimize
        val minx = rightEdge - controlWidth * 3 + controlWidth / 2
        drawLine(
            color = Color.White.copy(0.8f),
            start = Offset(minx - 2f * pixelScale, cy),
            end = Offset(minx + 2f * pixelScale, cy),
            strokeWidth = 0.5f * pixelScale
        )
        drawLine(
            color = Color.White.copy(0.8f),
            start = Offset(minx - 2f * pixelScale, cy),
            end = Offset(minx + 2f * pixelScale, cy),
            strokeWidth = 0.5f * pixelScale
        )
    }

    private fun DrawScope.drawOperaHeader(
        frameLeft: Float,
        frameTop: Float,
        frameWidth: Float,
        frameHeight: Float,
        pixelScale: Float,
        cornerRadiusPx: Float
    ) {
        val sidebarWidth = 14f * pixelScale
        val topBarHeight = 12f * pixelScale
        val addressBarHeight = 14f * pixelScale
        val totalHeaderHeight = topBarHeight + addressBarHeight
        
        val accentColor = Color(0xFFFA1E4E) // Opera GX Red
        val darkBg = Color(0xFF0B0B0E)
        val surfaceColor = Color(0xFF1C1C21)

        // 1. Sidebar Background
        val sidebarPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset(frameLeft, frameTop), Size(sidebarWidth, frameHeight)),
                    topLeft = CornerRadius(cornerRadiusPx),
                    bottomLeft = CornerRadius(cornerRadiusPx)
                )
            )
        }
        drawPath(path = sidebarPath, color = darkBg)
        
        // Sidebar Border (Right)
        drawLine(
            color = Color.White.copy(alpha = 0.05f),
            start = Offset(frameLeft + sidebarWidth, frameTop),
            end = Offset(frameLeft + sidebarWidth, frameTop + frameHeight),
            strokeWidth = 0.5f * pixelScale
        )

        // 2. Top Header Background
        val headerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset(frameLeft, frameTop), Size(frameWidth, totalHeaderHeight)),
                    topLeft = CornerRadius(cornerRadiusPx),
                    topRight = CornerRadius(cornerRadiusPx)
                )
            )
        }
        drawPath(path = headerPath, color = darkBg)

        // 3. Opera "O" Logo (Top Left)
        val logoSize = 6f * pixelScale
        val logoX = frameLeft + sidebarWidth / 2
        val logoY = frameTop + topBarHeight / 2
        drawCircle(
            color = accentColor,
            radius = logoSize / 2,
            center = Offset(logoX, logoY),
            style = Stroke(width = 1.2f * pixelScale)
        )

        // 4. Active Tab
        val tabWidth = 50f * pixelScale
        val tabHeight = 8f * pixelScale
        val tabLeft = frameLeft + sidebarWidth + 4f * pixelScale
        val tabTop = frameTop + (topBarHeight - tabHeight)
        
        drawRoundRect(
            color = accentColor.copy(alpha = 0.8f),
            topLeft = Offset(tabLeft, tabTop),
            size = Size(tabWidth, tabHeight),
            cornerRadius = CornerRadius(2f * pixelScale, 2f * pixelScale)
        )
        // Tab Text indicator
        drawLine(
            color = Color.White,
            start = Offset(tabLeft + 12f * pixelScale, tabTop + tabHeight / 2),
            end = Offset(tabLeft + 35f * pixelScale, tabTop + tabHeight / 2),
            strokeWidth = 0.8f * pixelScale
        )

        // 5. Address Bar Area
        drawRect(
            color = darkBg,
            topLeft = Offset(frameLeft + sidebarWidth, frameTop + topBarHeight),
            size = Size(frameWidth - sidebarWidth, addressBarHeight)
        )

        // Navigation Icons
        val navY = frameTop + topBarHeight + addressBarHeight / 2
        val navStartX = frameLeft + sidebarWidth + 8f * pixelScale
        val navSpacing = 10f * pixelScale
        
        // Back/Forward/Refresh (Simplified)
        repeat(3) { i ->
            drawCircle(
                color = Color.White.copy(alpha = 0.4f),
                radius = 1f * pixelScale,
                center = Offset(navStartX + i * navSpacing, navY)
            )
        }

        // URL Field
        val urlLeft = navStartX + 3 * navSpacing
        val urlWidth = frameWidth - (urlLeft - frameLeft) - 10f * pixelScale
        val urlHeight = 8f * pixelScale
        val urlTop = frameTop + topBarHeight + (addressBarHeight - urlHeight) / 2

        drawRoundRect(
            color = surfaceColor,
            topLeft = Offset(urlLeft, urlTop),
            size = Size(urlWidth, urlHeight),
            cornerRadius = CornerRadius(urlHeight / 2)
        )
        // URL Search Icon
        drawCircle(
            color = Color.White.copy(0.3f),
            radius = 1f * pixelScale,
            center = Offset(urlLeft + 4f * pixelScale, urlTop + urlHeight / 2),
            style = Stroke(0.5f * pixelScale)
        )

        // 6. Sidebar Icons (Opera GX style)
        val iconStartY = frameTop + totalHeaderHeight + 10f * pixelScale
        val iconSpacing = 18f * pixelScale
        val iconSize = 4f * pixelScale
        val iconX = frameLeft + sidebarWidth / 2

        val sidebarIcons = listOf(
            accentColor, // GX Control
            Color.White.copy(0.7f), // Home
            accentColor.copy(0.7f), // Speed Dial
            Color.White.copy(0.5f), // Cleaner
            Color.White.copy(0.5f), // CPU/RAM
            Color.White.copy(0.5f), // Network
            Color.White.copy(0.5f), // Downloads
            Color.White.copy(0.5f), // Extensions
            accentColor.copy(0.6f)  // Player/Twitch
        )

        sidebarIcons.forEachIndexed { index, color ->
            val y = iconStartY + index * iconSpacing
            if (index == 0) {
                // GX Control Icon (Square-ish with dots)
                drawRect(
                    color = color,
                    topLeft = Offset(iconX - iconSize/2, y - iconSize/2),
                    size = Size(iconSize, iconSize),
                    style = Stroke(0.8f * pixelScale)
                )
            } else {
                drawCircle(
                    color = color,
                    radius = iconSize / 2.5f,
                    center = Offset(iconX, y)
                )
            }
        }
        
        // Active Sidebar Indicator (Glow on left)
        drawRect(
            color = accentColor,
            topLeft = Offset(frameLeft, iconStartY - iconSize / 2),
            size = Size(1f * pixelScale, iconSize)
        )
    }

    /**
     * True blur via repeated downscale → upscale (box blur approximation).
     * Works on ALL API levels, on both software and hardware canvases.
     * Increasing passes improves quality; radius controls strength.
     */
    private fun drawTextOverlay(
        drawScope: DrawScope,
        layer: OverlayLayer,
        compLeft: Float,
        compTop: Float,
        compWidth: Float,
        compHeight: Float,
        resolutionScale: Float
    ) {
        with(drawScope) {
            val hText = layer.heading.trim()
            val sText = layer.subheading.trim()

            if (hText.isEmpty() && sText.isEmpty()) return

            val finalTextColor = layer.color

            fun createPaint(fontName: String, size: Float, isBold: Boolean): android.graphics.Paint {
                val style = if (isBold) Typeface.BOLD else Typeface.NORMAL
                val tf = when (fontName) {
                    "POPPINS" -> Typeface.create("sans-serif", style)
                    "INTER" -> Typeface.create("sans-serif-medium", style)
                    "MONTSERRAT" -> Typeface.create("sans-serif-light", style)
                    "BEBAS" -> Typeface.create("sans-serif-black", style)
                    "PACIFICO" -> Typeface.create("cursive", style)
                    "CASUAL" -> Typeface.create("casual", style)
                    "ROBOTO_MONO" -> Typeface.create("monospace", style)
                    "TIMES" -> Typeface.create("serif", style)
                    "OSWALD" -> Typeface.create("sans-serif-condensed", style)
                    else -> Typeface.create("sans-serif", style)
                }
                return android.graphics.Paint().apply {
                    color = finalTextColor
                    typeface = tf
                    textSize = size * resolutionScale * layer.scale
                    isAntiAlias = true
                    alpha = (layer.alpha * 255).toInt()
                    this.textAlign = when (layer.textAlignment) {
                        "LEFT" -> NativePaint.Align.LEFT
                        "RIGHT" -> NativePaint.Align.RIGHT
                        else -> NativePaint.Align.CENTER
                    }
                    if (layer.textShadow) {
                        setShadowLayer(10f * resolutionScale, 2f * resolutionScale, 2f * resolutionScale, Color.Black.copy(alpha = 0.5f).toArgb())
                    }
                }
            }

            val hPaint = createPaint(layer.headingFont, layer.headingSize, layer.headingBold)
            val sPaint = createPaint(layer.subheadingFont, layer.subheadingSize, layer.subheadingBold)

            // Standardized horizontal margin (6% of design space)
            val horizontalMargin = 60f * resolutionScale
            val headingLinesInitial = hText.split("\n")
            val subheadingLinesInitial = sText.split("\n")

            // Calculate max width for background and alignment
            var maxWidth = 0f
            headingLinesInitial.forEach { line -> maxWidth = maxOf(maxWidth, hPaint.measureText(line)) }
            subheadingLinesInitial.forEach { line -> maxWidth = maxOf(maxWidth, sPaint.measureText(line)) }

            val boxCenterX = when (layer.textAlign) {
                "LEFT" -> compLeft + horizontalMargin + (layer.offsetX * resolutionScale) + maxWidth / 2
                "RIGHT" -> compLeft + compWidth - horizontalMargin + (layer.offsetX * resolutionScale) - maxWidth / 2
                else -> compLeft + compWidth / 2 + (layer.offsetX * resolutionScale)
            }

            val hMetrics = hPaint.fontMetrics
            val sMetrics = sPaint.fontMetrics

            val headingLineHeight = hPaint.fontSpacing
            val subheadingLineHeight = sPaint.fontSpacing
            val gap = layer.textGap * resolutionScale * layer.scale

            val headingBlockHeight = if (hText.isNotEmpty()) {
                (headingLinesInitial.size - 1) * headingLineHeight + (hMetrics.descent - hMetrics.ascent)
            } else 0f

            val subheadingBlockHeight = if (sText.isNotEmpty()) {
                (subheadingLinesInitial.size - 1) * subheadingLineHeight + (sMetrics.descent - sMetrics.ascent)
            } else 0f

            val totalTextHeight = headingBlockHeight + (if (hText.isNotEmpty() && sText.isNotEmpty()) gap else 0f) + subheadingBlockHeight

            val blockTop = compTop + compHeight / 2 + (layer.offsetY * resolutionScale) - (totalTextHeight / 2)

            withTransform({
                rotate(degrees = layer.rotation, pivot = Offset(boxCenterX, blockTop + totalTextHeight / 2))
            }) {
                // ── Draw Text Background ──
                if (layer.backgroundStyle != TextBackgroundStyle.NONE.name) {
                    val padding = layer.backgroundPadding * resolutionScale
                    val cornerRadius = layer.backgroundCornerRadius * resolutionScale
                    
                    val bgRect = Rect(offset = Offset(boxCenterX - maxWidth / 2 - padding, blockTop - padding), size = Size(maxWidth + padding * 2, totalTextHeight + padding * 2))

                    val bgColor = Color(layer.backgroundColor).copy(alpha = layer.backgroundAlpha)
                    
                    when (layer.backgroundStyle) {
                        TextBackgroundStyle.FILLED.name -> drawRoundRect(color = bgColor, topLeft = bgRect.topLeft, size = bgRect.size, cornerRadius = CornerRadius(cornerRadius))
                        TextBackgroundStyle.OUTLINED.name -> drawRoundRect(color = bgColor, topLeft = bgRect.topLeft, size = bgRect.size, cornerRadius = CornerRadius(cornerRadius), style = Stroke(width = 2f * resolutionScale))
                        TextBackgroundStyle.GLASS.name -> {
                            val glassColor = Color(layer.backgroundColor)
                            drawRoundRect(brush = Brush.linearGradient(colors = listOf(glassColor.copy(alpha = 0.15f), glassColor.copy(alpha = 0.03f), glassColor.copy(alpha = 0.08f)), start = bgRect.topLeft, end = bgRect.bottomRight), topLeft = bgRect.topLeft, size = bgRect.size, cornerRadius = CornerRadius(cornerRadius))
                            drawRoundRect(brush = Brush.verticalGradient(colors = listOf(glassColor.copy(alpha = 0.1f), Color.Transparent), startY = bgRect.top, endY = bgRect.top + bgRect.height * 0.4f), topLeft = bgRect.topLeft, size = bgRect.size, cornerRadius = CornerRadius(cornerRadius))
                            drawRoundRect(brush = Brush.linearGradient(colors = listOf(glassColor.copy(alpha = 0.5f), glassColor.copy(alpha = 0.1f), glassColor.copy(alpha = 0.3f)), start = bgRect.topLeft, end = bgRect.bottomRight), topLeft = bgRect.topLeft, size = bgRect.size, cornerRadius = CornerRadius(cornerRadius), style = Stroke(width = 1.5f * resolutionScale))
                        }
                    }
                }

                val drawX = when (layer.textAlignment) {
                    "LEFT" -> boxCenterX - maxWidth / 2
                    "RIGHT" -> boxCenterX + maxWidth / 2
                    else -> boxCenterX
                }

                if (hText.isNotEmpty()) {
                    val firstBaseline = blockTop - hMetrics.ascent
                    headingLinesInitial.forEachIndexed { index, line ->
                        drawContext.canvas.nativeCanvas.drawText(line, drawX, firstBaseline + (index * headingLineHeight), hPaint)
                    }
                }

                if (sText.isNotEmpty()) {
                    val subBlockTop = if (hText.isNotEmpty()) blockTop + headingBlockHeight + gap else blockTop
                    val firstSubBaseline = subBlockTop - sMetrics.ascent
                    subheadingLinesInitial.forEachIndexed { index, line ->
                        drawContext.canvas.nativeCanvas.drawText(line, drawX, firstSubBaseline + (index * subheadingLineHeight), sPaint)
                    }
                }
            }
        }
    }

    private fun drawDecorationOverlay(
        drawScope: DrawScope,
        layer: OverlayLayer,
        compLeft: Float,
        compTop: Float,
        compWidth: Float,
        compHeight: Float,
        resolutionScale: Float,
        overlayImageBitmaps: Map<String, ImageBitmap>,
        context: Context? = null
    ) {
        with(drawScope) {
            val centerX = compLeft + compWidth / 2 + (layer.offsetX * resolutionScale)
            val centerY = compTop + compHeight / 2 + (layer.offsetY * resolutionScale)
            val size = 150f * resolutionScale * layer.scale
            
            withTransform({
                rotate(degrees = layer.rotation, pivot = Offset(centerX, centerY))
            }) {
                when (layer.type) {
                    OverlayType.IMAGE -> drawImageOverlay(this, layer, centerX, centerY, size, overlayImageBitmaps)
                    OverlayType.SHAPE -> drawShape(this, layer, centerX, centerY, size, resolutionScale)
                    OverlayType.ARROW -> drawArrow(this, layer, centerX, centerY, size, resolutionScale)
                    OverlayType.BUBBLE -> drawBubble(this, layer, centerX, centerY, size, resolutionScale)
                    OverlayType.STICKER -> drawSticker(this, layer, centerX, centerY, size, resolutionScale, context)
                    else -> {}
                }
            }
        }
    }

    private fun drawImageOverlay(
        drawScope: DrawScope,
        layer: OverlayLayer,
        centerX: Float,
        centerY: Float,
        size: Float,
        overlayImageBitmaps: Map<String, ImageBitmap>
    ) {
        val bitmap = layer.imageUri?.let(overlayImageBitmaps::get) ?: return
        val ratio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val drawWidth: Float
        val drawHeight: Float
        if (ratio >= 1f) {
            drawWidth = size
            drawHeight = size / ratio
        } else {
            drawWidth = size * ratio
            drawHeight = size
        }
        with(drawScope) {
            drawImage(
                image = bitmap,
                dstOffset = IntOffset((centerX - drawWidth / 2).toInt(), (centerY - drawHeight / 2).toInt()),
                dstSize = IntSize(drawWidth.toInt(), drawHeight.toInt()),
                alpha = layer.alpha,
                blendMode = BlendMode.SrcOver
            )
        }
    }

    private val stickerCache = mutableMapOf<String, Drawable>()

    suspend fun preloadStickers(context: Context, layers: List<OverlayLayer>) {
        val imageLoader = ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
            
        layers.filter { it.type == OverlayType.STICKER && it.stickerResName != null }.forEach { layer ->
            val resId = context.resources.getIdentifier(
                layer.stickerResName!!.replace("-", "_"),
                "raw",
                context.packageName
            )
            if (resId != 0) {
                val cacheKey = "${layer.stickerResName}_$resId"
                if (!stickerCache.containsKey(cacheKey)) {
                    val request = ImageRequest.Builder(context)
                        .data(resId)
                        .build()
                    val result = imageLoader.execute(request)
                    if (result is SuccessResult) {
                        stickerCache[cacheKey] = result.drawable
                    }
                }
            }
        }
    }

    private fun drawSticker(
        drawScope: DrawScope,
        layer: OverlayLayer,
        centerX: Float,
        centerY: Float,
        size: Float,
        resolutionScale: Float,
        context: Context?
    ) {
        if (context == null || layer.stickerResName == null) return
        
        val resId = context.resources.getIdentifier(
            layer.stickerResName.replace("-", "_"),
            "raw",
            context.packageName
        )
        if (resId == 0) return

        val cacheKey = "${layer.stickerResName}_$resId"
        var drawable = stickerCache[cacheKey]

        if (drawable == null) {
            // Load SVG using Coil
            val imageLoader = ImageLoader.Builder(context)
                .components { add(SvgDecoder.Factory()) }
                .build()
            
            // This is a synchronous-ish way to try to get it if it's already cached or fast to load
            // But usually we'd want to pre-load.
            // For now, let's use a simpler approach if possible.
            // Since we can't easily block here, we'll just start the load.
            val request = ImageRequest.Builder(context)
                .data(resId)
                .target { result ->
                    stickerCache[cacheKey] = result
                }
                .build()
            imageLoader.enqueue(request)
            return
        }
        
        val intrinsicRatio = if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()
        } else 1f
        
        val drawWidth: Float
        val drawHeight: Float
        
        if (intrinsicRatio > 1) {
            drawWidth = size
            drawHeight = size / intrinsicRatio
        } else {
            drawHeight = size
            drawWidth = size * intrinsicRatio
        }

        val left = (centerX - drawWidth / 2).toInt()
        val top = (centerY - drawHeight / 2).toInt()
        val right = (centerX + drawWidth / 2).toInt()
        val bottom = (centerY + drawHeight / 2).toInt()

        drawable.setBounds(left, top, right, bottom)
        drawable.alpha = (layer.alpha * 255).toInt()
        
        drawScope.drawIntoCanvas { canvas ->
            drawable?.draw(canvas.nativeCanvas)
        }
    }

    private fun drawShape(drawScope: DrawScope, layer: OverlayLayer, cx: Float, cy: Float, size: Float, resScale: Float) {
        val color = Color(layer.color).copy(alpha = layer.alpha)
        
        val shapePath = when (layer.shape) {
            DecorationShape.CIRCLE -> {
                val rect = Rect(Offset(cx - size / 2, cy - size / 2), Size(size, size))
                Path().apply { addOval(rect) }
            }
            DecorationShape.SQUARE -> {
                val rect = Rect(Offset(cx - size / 2, cy - size / 2), Size(size, size))
                Path().apply { addRoundRect(RoundRect(rect, CornerRadius(layer.cornerRadius * resScale))) }
            }
            DecorationShape.RECTANGLE -> {
                val w = size * 1.3f
                val h = size * 0.8f
                val rect = Rect(Offset(cx - w / 2, cy - h / 2), Size(w, h))
                Path().apply { addRoundRect(RoundRect(rect, CornerRadius(layer.cornerRadius * resScale))) }
            }
            DecorationShape.HEART -> createHeartPath(cx, cy, size)
            else -> {
                val poly = when (layer.shape) {
                    DecorationShape.TRIANGLE -> RoundedPolygon(numVertices = 3, centerX = cx, centerY = cy, radius = size / 2, rounding = CornerRounding(layer.cornerRadius * resScale))
                    DecorationShape.STAR -> RoundedPolygon.star(numVerticesPerRadius = 5, centerX = cx, centerY = cy, radius = size / 2, innerRadius = size / 4, rounding = CornerRounding(layer.cornerRadius * resScale))
                    DecorationShape.PENTAGON -> RoundedPolygon(numVertices = 5, centerX = cx, centerY = cy, radius = size / 2, rounding = CornerRounding(layer.cornerRadius * resScale))
                    DecorationShape.HEXAGON -> RoundedPolygon(numVertices = 6, centerX = cx, centerY = cy, radius = size / 2, rounding = CornerRounding(layer.cornerRadius * resScale))
                    else -> RoundedPolygon.circle(centerX = cx, centerY = cy, radius = size / 2)
                }
                poly.toPath().asComposePath()
            }
        }

        drawScope.withTransform({
            // Any specific global transforms
        }) {
            if (layer.thickness >= 50f) {
                drawPath(path = shapePath, color = color, style = Fill)
            } else {
                clipPath(shapePath) {
                    drawPath(path = shapePath, color = color, style = Stroke(width = layer.thickness * 2 * resScale))
                }
            }
        }
    }

    private fun drawArrow(drawScope: DrawScope, layer: OverlayLayer, cx: Float, cy: Float, size: Float, resScale: Float) {
        val color = Color(layer.color).copy(alpha = layer.alpha)
        val thicknessVal = layer.thickness
        val strokeWidth = thicknessVal * resScale
        val headSize = (layer.arrowHeadSize + thicknessVal * 0.5f) * resScale
        
        val startX = cx - size / 2
        val endX = cx + size / 2
        
        val path = Path().apply {
            moveTo(startX, cy)
            if (layer.curvature != 0f) {
                quadraticTo(cx, cy - (layer.curvature * resScale), endX, cy)
            } else {
                lineTo(endX, cy)
            }
        }
        
        drawScope.drawPath(path = path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
        
        // Arrow head — compute tip direction from curvature
        val dy = if (layer.curvature != 0f) {
            // Tangent at end of quadratic bezier (t=1) is 2 * (P2 - P1)
            // P1.y = cy - curvature, P2.y = cy. So P2.y - P1.y = curvature.
            layer.curvature * resScale
        } else 0f
        val tipAngle = kotlin.math.atan2(dy, endX - cx)
        
        val headPath = Path().apply {
            val angle = tipAngle.toFloat()
            moveTo(
                endX - headSize * kotlin.math.cos(angle - 0.6f),
                cy - headSize * kotlin.math.sin(angle - 0.6f)
            )
            lineTo(endX, cy)
            lineTo(
                endX - headSize * kotlin.math.cos(angle + 0.6f),
                cy - headSize * kotlin.math.sin(angle + 0.6f)
            )
        }
        
        if (thicknessVal >= 25f) {
            // For thick arrows, fill the head
            headPath.close()
            drawScope.drawPath(path = headPath, color = color, style = Fill)
        } else {
            drawScope.drawPath(path = headPath, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    private fun drawBubble(drawScope: DrawScope, layer: OverlayLayer, cx: Float, cy: Float, size: Float, resScale: Float) {
        val color = Color(layer.color).copy(alpha = layer.alpha)
        val rect = Rect(Offset(cx - size / 2, cy - size / 2), Size(size, size * 0.7f))
        val shapePath = Path().apply {
            val corner = layer.cornerRadius * resScale
            addRoundRect(RoundRect(rect, CornerRadius(corner)))
            // Tail
            val tailW = 12f * resScale
            val tailH = 18f * resScale
            moveTo(cx - tailW, rect.bottom)
            lineTo(cx - tailW * 0.5f, rect.bottom + tailH)
            lineTo(cx + tailW * 0.5f, rect.bottom)
            close()
        }

        if (layer.thickness >= 50f) {
            drawScope.drawPath(path = shapePath, color = color, style = Fill)
        } else {
            drawScope.clipPath(shapePath) {
                drawPath(path = shapePath, color = color, style = Stroke(width = layer.thickness * 2 * resScale))
            }
        }
    }

    private fun createHeartPath(cx: Float, cy: Float, size: Float): Path {
        val s = size / 16f
        return Path().apply {
            moveTo(cx - 6.757f * s, cy + 0.243f * s)
            lineTo(cx, cy + 7f * s)
            lineTo(cx + 6.757f * s, cy + 0.243f * s)
            cubicTo(
                cx + 7.553f * s, cy - 0.553f * s,
                cx + 8f * s, cy - 1.632f * s,
                cx + 8f * s, cy - 2.757f * s
            )
            lineTo(cx + 8f * s, cy - 2.948f * s)
            cubicTo(
                cx + 8f * s, cy - 5.186f * s,
                cx + 6.186f * s, cy - 7f * s,
                cx + 3.948f * s, cy - 7f * s
            )
            cubicTo(
                cx + 2.717f * s, cy - 7f * s,
                cx + 1.552f * s, cy - 6.440f * s,
                cx + 0.783f * s, cy - 5.479f * s
            )
            lineTo(cx, cy - 4.5f * s)
            lineTo(cx - 0.783f * s, cy - 5.479f * s)
            cubicTo(
                cx - 1.552f * s, cy - 6.440f * s,
                cx - 2.717f * s, cy - 7f * s,
                cx - 3.948f * s, cy - 7f * s
            )
            cubicTo(
                cx - 6.186f * s, cy - 7f * s,
                cx - 8f * s, cy - 5.186f * s,
                cx - 8f * s, cy - 2.948f * s
            )
            lineTo(cx - 8f * s, cy - 2.757f * s)
            cubicTo(
                cx - 8f * s, cy - 1.632f * s,
                cx - 7.553f * s, cy - 0.553f * s,
                cx - 6.757f * s, cy + 0.243f * s
            )
            close()
        }
    }

    private fun DrawScope.drawBackgroundPattern(
        pattern: com.example.skreenup.ui.models.BackgroundPattern,
        color: Color,
        alpha: Float,
        scale: Float,
        compRect: Rect,
        resScale: Float
    ) {
        val patternAlphaColor = color.copy(alpha = alpha)
        val density = resScale * 50f * scale

        when (pattern) {
            com.example.skreenup.ui.models.BackgroundPattern.DOTS -> {
                val radius = 2f * resScale
                var x = compRect.left + density / 2
                while (x < compRect.right) {
                    var y = compRect.top + density / 2
                    while (y < compRect.bottom) {
                        drawCircle(patternAlphaColor, radius, Offset(x, y))
                        y += density
                    }
                    x += density
                }
            }
            com.example.skreenup.ui.models.BackgroundPattern.GRID -> {
                val strokeWidth = 1f * resScale
                var x = compRect.left + density
                while (x < compRect.right) {
                    drawLine(patternAlphaColor, Offset(x, compRect.top), Offset(x, compRect.bottom), strokeWidth)
                    x += density
                }
                var y = compRect.top + density
                while (y < compRect.bottom) {
                    drawLine(patternAlphaColor, Offset(compRect.left, y), Offset(compRect.right, y), strokeWidth)
                    y += density
                }
            }
            com.example.skreenup.ui.models.BackgroundPattern.WAVY -> {
                val strokeWidth = 2f * resScale
                val waveHeight = density / 2
                val waveLength = density * 2
                var y = compRect.top + density
                while (y < compRect.bottom + density) {
                    val path = Path()
                    path.moveTo(compRect.left, y)
                    var x = compRect.left
                    while (x < compRect.right + waveLength) {
                        path.relativeQuadraticTo(waveLength / 4, -waveHeight, waveLength / 2, 0f)
                        path.relativeQuadraticTo(waveLength / 4, waveHeight, waveLength / 2, 0f)
                        x += waveLength
                    }
                    drawPath(path, patternAlphaColor, style = Stroke(strokeWidth))
                    y += density
                }
            }
            com.example.skreenup.ui.models.BackgroundPattern.STRIPES -> {
                val strokeWidth = density / 2
                var x = compRect.left - compRect.height
                while (x < compRect.right) {
                    drawLine(patternAlphaColor, Offset(x, compRect.top), Offset(x + compRect.height, compRect.bottom), strokeWidth)
                    x += density * 2
                }
            }
            com.example.skreenup.ui.models.BackgroundPattern.CHECKERED -> {
                val squareSize = density
                var x = compRect.left
                var row = 0
                while (x < compRect.right) {
                    var y = compRect.top
                    var col = 0
                    while (y < compRect.bottom) {
                        if ((row + col) % 2 == 0) {
                            val w = if (x + squareSize > compRect.right) compRect.right - x else squareSize
                            val h = if (y + squareSize > compRect.bottom) compRect.bottom - y else squareSize
                            drawRect(patternAlphaColor, Offset(x, y), Size(w, h))
                        }
                        y += squareSize
                        col++
                    }
                    x += squareSize
                    row++
                }
            }
            com.example.skreenup.ui.models.BackgroundPattern.NOISE -> {
                val random = java.util.Random(42)
                repeat(2000) {
                    val x = compRect.left + random.nextFloat() * compRect.width
                    val y = compRect.top + random.nextFloat() * compRect.height
                    val r = (0.5f + random.nextFloat() * 1.5f) * resScale
                    drawCircle(patternAlphaColor, r, Offset(x, y))
                }
            }
            else -> {}
        }
    }

    private fun applyBlurToBitmap(source: android.graphics.Bitmap, blurRadius: Float): android.graphics.Bitmap? {
        if (blurRadius <= 0f) return source
        return try {
            // Use multiple small downscale steps instead of one big jump.
            // Each step is only 0.7x the previous, which keeps bilinear filtering smooth.
            // More passes = more blur, no pixelation.
            val passes = (1 + (blurRadius / 100f) * 5f).toInt().coerceIn(1, 6)
            val stepScale = 0.7f

            var current = source
            val intermediates = mutableListOf<android.graphics.Bitmap>()

            repeat(passes) {
                val w = (current.width * stepScale).toInt().coerceAtLeast(1)
                val h = (current.height * stepScale).toInt().coerceAtLeast(1)
                val down = android.graphics.Bitmap.createScaledBitmap(current, w, h, true)
                if (current !== source) intermediates.add(current)
                current = down
            }

            // Upscale back to original in one smooth step
            val result = android.graphics.Bitmap.createScaledBitmap(current, source.width, source.height, true)
            intermediates.forEach { it.recycle() }
            current.recycle()
            result
        } catch (e: Exception) {
            source
        }
    }
}

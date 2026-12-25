package com.example.skreenup

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import eltos.simpledialogfragment.SimpleDialog
import eltos.simpledialogfragment.color.SimpleColorDialog
import eltos.simpledialogfragment.color.SimpleColorWheelDialog
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.skreenup.data.AppTheme
import com.example.skreenup.data.PRESET_TEMPLATES
import com.example.skreenup.navigation.*
import com.example.skreenup.ui.components.DeviceFrame
import com.example.skreenup.ui.components.MockupRenderer.drawMockup
import com.example.skreenup.ui.components.UpdateDialog
import com.example.skreenup.ui.models.BackgroundType
import com.example.skreenup.ui.models.CompositionAspectRatio
import com.example.skreenup.ui.models.DeviceModel
import com.example.skreenup.ui.models.DeviceModels
import com.example.skreenup.ui.models.DeviceLayer
import com.example.skreenup.ui.screens.*
import com.example.skreenup.ui.screens.tabs.AdjustTabScreen
import com.example.skreenup.ui.screens.tabs.BackgroundTabScreen
import com.example.skreenup.ui.screens.tabs.FrameTabScreen
import com.example.skreenup.ui.screens.tabs.OverlaysTabScreen
import com.example.skreenup.ui.theme.SkreenupTheme
import com.example.skreenup.update.GitHubRelease
import com.example.skreenup.update.UpdateChecker
import com.example.skreenup.update.isNewerVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.ClipboardManager
import android.content.ClipData
import androidx.core.content.FileProvider
import androidx.appcompat.app.AppCompatDelegate
import com.example.skreenup.data.ExportAction
import com.example.skreenup.ui.components.ColorPickerBus
import com.example.skreenup.ui.models.OverlayLayer
import com.example.skreenup.ui.models.OverlayType
import coil.ImageLoader
import coil.decode.SvgDecoder
import sh.calvin.reorderable.*
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

class MainActivity : AppCompatActivity(), SimpleDialog.OnDialogResultListener {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Initialize Coil with SVG support
        val imageLoader = ImageLoader.Builder(this)
            .components {
                add(SvgDecoder.Factory())
            }
            .build()
        coil.Coil.setImageLoader(imageLoader)

        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsViewModel = viewModel()
            val theme by settingsViewModel.theme.collectAsState()
            
            val isDarkTheme = when (theme) {
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
                AppTheme.SYSTEM -> isSystemInDarkTheme()
            }

            // Sync AppCompat theme with Compose theme
            LaunchedEffect(theme) {
                val mode = when (theme) {
                    AppTheme.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    AppTheme.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                    AppTheme.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                if (AppCompatDelegate.getDefaultNightMode() != mode) {
                    AppCompatDelegate.setDefaultNightMode(mode)
                }
            }

            SkreenupTheme(darkTheme = isDarkTheme) {
                SkreenupApp()
            }
        }
    }

    override fun onResult(tag: String, result: Int, data: Bundle): Boolean {
        if (result == SimpleDialog.OnDialogResultListener.BUTTON_POSITIVE) {
            val color = if (data.containsKey(SimpleColorWheelDialog.COLOR)) {
                data.getInt(SimpleColorWheelDialog.COLOR)
            } else {
                data.getInt(SimpleColorDialog.COLOR)
            }
            lifecycleScope.launch {
                ColorPickerBus.emit(tag, color)
            }
        }
        return true
    }
}

@Composable
fun SkreenupApp() {
    val context = LocalContext.current
    var showUpdateDialog by remember { mutableStateOf<GitHubRelease?>(null) }
    
    // Generate previews for preset templates if they don't exist
    // V11 forces regeneration with fixed image loading and alignment
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            PRESET_TEMPLATES.forEach { template ->
                val file = File(context.filesDir, "preset_v11_${template.id}.png")
                if (!file.exists()) {
                    val device = DeviceModels.find { it.name == template.config.selectedDeviceName } ?: DeviceModels.first()
                    
                    // Load background image with specific size to speed up rendering
                    val bgImage = template.config.backgroundImageUri?.let { uri ->
                        if (uri.startsWith("http")) {
                            ImageLoaderHelper.loadBitmapFromUrl(context, uri)
                        } else {
                            ImageLoaderHelper.loadBitmapFromUri(context, Uri.parse(uri))
                        }
                    }?.asImageBitmap()

                    val bitmap = captureToBitmap(
                        context = context,
                        density = Density(context),
                        screenshot = null,
                        deviceModel = device,
                        backgroundType = BackgroundType.valueOf(template.config.backgroundType),
                        backgroundColor = Color(template.config.backgroundColor),
                        gradientColors = template.config.gradientColors.map { Color(it) },
                        backgroundImage = bgImage,
                        backgroundImageOffsetX = template.config.backgroundImageOffsetX,
                        backgroundImageOffsetY = template.config.backgroundImageOffsetY,
                        backgroundImageScale = template.config.backgroundImageScale,
                        backgroundImageBlur = template.config.backgroundImageBlur,
                        scale = template.config.scale,
                        imageScale = template.config.imageScale,
                        frameOffsetX = template.config.frameOffsetX,
                        frameOffsetY = template.config.frameOffsetY,
                        screenshotOffsetX = template.config.screenshotOffsetX,
                        screenshotOffsetY = template.config.screenshotOffsetY,
                        aspectRatio = CompositionAspectRatio.valueOf(template.config.aspectRatio),
                        rotationDegrees = template.config.rotation,
                        screenshotRotation = template.config.screenshotRotation,
                        screenBackgroundColor = Color(template.config.screenBackgroundColor),
                        textLayers = template.config.textLayers.ifEmpty {
                            listOf(
                                OverlayLayer(
                                    heading = template.config.heading,
                                    subheading = template.config.subheading,
                                    headingFont = template.config.headingFont,
                                    subheadingFont = template.config.subheadingFont,
                                    headingSize = template.config.headingSize,
                                    subheadingSize = template.config.subheadingSize,
                                    textGap = template.config.textGap,
                                    offsetX = template.config.textOffsetX,
                                    offsetY = template.config.textOffsetY,
                                    color = if (template.config.textColor == -1) Color.White.toArgb() else template.config.textColor,
                                    textAlign = template.config.textAlign,
                                    headingBold = template.config.headingBold,
                                    subheadingBold = template.config.subheadingBold,
                                    textShadow = template.config.textShadow,
                                    zIndex = template.config.textZIndex
                                )
                            )
                        },
                        showReflection = template.config.showReflection,
                        shadowIntensity = template.config.shadowIntensity,
                        shadowSoftness = template.config.shadowSoftness,
                        showWatermark = template.config.showWatermark,
                        watermarkText = template.config.watermarkText,
                        ignoreScreenshot = true
                    )
                    file.outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 85, it)
                    }
                }
            }
        }
    }
    
    LaunchedEffect(Unit) {
        val checker = UpdateChecker()
        val latestRelease = withContext(Dispatchers.IO) {
            checker.checkForUpdate()
        }
        
        latestRelease?.let { release ->
            val currentVersion = context.packageManager
                .getPackageInfo(context.packageName, 0).versionName
                ?: return@let
            
            if (isNewerVersion(release.tag_name, currentVersion)) {
                showUpdateDialog = release
            }
        }
    }

    if (showUpdateDialog != null) {
        UpdateDialog(
            release = showUpdateDialog!!,
            onDismiss = { showUpdateDialog = null },
            onUpdate = { url ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                context.startActivity(intent)
                showUpdateDialog = null
            }
        )
    }

    // Check if we should start with a preset directly
    val startWithPreset = remember { 
        val intent = (context as? ComponentActivity)?.intent
        intent?.getBooleanExtra("START_WITH_PRESET", false) ?: false
    }

    val settingsViewModel: SettingsViewModel = viewModel()
    val continueLastProject by settingsViewModel.continueLastProject.collectAsState()
    val settingsManager = com.example.skreenup.data.SettingsManager.getInstance(context)
    val isFirstLaunch = remember { settingsManager.isFirstLaunch() }
    val hasLastProject = remember { settingsManager.getLastEditorConfig() != null }
    val lastScreen = remember { settingsManager.getLastVisitedScreen() }

    val mainBackStack: NavBackStack<NavKey> = rememberNavBackStack(if (isFirstLaunch) Onboarding else Home)
    val mainBackStackList: MutableList<NavKey> = mainBackStack

    LaunchedEffect(Unit) {
        if (isFirstLaunch) return@LaunchedEffect
        if (startWithPreset) {
            mainBackStackList.add(Editor())
        } else if (continueLastProject && hasLastProject && lastScreen == "Editor") {
            mainBackStackList.add(Editor(isLastProject = true))
        }
    }

    // Save current screen to settings
    LaunchedEffect(mainBackStackList.lastOrNull()) {
        val currentKey = mainBackStackList.lastOrNull()
        if (currentKey != null) {
            val screenName = when (currentKey) {
                is Editor -> "Editor"
                is Home, is Settings, is About, is com.example.skreenup.navigation.Presets, 
                is com.example.skreenup.navigation.History, is com.example.skreenup.navigation.YourTemplates -> "Other"
                else -> null
            }
            screenName?.let { settingsManager.setLastVisitedScreen(it) }
        }
    }

    NavDisplay(
        backStack = mainBackStack,
        onBack = { 
            if (mainBackStackList.size > 1) {
                mainBackStackList.removeAt(mainBackStackList.size - 1)
            }
        },
        transitionSpec = {
            (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it } + fadeOut())
        },
        popTransitionSpec = {
            (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
        },
        predictivePopTransitionSpec = {
            (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
        },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = entryProvider {
            entry<Onboarding> {
                OnboardingScreen(
                    onFinished = {
                        settingsManager.setFirstLaunchCompleted()
                        mainBackStackList.clear()
                        mainBackStackList.add(Home)
                    }
                )
            }
            entry<Home> {
                HomeScreen(
                    onNavigateToEditor = { presetId, projectId, staticTemplateId -> 
                        mainBackStackList.add(Editor(presetId = presetId, projectId = projectId, staticTemplateId = staticTemplateId))
                    },
                    onNavigateToPresets = { /* mainBackStackList.add(Presets) */ },
                    onNavigateToYourTemplates = { /* mainBackStackList.add(YourTemplates) */ },
                    onNavigateToHistory = { /* mainBackStackList.add(History) */ },
                    onNavigateToSettings = { mainBackStackList.add(Settings) }
                )
            }
            entry<Settings> {
                SettingsScreen(
                    onNavigateToAbout = { mainBackStackList.add(About) },
                    onBack = { 
                        if (mainBackStackList.size > 1) {
                            mainBackStackList.removeAt(mainBackStackList.size - 1)
                        }
                    }
                )
            }
            entry<Presets> {
                // TODO: Implement PresetsScreen
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Presets Screen (Coming Soon)")
                }
            }
            entry<History> {
                // TODO: Implement HistoryScreen
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("History Screen (Coming Soon)")
                }
            }
            entry<YourTemplates> {
                // TODO: Implement YourTemplatesScreen
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Your Templates Screen (Coming Soon)")
                }
            }
            entry<Editor> { key ->
                EditorScreen(
                    onNavigateToAbout = { mainBackStackList.add(About) },
                    onBack = {
                        if (mainBackStackList.size > 1) {
                            mainBackStackList.removeAt(mainBackStackList.size - 1)
                        }
                    },
                    presetId = key.presetId,
                    projectId = key.projectId,
                    staticTemplateId = key.staticTemplateId,
                    isLastProject = key.isLastProject
                )
            }
            entry<About> {
                AboutScreen(
                    onBack = { 
                        if (mainBackStackList.size > 1) {
                            mainBackStackList.removeAt(mainBackStackList.size - 1)
                        }
                    }
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    onNavigateToAbout: () -> Unit,
    onBack: () -> Unit,
    presetId: Long? = null,
    projectId: Long? = null,
    staticTemplateId: String? = null,
    isLastProject: Boolean = false,
    editorViewModel: EditorViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel()
) {
    val tabBackStack: NavBackStack<NavKey> = rememberNavBackStack(FrameTab as NavKey)
    val tabBackStackList: MutableList<NavKey> = tabBackStack
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val defaultExportAction by settingsViewModel.defaultExportAction.collectAsState()
    var showExportDialog by remember { mutableStateOf(false) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf("") }
    
    LaunchedEffect(presetId, projectId, staticTemplateId, isLastProject) {
        if (isLastProject) {
            editorViewModel.loadLastProject()
        } else if (presetId != null) {
            editorViewModel.loadPreset(presetId)
        } else if (projectId != null) {
            editorViewModel.loadProject(projectId)
        } else if (staticTemplateId != null) {
            editorViewModel.loadStaticTemplate(staticTemplateId)
        } else {
            editorViewModel.clearInitialConfig()
            editorViewModel.resetAll()
        }
    }
    val isKeyboardVisible = WindowInsets.isImeVisible
    val previewWeight = if (isKeyboardVisible) 0.5f else 1f

    val deviceLayers by editorViewModel.deviceLayers.collectAsState()
    val selectedDeviceId by editorViewModel.selectedDeviceId.collectAsState()
    val deviceBitmaps by editorViewModel.deviceBitmaps.collectAsState()
    var pickingForDeviceId by remember { mutableStateOf<String?>(null) }

    val selectedDevice by editorViewModel.selectedDevice.collectAsState()
    val screenshots by editorViewModel.screenshots.collectAsState()
    val currentIndex by editorViewModel.currentIndex.collectAsState()
    val backgroundType by editorViewModel.backgroundType.collectAsState()
    val backgroundColor by editorViewModel.backgroundColor.collectAsState()
    val gradientColors by editorViewModel.gradientColors.collectAsState()
    val backgroundImage by editorViewModel.backgroundImage.collectAsState()
    val backgroundImageOffsetX by editorViewModel.backgroundImageOffsetX.collectAsState()
    val backgroundImageOffsetY by editorViewModel.backgroundImageOffsetY.collectAsState()
    val backgroundImageScale by editorViewModel.backgroundImageScale.collectAsState()
    val backgroundImageBlur by editorViewModel.backgroundImageBlur.collectAsState()
    
    val backgroundPattern by editorViewModel.backgroundPattern.collectAsState()
    val patternColor by editorViewModel.patternColor.collectAsState()
    val patternAlpha by editorViewModel.patternAlpha.collectAsState()
    val patternScale by editorViewModel.patternScale.collectAsState()

    val screenBackgroundColor by editorViewModel.screenBackgroundColor.collectAsState()
    val scale by editorViewModel.scale.collectAsState()
    val imageScale by editorViewModel.imageScale.collectAsState()
    val aspectRatio by editorViewModel.aspectRatio.collectAsState()
    
    val frameOffsetX by editorViewModel.frameOffsetX.collectAsState()
    val frameOffsetY by editorViewModel.frameOffsetY.collectAsState()
    val screenshotOffsetX by editorViewModel.screenshotOffsetX.collectAsState()
    val screenshotOffsetY by editorViewModel.screenshotOffsetY.collectAsState()
    val screenshotRotation by editorViewModel.screenshotRotation.collectAsState()
    val rotation by editorViewModel.rotation.collectAsState()

    val overlayLayers by editorViewModel.overlayLayers.collectAsState()
    val overlayImageBitmaps by editorViewModel.overlayImageBitmaps.collectAsState()
    val selectedOverlayId by editorViewModel.selectedOverlayId.collectAsState()
    
    val showReflection by editorViewModel.showReflection.collectAsState()
    val showWatermark by editorViewModel.showWatermark.collectAsState()
    val watermarkText by editorViewModel.watermarkText.collectAsState()
    val customWidth by editorViewModel.customAspectRatioWidth.collectAsState()
    val customHeight by editorViewModel.customAspectRatioHeight.collectAsState()

    // Save state whenever any of these change
    LaunchedEffect(
        deviceLayers, selectedDevice, screenshots, backgroundType, backgroundColor, gradientColors,
        backgroundImage, backgroundImageOffsetX, backgroundImageOffsetY, backgroundImageScale, backgroundImageBlur,
        backgroundPattern, patternColor, patternAlpha, patternScale,
        screenBackgroundColor, scale, imageScale, aspectRatio, frameOffsetX, frameOffsetY,
        screenshotOffsetX, screenshotOffsetY, screenshotRotation, rotation,
        overlayLayers, overlayImageBitmaps, showReflection, showWatermark, watermarkText,
        customWidth, customHeight
    ) {
        editorViewModel.saveStateToPrefs()
    }

    val bitmapsToExport: suspend (Boolean) -> List<Bitmap> = { ignoreScreenshot: Boolean ->
        if (deviceLayers.size > 1) {
            // Multiple devices on canvas -> Export exactly 1 image representing the full canvas
            listOf(
                captureToBitmap(
                    context = context,
                    density = Density(context),
                    screenshot = screenshots.getOrNull(currentIndex),
                    deviceModel = selectedDevice,
                    backgroundType = backgroundType,
                    backgroundColor = backgroundColor,
                    gradientColors = gradientColors,
                    backgroundImage = backgroundImage,
                    backgroundImageOffsetX = backgroundImageOffsetX,
                    backgroundImageOffsetY = backgroundImageOffsetY,
                    backgroundImageScale = backgroundImageScale,
                    backgroundImageBlur = backgroundImageBlur,
                    backgroundPattern = backgroundPattern,
                    patternColor = patternColor,
                    patternAlpha = patternAlpha,
                    patternScale = patternScale,
                    scale = scale,
                    imageScale = imageScale,
                    frameOffsetX = frameOffsetX,
                    frameOffsetY = frameOffsetY,
                    screenshotOffsetX = screenshotOffsetX,
                    screenshotOffsetY = screenshotOffsetY,
                    aspectRatio = aspectRatio,
                    customAspectRatioWidth = editorViewModel.customAspectRatioWidth.value,
                    customAspectRatioHeight = editorViewModel.customAspectRatioHeight.value,
                    rotationDegrees = rotation,
                    screenshotRotation = screenshotRotation,
                    screenBackgroundColor = screenBackgroundColor,
                    textLayers = overlayLayers,
                    showReflection = showReflection,
                    shadowIntensity = editorViewModel.shadowIntensity.value,
                    shadowSoftness = editorViewModel.shadowSoftness.value,
                    showWatermark = showWatermark,
                    watermarkText = watermarkText,
                    ignoreScreenshot = ignoreScreenshot,
                    deviceLayers = deviceLayers,
                    deviceBitmaps = deviceBitmaps,
                    overlayImageBitmaps = overlayImageBitmaps
                )
            )
        } else {
            val currentScreenshots = screenshots
            if (currentScreenshots.isEmpty() || ignoreScreenshot) {
                listOf(
                    captureToBitmap(
                        context = context,
                        density = Density(context),
                        screenshot = null,
                        deviceModel = selectedDevice,
                        backgroundType = backgroundType,
                        backgroundColor = backgroundColor,
                        gradientColors = gradientColors,
                        backgroundImage = backgroundImage,
                        backgroundImageOffsetX = backgroundImageOffsetX,
                        backgroundImageOffsetY = backgroundImageOffsetY,
                        backgroundImageScale = backgroundImageScale,
                        backgroundImageBlur = backgroundImageBlur,
                        backgroundPattern = backgroundPattern,
                        patternColor = patternColor,
                        patternAlpha = patternAlpha,
                        patternScale = patternScale,
                        scale = scale,
                        imageScale = imageScale,
                        frameOffsetX = frameOffsetX,
                        frameOffsetY = frameOffsetY,
                        screenshotOffsetX = screenshotOffsetX,
                        screenshotOffsetY = screenshotOffsetY,
                        aspectRatio = aspectRatio,
                        customAspectRatioWidth = editorViewModel.customAspectRatioWidth.value,
                        customAspectRatioHeight = editorViewModel.customAspectRatioHeight.value,
                        rotationDegrees = rotation,
                        screenshotRotation = screenshotRotation,
                        screenBackgroundColor = screenBackgroundColor,
                        textLayers = overlayLayers,
                        showReflection = showReflection,
                        shadowIntensity = editorViewModel.shadowIntensity.value,
                        shadowSoftness = editorViewModel.shadowSoftness.value,
                        showWatermark = showWatermark,
                        watermarkText = watermarkText,
                        ignoreScreenshot = ignoreScreenshot,
                        deviceLayers = deviceLayers,
                        deviceBitmaps = deviceBitmaps,
                        overlayImageBitmaps = overlayImageBitmaps
                    )
                )
            } else {
                currentScreenshots.map { ss ->
                    captureToBitmap(
                        context = context,
                        density = Density(context),
                        screenshot = ss,
                        deviceModel = selectedDevice,
                        backgroundType = backgroundType,
                        backgroundColor = backgroundColor,
                        gradientColors = gradientColors,
                        backgroundImage = backgroundImage,
                        backgroundImageOffsetX = backgroundImageOffsetX,
                        backgroundImageOffsetY = backgroundImageOffsetY,
                        backgroundImageScale = backgroundImageScale,
                        backgroundImageBlur = backgroundImageBlur,
                        backgroundPattern = backgroundPattern,
                        patternColor = patternColor,
                        patternAlpha = patternAlpha,
                        patternScale = patternScale,
                        scale = scale,
                        imageScale = imageScale,
                        frameOffsetX = frameOffsetX,
                        frameOffsetY = frameOffsetY,
                        screenshotOffsetX = screenshotOffsetX,
                        screenshotOffsetY = screenshotOffsetY,
                        aspectRatio = aspectRatio,
                        customAspectRatioWidth = editorViewModel.customAspectRatioWidth.value,
                        customAspectRatioHeight = editorViewModel.customAspectRatioHeight.value,
                        rotationDegrees = rotation,
                        screenshotRotation = screenshotRotation,
                        screenBackgroundColor = screenBackgroundColor,
                        textLayers = overlayLayers,
                        showReflection = showReflection,
                        shadowIntensity = editorViewModel.shadowIntensity.value,
                        shadowSoftness = editorViewModel.shadowSoftness.value,
                        showWatermark = showWatermark,
                        watermarkText = watermarkText,
                        ignoreScreenshot = false,
                        deviceLayers = deviceLayers,
                        deviceBitmaps = deviceBitmaps,
                        overlayImageBitmaps = overlayImageBitmaps
                    )
                }
            }
        }
    }

    val performSaveAction = suspend {
        val images = bitmapsToExport(false)
        var allSuccess = true
        images.forEachIndexed { index, bitmap ->
            val path = savePreviewToInternal(context, bitmap)
            val success = saveBitmapToGallery(context, bitmap)
            if (success) {
                if (index == 0) editorViewModel.saveToHistory(previewUri = path)
            } else {
                allSuccess = false
            }
        }
        if (allSuccess) {
            Toast.makeText(context, if (images.size > 1) "Batch Export Saved!" else "Export Saved!", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Export failed for some images.", Toast.LENGTH_SHORT).show()
        }
    }

    val performShareAction = suspend {
        val images = bitmapsToExport(false)
        if (images.size == 1) {
            shareImage(context, images[0])
        } else {
            shareMultipleImages(context, images)
        }
    }

    val performCopyAction = suspend {
        val images = bitmapsToExport(false)
        if (images.isNotEmpty()) {
            copyImageToClipboard(context, images[0])
            if (images.size > 1) {
                Toast.makeText(context, "First image copied (clipboard doesn't support multiple)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val devTarget = pickingForDeviceId
            pickingForDeviceId = null
            if (deviceLayers.size <= 1 || devTarget == null) {
                editorViewModel.setScreenshots(uris)
            } else {
                editorViewModel.setDeviceScreenshot(devTarget, uris.first())
            }
            if (uris.size == 1 && deviceLayers.size <= 1) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = "Tip: Select multiple images for batch editing!",
                        duration = SnackbarDuration.Short
                    )
                }
            }
        } else {
            pickingForDeviceId = null
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Skreenup", color = MaterialTheme.colorScheme.onBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    val isSaved by editorViewModel.isSaved.collectAsState()
                    IconButton(onClick = { 
                        scope.launch {
                            val images = bitmapsToExport(true)
                            val path = savePreviewToInternal(context, images[0])
                            editorViewModel.saveTemplate(previewUri = path)
                            Toast.makeText(context, "Template Saved!", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(
                            if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save Template",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(onClick = { editorViewModel.resetAll() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset All", tint = MaterialTheme.colorScheme.onBackground)
                    }
                    IconButton(onClick = { 
                        scope.launch {
                            when (defaultExportAction) {
                                ExportAction.ASK -> showExportDialog = true
                                ExportAction.SAVE -> performSaveAction()
                                ExportAction.SHARE -> performShareAction()
                                ExportAction.CLIPBOARD -> performCopyAction()
                            }
                        }
                    }) {
                        BadgedBox(
                            badge = {
                                if (screenshots.size > 1 && deviceLayers.size <= 1) {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary
                                    ) {
                                        Text(screenshots.size.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                val currentTab = tabBackStackList.lastOrNull()

                NavigationBarItem(
                    selected = currentTab == FrameTab,
                    onClick = { 
                        if (currentTab != FrameTab) {
                            tabBackStackList.clear()
                            tabBackStackList.add(FrameTab)
                        }
                    },
                    icon = { Icon(Icons.Rounded.Smartphone, contentDescription = "Frame") },
                    label = { Text("Frame") }
                )
                NavigationBarItem(
                    selected = currentTab == BackgroundTab,
                    onClick = { 
                        if (currentTab != BackgroundTab) {
                            tabBackStackList.clear()
                            tabBackStackList.add(BackgroundTab)
                        }
                    },
                    icon = { Icon(Icons.Rounded.Palette, contentDescription = "Background") },
                    label = { Text("Background") }
                )
                NavigationBarItem(
                    selected = currentTab == AdjustTab,
                    onClick = { 
                        if (currentTab != AdjustTab) {
                            tabBackStackList.clear()
                            tabBackStackList.add(AdjustTab)
                        }
                    },
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = "Adjust") },
                    label = { Text("Adjust") }
                )
                    NavigationBarItem(
                        selected = currentTab == TextTab,
                        onClick = { 
                            if (currentTab != TextTab) {
                                tabBackStackList.clear()
                                tabBackStackList.add(TextTab)
                            }
                        },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_sticker_add),
                                contentDescription = "Overlays"
                            )
                        },
                        label = { Text("Overlays") }
                    )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top area: Device Preview
            Box(
                modifier = Modifier
                    .weight(previewWeight)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                DeviceFrame(
                    screenshot = screenshots.getOrNull(currentIndex),
                    deviceModel = selectedDevice,
                    deviceLayers = deviceLayers,
                    deviceBitmaps = deviceBitmaps,
                    overlayImageBitmaps = overlayImageBitmaps,
                    selectedDeviceId = selectedDeviceId,
                    onSelectDeviceLayer = { editorViewModel.selectDeviceLayer(it) },
                    onAddScreenshotForDevice = { devId ->
                        pickingForDeviceId = devId
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRemoveDeviceLayer = { editorViewModel.removeDevice(it) },
                    backgroundType = backgroundType,
                    backgroundColor = backgroundColor,
                    gradientColors = gradientColors,
                    backgroundImage = backgroundImage,
                    backgroundImageOffsetX = backgroundImageOffsetX,
                    backgroundImageOffsetY = backgroundImageOffsetY,
                    backgroundImageScale = backgroundImageScale,
                    backgroundImageBlur = backgroundImageBlur,
                    backgroundPattern = backgroundPattern,
                    patternColor = patternColor,
                    patternAlpha = patternAlpha,
                    patternScale = patternScale,
                    scale = scale,
                    imageScale = imageScale,
                    frameOffsetX = frameOffsetX,
                    frameOffsetY = frameOffsetY,
                    screenshotOffsetX = screenshotOffsetX,
                    screenshotOffsetY = screenshotOffsetY,
                    aspectRatio = aspectRatio,
                    customAspectRatioWidth = editorViewModel.customAspectRatioWidth.collectAsState().value,
                    customAspectRatioHeight = editorViewModel.customAspectRatioHeight.collectAsState().value,
                    rotationDegrees = rotation,
                    screenshotRotation = screenshotRotation,
                    screenBackgroundColor = screenBackgroundColor,
                    textLayers = overlayLayers,
                    selectedTextLayerId = selectedOverlayId,
                    showReflection = showReflection,
                    shadowIntensity = editorViewModel.shadowIntensity.collectAsState().value,
                    shadowSoftness = editorViewModel.shadowSoftness.collectAsState().value,
                    showWatermark = showWatermark,
                    watermarkText = watermarkText,
                    onScaleChange = { editorViewModel.setScale(it) },
                    onRotationChange = { editorViewModel.setRotation(it) },
                    onFrameOffsetChange = { x, y ->
                        editorViewModel.setFrameOffsetX(x)
                        editorViewModel.setFrameOffsetY(y)
                    },
                    onTextLayerUpdate = { id, update ->
                        editorViewModel.selectOverlay(id)
                        editorViewModel.updateSelectedOverlay(update)
                    },
                    onDeleteTextLayer = { editorViewModel.removeOverlay(it) },
                    onSelectTextLayer = { editorViewModel.selectOverlay(it) },
                    onAddScreenshot = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )

                if (screenshots.size > 1 && deviceLayers.size <= 1) {
                    // Navigation Arrows
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { editorViewModel.previousScreenshot() },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous")
                        }
                        IconButton(
                            onClick = { editorViewModel.nextScreenshot() },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next")
                        }
                    }

                    // Index Indicator
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        tonalElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Collections, 
                                contentDescription = null, 
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${currentIndex + 1} / ${screenshots.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                // Floating Layers Button
                Surface(
                    onClick = { showLayersSheet = true },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 12.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Layers, 
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Layers",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Bottom area: Tab Content
            NavDisplay(
                backStack = tabBackStack,
                onBack = { 
                    if (tabBackStackList.size > 1) {
                        tabBackStackList.removeAt(tabBackStackList.size - 1)
                    }
                },
                transitionSpec = {
                    fadeIn(tween(200)).togetherWith(fadeOut(tween(200)))
                },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                entryProvider = entryProvider {
                    entry<FrameTab> {
                        FrameTabScreen(editorViewModel)
                    }
                    entry<BackgroundTab> {
                        BackgroundTabScreen(editorViewModel)
                    }
                    entry<AdjustTab> {
                        AdjustTabScreen(editorViewModel)
                    }
                    entry<TextTab> {
                        OverlaysTabScreen(editorViewModel)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.6f)
            )
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { if (!isExporting) showExportDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = !isExporting,
                dismissOnClickOutside = !isExporting
            ),
            content = {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .padding(16.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.align(Alignment.CenterStart)) {
                                Text(
                                    text = "Export Mockup",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isExporting) exportStatus else "Choose how to save or share your art.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(24.dp))

                        if (isExporting) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        } else {
                            // Save Button (Primary)
                            Button(
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    exportStatus = "Saving to Gallery..."
                                    scope.launch {
                                        try {
                                            performSaveAction()
                                        } finally {
                                            isExporting = false
                                            showExportDialog = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text("Save to Gallery", style = MaterialTheme.typography.labelLarge)
                            }

                            Spacer(Modifier.height(12.dp))

                            // Share Button
                            Button(
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    exportStatus = "Preparing Image to Share..."
                                    scope.launch {
                                        try {
                                            performShareAction()
                                        } finally {
                                            isExporting = false
                                            showExportDialog = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text("Share as Image", style = MaterialTheme.typography.labelLarge)
                            }

                            Spacer(Modifier.height(12.dp))

                            // Copy Button
                            Button(
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    exportStatus = "Copying to Clipboard..."
                                    scope.launch {
                                        try {
                                            performCopyAction()
                                        } finally {
                                            isExporting = false
                                            showExportDialog = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text("Copy to Clipboard", style = MaterialTheme.typography.labelLarge)
                            }

                            Spacer(Modifier.height(16.dp))

                            TextButton(
                                onClick = { showExportDialog = false }
                            ) {
                                Text(
                                    "Cancel",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        )
    }

    if (showLayersSheet) {
        val combinedItems = remember(overlayLayers, deviceLayers) {
            val list = mutableListOf<Any>()
            list.addAll(deviceLayers)
            list.addAll(overlayLayers)
            list.sortByDescending { item ->
                when (item) {
                    is DeviceLayer -> item.zIndex
                    is OverlayLayer -> item.zIndex
                    else -> 0
                }
            }
            list
        }

        val lazyListState = rememberLazyListState()
        val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
            editorViewModel.moveLayer(from.index, to.index)
        }

        ModalBottomSheet(
            onDismissRequest = { showLayersSheet = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    "Layers",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                LazyColumn(
                    state = lazyListState,
                ) {
                    itemsIndexed(combinedItems, key = { _, item -> 
                        when (item) {
                            is DeviceLayer -> "DEV_${item.id}"
                            is OverlayLayer -> "OVERLAY_${item.id}"
                            else -> item.toString()
                        }
                    }) { index, item ->
                        val itemKey = when (item) {
                            is DeviceLayer -> "DEV_${item.id}"
                            is OverlayLayer -> "OVERLAY_${item.id}"
                            else -> item.toString()
                        }
                        ReorderableItem(reorderableState, key = itemKey) { isDragging ->
                            val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                            Surface(shadowElevation = elevation) {
                                if (item is OverlayLayer) {
                                    val layerName = when (item.type) {
                                        OverlayType.TEXT -> item.heading.ifBlank { "Text Layer" }
                                        OverlayType.IMAGE -> "Image / Logo"
                                        OverlayType.STICKER -> {
                                            val nameParts = item.stickerResName?.split("-") ?: emptyList()
                                            val logoIndex = nameParts.indexOfFirst { it == "logo" || it == "icon" }
                                            val significantParts = if (logoIndex > 0) nameParts.take(logoIndex) else nameParts.take(1)
                                            significantParts.joinToString(" ") { it.replaceFirstChar { it.uppercase() } }.ifEmpty { "Sticker" }
                                        }
                                        else -> {
                                            item.shape.name.lowercase()
                                                .split("_")
                                                .joinToString(" ") { it.replaceFirstChar { it.uppercase() } }
                                        }
                                    }
                                    LayerItem(
                                        name = layerName,
                                        isVisible = item.isVisible,
                                        isFront = true,
                                        onToggleVisibility = { editorViewModel.setOverlayVisibility(item.id, !item.isVisible) },
                                        onSelect = { editorViewModel.selectOverlay(item.id) },
                                        onDelete = { editorViewModel.removeOverlay(item.id) },
                                        isSelected = selectedOverlayId == item.id,
                                        tintColor = Color(item.color),
                                        modifier = Modifier.longPressDraggableHandle()
                                    )
                                } else if (item is DeviceLayer) {
                                    val devIndex = deviceLayers.indexOfFirst { it.id == item.id } + 1
                                    LayerItem(
                                        name = "Device $devIndex (${item.deviceName})",
                                        isVisible = item.isVisible,
                                        isFront = true,
                                        onToggleVisibility = { editorViewModel.setDeviceVisibility(item.id, !item.isVisible) },
                                        onSelect = { editorViewModel.selectDeviceLayer(item.id) },
                                        onDelete = if (deviceLayers.size > 1) { { editorViewModel.removeDevice(item.id) } } else null,
                                        isSelected = selectedDeviceId == item.id,
                                        tintColor = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.longPressDraggableHandle()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LayerItem(
    name: String,
    isVisible: Boolean,
    isFront: Boolean,
    onToggleVisibility: () -> Unit,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    tintColor: Color = Color.Transparent
) {
    ListItem(
        modifier = modifier.clickable { onSelect() },
        headlineContent = { 
            Text(
                name, 
                maxLines = 1, 
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            ) 
        },
        supportingContent = { Text(if (isFront) "In Front of Device" else "Behind Device") },
        leadingContent = {
            IconButton(onClick = onToggleVisibility) {
                Icon(
                    if (isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = "Toggle Visibility"
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete Layer",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Icon(Icons.Rounded.DragHandle, contentDescription = "Drag to reorder")
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            } else {
                tintColor.copy(alpha = 0.1f)
            }
        )
    )
}

suspend fun captureToBitmap(
    context: android.content.Context,
    density: Density,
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
    rotationDegrees: Float = 0f,
    screenshotRotation: Float = 0f,
    screenBackgroundColor: Color = Color(0xFF2C2C2C),
    textLayers: List<OverlayLayer> = emptyList(),
    showReflection: Boolean = true,
    shadowIntensity: Float = 0.3f,
    shadowSoftness: Float = 1.0f,
    showWatermark: Boolean = false,
    watermarkText: String = "Made with Skreenup",
    ignoreScreenshot: Boolean = false,
    deviceLayers: List<com.example.skreenup.ui.models.DeviceLayer> = emptyList(),
    deviceBitmaps: Map<String, ImageBitmap> = emptyMap(),
    overlayImageBitmaps: Map<String, ImageBitmap> = emptyMap()
): Bitmap {
    return withContext(Dispatchers.Default) {
        // Pre-load stickers if any are present
        com.example.skreenup.ui.components.MockupRenderer.preloadStickers(context, textLayers)

        val effectiveRatio = if (aspectRatio == CompositionAspectRatio.CUSTOM) {
            customAspectRatioWidth / customAspectRatioHeight
        } else {
            aspectRatio.ratio
        }
        val exportWidth = 2048
        val exportHeight = (exportWidth / effectiveRatio).toInt()
        val bitmap = Bitmap.createBitmap(exportWidth, exportHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        
        val drawScope = CanvasDrawScope()
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = androidx.compose.ui.graphics.Canvas(canvas),
            size = Size(exportWidth.toFloat(), exportHeight.toFloat())
        ) {
            drawMockup(
                screenshot = if (ignoreScreenshot) null else screenshot,
                deviceModel = deviceModel,
                backgroundType = backgroundType,
                backgroundColor = backgroundColor,
                gradientColors = gradientColors,
                backgroundImage = backgroundImage,
                backgroundImageOffsetX = backgroundImageOffsetX,
                backgroundImageOffsetY = backgroundImageOffsetY,
                backgroundImageScale = backgroundImageScale,
                backgroundImageBlur = backgroundImageBlur,
                backgroundPattern = backgroundPattern,
                patternColor = patternColor,
                patternAlpha = patternAlpha,
                patternScale = patternScale,
                scale = scale,
                imageScale = imageScale,
                frameOffsetX = frameOffsetX,
                frameOffsetY = frameOffsetY,
                screenshotOffsetX = screenshotOffsetX,
                screenshotOffsetY = screenshotOffsetY,
                aspectRatio = aspectRatio,
                customAspectRatioWidth = customAspectRatioWidth,
                customAspectRatioHeight = customAspectRatioHeight,
                isExport = true,
                rotationDegrees = rotationDegrees,
                screenshotRotation = screenshotRotation,
                screenBackgroundColor = screenBackgroundColor,
                textLayers = textLayers,
                selectedTextLayerId = null,
                showReflection = showReflection,
                shadowIntensity = shadowIntensity,
                shadowSoftness = shadowSoftness,
                showWatermark = showWatermark,
                watermarkText = watermarkText,
                deviceLayers = deviceLayers,
                deviceBitmaps = deviceBitmaps,
                overlayImageBitmaps = overlayImageBitmaps,
                context = context
            )
        }

        bitmap
    }
}

suspend fun savePreviewToInternal(context: android.content.Context, bitmap: Bitmap): String {
    return withContext(Dispatchers.IO) {
        val filename = "preview_${System.currentTimeMillis()}.png"
        val file = File(context.filesDir, filename)
        file.outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 50, it)
        }
        file.absolutePath
    }
}

suspend fun saveBitmapToGallery(context: android.content.Context, bitmap: Bitmap): Boolean {
    return withContext(Dispatchers.IO) {
        val filename = "Skreenup_${System.currentTimeMillis()}.png"
        var imageUri: Uri?
        try {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Skreenup")
            }
            imageUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            val fos: OutputStream? = imageUri?.let { context.contentResolver.openOutputStream(it) }
            fos?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                true
            } ?: false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}

fun shareImage(context: android.content.Context, bitmap: Bitmap) {
    try {
        val cachePath = File(context.cacheDir, "shared_images")
        cachePath.mkdirs()
        val stream = FileOutputStream("$cachePath/image.png")
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        stream.close()

        val imagePath = File(context.cacheDir, "shared_images")
        val newFile = File(imagePath, "image.png")
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", newFile)

        if (contentUri != null) {
            val shareIntent = Intent().apply {
                action = Intent.ACTION_SEND
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setDataAndType(contentUri, context.contentResolver.getType(contentUri))
                putExtra(Intent.EXTRA_STREAM, contentUri)
                type = "image/png"
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Image"))
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

fun copyImageToClipboard(context: android.content.Context, bitmap: Bitmap) {
    try {
        val cachePath = File(context.cacheDir, "shared_images")
        cachePath.mkdirs()
        val stream = FileOutputStream("$cachePath/copy_image.png")
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        stream.close()

        val imagePath = File(context.cacheDir, "shared_images")
        val newFile = File(imagePath, "copy_image.png")
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", newFile)

        if (contentUri != null) {
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newUri(context.contentResolver, "Image", contentUri)
            clipboard.setPrimaryClip(clip)
            
            // Android 13+ shows its own visual confirmation, but for older versions we might want a Toast
            if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.S_V2) {
                Toast.makeText(context, "Image copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

fun shareMultipleImages(context: android.content.Context, bitmaps: List<Bitmap>) {
    try {
        val cachePath = File(context.cacheDir, "shared_images")
        cachePath.mkdirs()
        
        val uris = bitmaps.mapIndexed { index, bitmap ->
            val file = File(cachePath, "image_$index.png")
            FileOutputStream(file).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }

        val shareIntent = Intent().apply {
            action = Intent.ACTION_SEND_MULTIPLE
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            type = "image/png"
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Images"))
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent.AgentLanguage
import com.example.agent.DeveloperVisionStore
import com.example.agent.InAppVoiceListener
import com.example.agent.VisionMatchStatus
import com.example.agent.VisionRecognitionResult
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay

private const val TAG = "VisionScannerScreen"

@Composable
fun VisionScannerScreen(
    persona: AgentPersona,
    selectedLanguage: AgentLanguage,
    hasDeveloperReference: Boolean,
    developerThumbnail: Bitmap?,
    isAnalyzing: Boolean,
    lastResult: VisionRecognitionResult?,
    visionError: String?,
    onScanBitmap: (Bitmap, String) -> Unit,
    onEnrollBitmap: (Bitmap) -> Unit,
    onEnrollFromUri: (Uri) -> Unit,
    onScanFromUri: (Uri, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primary = MaterialTheme.colorScheme.primary

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    // STRICT CONSENT: Cameras NEVER open or capture until the user explicitly taps "Allow" inside Vision.
    var cameraSessionAllowed by remember { mutableStateOf(false) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var cameraBound by remember { mutableStateOf(false) }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val inAppListener = remember(context) { InAppVoiceListener(context.applicationContext) }
    val isListening by inAppListener.isListening.collectAsStateWithLifecycle()
    val partialVoiceText by inAppListener.partialText.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose {
            inAppListener.stopListening()
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        cameraSessionAllowed = granted
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    val enrollPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onEnrollFromUri(uri)
    }

    val scanPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onScanFromUri(uri, "")
    }

    val captureCurrentFrame: ((Bitmap) -> Unit) -> Unit = { onBitmapReady ->
        if (cameraSessionAllowed && hasCameraPermission && cameraBound && !cameraUnavailable) {
            imageCapture.takePicture(
                mainExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bmp = imageProxyToBitmap(image, lensFacing == CameraSelector.LENS_FACING_FRONT)
                        image.close()
                        if (bmp != null) {
                            onBitmapReady(bmp)
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e(TAG, "CameraX frame capture failed", exception)
                    }
                }
            )
        }
    }

    val hudColor = when (lastResult?.status) {
        VisionMatchStatus.DEVELOPER_MATCH -> StatusSuccess
        VisionMatchStatus.UNKNOWN_PERSON -> StatusDanger
        VisionMatchStatus.NOT_ENROLLED -> StatusWarning
        else -> primary
    }

    val badgeLabel = when {
        isAnalyzing -> "SCANNING…"
        lastResult != null -> lastResult.badge
        hasDeveloperReference -> "DEVELOPER ID READY"
        else -> "NO FACE ID SAVED"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF020408))
    ) {
        // Live CameraX Preview (STRICTLY gated by explicit per-session user consent!)
        if (cameraSessionAllowed && hasCameraPermission && !cameraUnavailable) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                },
                update = { previewView ->
                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    providerFuture.addListener({
                        runCatching {
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val selector = CameraSelector.Builder()
                                .requireLensFacing(lensFacing)
                                .build()
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                            cameraBound = true
                            cameraUnavailable = false
                        }.onFailure { err ->
                            Log.w(TAG, "Camera bind failed: ${err.localizedMessage}")
                            cameraUnavailable = true
                            cameraBound = false
                        }
                    }, mainExecutor)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Explicit Camera Access Consent Gate (never opens front or back camera silently)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(primary.copy(alpha = 0.16f), Color(0xFF020408))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 28.dp)
                ) {
                    Icon(
                        imageVector = if (cameraUnavailable) Icons.Default.VideocamOff else Icons.Default.Videocam,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (cameraUnavailable) {
                            "Camera unavailable on this device"
                        } else {
                            "Camera Access Permission"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (cameraUnavailable) {
                            "You can still pick a photo to test developer recognition."
                        } else {
                            when (selectedLanguage) {
                                AgentLanguage.URDU -> "آپ کی اجازت کے بغیر فرنٹ یا بیک کیمرہ کبھی نہیں کھلے گا۔ دونوں کیمروں کی اجازت دینے کے لیے نیچے Allow دبائیں۔"
                                AgentLanguage.HINDI -> "आपकी इजाज़त के बिना फ्रंट या बैक कैमरा कभी नहीं खुलेगा। दोनों कैमरे ऑन करने के लिए Allow दबाएँ।"
                                AgentLanguage.HINGLISH -> "Aapki permission ke bina front ya back camera kabhi nahi khulega. Dono cameras allow karne ke liye Allow dabao."
                                else -> "Neither the Front nor Back camera will ever activate without your explicit permission."
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    if (!cameraUnavailable) {
                        Button(
                            onClick = {
                                if (hasCameraPermission) {
                                    cameraSessionAllowed = true
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("vision_allow_both_cameras_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Allow Front & Back Cameras")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                scanPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vision_pick_scan_photo_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Photo")
                        }
                        OutlinedButton(
                            onClick = onClose,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("vision_consent_cancel_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Not Now")
                        }
                    }
                }
            }
        }

        // Subtle dark vignette for legible HUD text
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.62f),
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.78f)
                        )
                    )
                )
        )

        // Animated Iron Man / Ultron HUD Targeting Reticle
        VisionHudReticle(
            accentColor = hudColor,
            isScanning = isAnalyzing,
            modifier = Modifier
                .align(Alignment.Center)
                .size(250.dp)
        )

        // Top HUD Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.56f),
                border = BorderStroke(1.dp, hudColor.copy(alpha = 0.75f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (developerThumbnail != null) {
                        Image(
                            bitmap = developerThumbnail.asImageBitmap(),
                            contentDescription = "Enrolled developer photo",
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .border(1.dp, hudColor, CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(hudColor)
                        )
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = hudColor
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cameraSessionAllowed && hasCameraPermission && !cameraUnavailable) {
                    // Explicit Stop Camera privacy button (unbinds immediately)
                    IconButton(
                        onClick = {
                            cameraSessionAllowed = false
                            cameraBound = false
                            runCatching {
                                ProcessCameraProvider.getInstance(context).get().unbindAll()
                            }
                        },
                        modifier = Modifier.testTag("vision_stop_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideocamOff,
                            contentDescription = "Turn off camera immediately",
                            tint = StatusWarning
                        )
                    }
                    // Switch Front / Back Cameras
                    IconButton(
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                                CameraSelector.LENS_FACING_BACK
                            } else {
                                CameraSelector.LENS_FACING_FRONT
                            }
                        },
                        modifier = Modifier.testTag("vision_flip_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cameraswitch,
                            contentDescription = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                                "Switch to back camera"
                            } else {
                                "Switch to front camera"
                            },
                            tint = Color.White
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("vision_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close vision camera",
                        tint = Color.White
                    )
                }
            }
        }

        // Front / Back camera pill selector when camera access is explicitly allowed
        if (cameraSessionAllowed && hasCameraPermission && !cameraUnavailable) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 64.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    CameraSelector.LENS_FACING_FRONT to "Front",
                    CameraSelector.LENS_FACING_BACK to "Back"
                ).forEach { (facing, label) ->
                    val selected = lensFacing == facing
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) hudColor.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.52f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) hudColor else Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("vision_lens_${label.lowercase()}_button"),
                        onClick = { lensFacing = facing }
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) hudColor else Color.White
                            )
                        }
                    }
                }
            }
        }

        // Bottom HUD Caption & Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val captionText = when {
                isListening && partialVoiceText.isNotBlank() -> partialVoiceText
                isListening -> when (selectedLanguage) {
                    AgentLanguage.URDU -> "سن رہا ہوں… بولیے کیا پوچھنا ہے؟"
                    AgentLanguage.HINDI -> "सुन रहा हूँ… बोलिए क्या पूछना है?"
                    AgentLanguage.HINGLISH -> "Sun raha hoon… bolo kya poochna hai?"
                    else -> "Listening… ask about what I see."
                }
                isAnalyzing -> when (selectedLanguage) {
                    AgentLanguage.URDU -> "دیکھ کر پہچان رہا ہوں…"
                    AgentLanguage.HINDI -> "देखकर पहचान रहा हूँ…"
                    AgentLanguage.HINGLISH -> "Dekh kar pehchaan raha hoon…"
                    else -> "Analyzing visual feed…"
                }
                !visionError.isNullOrBlank() -> visionError
                lastResult != null -> lastResult.spokenReply
                !hasDeveloperReference -> when (selectedLanguage) {
                    AgentLanguage.URDU -> "پہلے \"Save Me\" دبائیں تاکہ میں اپنے ڈویلپر عمیر کو پہچان سکوں۔"
                    AgentLanguage.HINDI -> "पहले \"Save Me\" दबाएँ ताकि मैं अपने डेवलपर उमैर को पहचान सकूँ।"
                    AgentLanguage.HINGLISH -> "Pehle \"Save Me\" dabao taake main apne developer Umair ko pehchaan sakoon."
                    else -> "Tap \"Save Me\" once so I recognize you as my developer, Umair."
                }
                else -> when (selectedLanguage) {
                    AgentLanguage.URDU -> "سامنے دیکھیں اور سکین دبائیں۔"
                    AgentLanguage.HINDI -> "सामने देखें और स्कैन दबाएँ।"
                    AgentLanguage.HINGLISH -> "Saamne dekho aur Scan dabao."
                    else -> "Look at the camera and tap Scan."
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.62f),
                border = BorderStroke(1.dp, hudColor.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = captionText,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "vision_caption"
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = if (!visionError.isNullOrBlank() && !isAnalyzing) StatusDanger else Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Save / Re-enroll Developer Face Button
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("vision_enroll_developer_button"),
                    onClick = {
                        if (cameraSessionAllowed && hasCameraPermission && cameraBound && !cameraUnavailable) {
                            captureCurrentFrame { bmp -> onEnrollBitmap(bmp) }
                        } else {
                            enrollPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Face,
                            contentDescription = "Save my face as developer",
                            tint = if (hasDeveloperReference) StatusSuccess else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (hasDeveloperReference) "Re-save" else "Save Me",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }

                // Primary Scan / Recognize Button
                Surface(
                    shape = CircleShape,
                    color = if (isAnalyzing) hudColor.copy(alpha = 0.35f) else hudColor,
                    border = BorderStroke(2.dp, Color.White.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .size(72.dp)
                        .testTag("vision_scan_button"),
                    onClick = {
                        if (isAnalyzing) return@Surface
                        if (cameraSessionAllowed && hasCameraPermission && cameraBound && !cameraUnavailable) {
                            captureCurrentFrame { bmp -> onScanBitmap(bmp, "") }
                        } else {
                            scanPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Visibility,
                                contentDescription = "Scan and recognize developer",
                                tint = Color.Black,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Talk & Look (headless in-app mic, zero Google popup)
                Surface(
                    shape = CircleShape,
                    color = if (isListening) StatusSuccess else Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(
                        1.dp,
                        if (isListening) StatusSuccess else Color.White.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("vision_talk_look_button"),
                    onClick = {
                        if (!hasMicPermission) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            return@Surface
                        }
                        if (isListening) {
                            inAppListener.stopListening()
                        } else {
                            inAppListener.startListening(selectedLanguage) { heard ->
                                if (cameraSessionAllowed && hasCameraPermission && cameraBound && !cameraUnavailable) {
                                    captureCurrentFrame { bmp -> onScanBitmap(bmp, heard) }
                                } else {
                                    scanPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = "Ask question about what the camera sees",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VisionHudReticle(
    accentColor: Color,
    isScanning: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "hud_scan")
    val scanY by infinite.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            tween(1500, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "scan_line"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = 30.dp.toPx()
        val stroke = 2.5.dp.toPx()

        // Top-left bracket
        drawLine(accentColor, Offset(0f, corner), Offset(0f, 0f), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(0f, 0f), Offset(corner, 0f), stroke, StrokeCap.Round)
        // Top-right bracket
        drawLine(accentColor, Offset(w - corner, 0f), Offset(w, 0f), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(w, 0f), Offset(w, corner), stroke, StrokeCap.Round)
        // Bottom-left bracket
        drawLine(accentColor, Offset(0f, h - corner), Offset(0f, h), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(0f, h), Offset(corner, h), stroke, StrokeCap.Round)
        // Bottom-right bracket
        drawLine(accentColor, Offset(w - corner, h), Offset(w, h), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(w, h - corner), Offset(w, h), stroke, StrokeCap.Round)

        if (isScanning) {
            val y = h * scanY
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, accentColor, Color.Transparent)
                ),
                start = Offset(6.dp.toPx(), y),
                end = Offset(w - 6.dp.toPx(), y),
                strokeWidth = 2.5.dp.toPx()
            )
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy, mirrorFront: Boolean): Bitmap? {
    return try {
        val buffer = image.planes.firstOrNull()?.buffer ?: return null
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotated = DeveloperVisionStore.rotateBitmap(
            source = raw,
            degrees = image.imageInfo.rotationDegrees.toFloat(),
            mirrorHorizontal = mirrorFront
        )
        val scaled = DeveloperVisionStore.scaleBitmapDown(rotated, 768)
        if (rotated !== raw) raw.recycle()
        if (scaled !== rotated) rotated.recycle()
        scaled
    } catch (e: Exception) {
        Log.e(TAG, "Failed converting ImageProxy to Bitmap", e)
        null
    }
}

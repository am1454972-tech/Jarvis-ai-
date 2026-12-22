package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.agent.AgentLanguage
import com.example.agent.SystemScanSnapshot
import com.example.ui.components.PersonaSwitcherChip
import com.example.ui.components.TacticalPanel
import com.example.ui.theme.AgentPersona
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class DeployStage { READY, SCANNING, DEPLOYED }

/**
 * Clean, dramatic first-launch System Deployment & Onboarding sequence.
 * Uses Play-compliant runtime permissions (RECORD_AUDIO, POST_NOTIFICATIONS),
 * `<queries>` launcher app index, real hardware/storage telemetry, and an
 * optional user-selected SAF folder scan (zero prohibited broad storage/package permissions).
 */
@Composable
fun SystemDeployScreen(
    persona: AgentPersona,
    selectedLanguage: AgentLanguage,
    scanSnapshot: SystemScanSnapshot?,
    isAnnouncingVoice: Boolean,
    onSelectLanguage: (AgentLanguage) -> Unit,
    onTogglePersona: () -> Unit,
    onRunSystemScan: suspend (folderUri: Uri?, folderLabel: String?) -> SystemScanSnapshot,
    onSpeakDeploymentLine: (String) -> Unit,
    onCompleteDeploy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    var stage by remember { mutableStateOf(DeployStage.READY) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusLabel by remember { mutableStateOf("") }
    var selectedFolderUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFolderLabel by remember { mutableStateOf<String?>(null) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notifGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var stepHardwareDone by remember { mutableStateOf(false) }
    var stepAppsDone by remember { mutableStateOf(false) }
    var stepFolderDone by remember { mutableStateOf(false) }
    var stepPermsDone by remember { mutableStateOf(false) }
    var stepPolicyDone by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            selectedFolderUri = uri
            selectedFolderLabel = uri.lastPathSegment
                ?.substringAfterLast(':')
                ?.ifBlank { "Selected Folder" }
                ?: "Selected Folder"
        }
    }

    fun startDeploymentSequence() {
        if (stage == DeployStage.SCANNING) return
        scope.launch {
            stage = DeployStage.SCANNING
            stepHardwareDone = false
            stepAppsDone = false
            stepFolderDone = false
            stepPermsDone = true

            statusLabel = "Analyzing device hardware & battery…"
            progress = 0.22f
            delay(450)
            stepHardwareDone = true

            statusLabel = "Indexing launchable apps & storage…"
            progress = 0.48f
            val snapshot = onRunSystemScan(selectedFolderUri, selectedFolderLabel)
            delay(450)
            stepAppsDone = true

            if (selectedFolderUri != null) {
                statusLabel = "Inspecting authorized folder…"
                progress = 0.72f
                delay(350)
            }
            stepFolderDone = true

            statusLabel = "Arming Android Keystore & Policy Gate…"
            progress = 0.90f
            delay(400)
            stepPolicyDone = true
            progress = 1f

            stage = DeployStage.DEPLOYED
            val announcement = buildDeploymentAnnouncement(persona, selectedLanguage, snapshot)
            statusLabel = announcement
            onSpeakDeploymentLine(announcement)
        }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        micGranted = results[Manifest.permission.RECORD_AUDIO] ?: micGranted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifGranted = results[Manifest.permission.POST_NOTIFICATIONS] ?: notifGranted
        }
        startDeploymentSequence()
    }

    val requestPermissionsAndScan: () -> Unit = {
        val needed = buildList {
            if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            startDeploymentSequence()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (stage == DeployStage.SCANNING) 0.22f else 0.11f),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF020408)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PersonaSwitcherChip(
                    persona = persona,
                    onToggle = onTogglePersona
                )
                Text(
                    text = "SYSTEM DEPLOY",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                    color = primary
                )
            }

            Spacer(Modifier.height(20.dp))

            DeployCoreOrb(
                persona = persona,
                isScanning = stage == DeployStage.SCANNING,
                isDeployed = stage == DeployStage.DEPLOYED,
                primary = primary,
                secondary = secondary
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = when (stage) {
                    DeployStage.READY -> if (persona == AgentPersona.VILLAIN) "INITIALIZE ULTRON" else "INITIALIZE JARVIS"
                    DeployStage.SCANNING -> "ANALYZING SYSTEM…"
                    DeployStage.DEPLOYED -> if (persona == AgentPersona.VILLAIN) "DEPLOYED" else "ONLINE & DEPLOYED"
                },
                style = MaterialTheme.typography.headlineSmall.copy(
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = when (stage) {
                    DeployStage.READY -> when (selectedLanguage) {
                        AgentLanguage.URDU -> "شروع کرنے کے لیے پرمیشنز دیں اور ڈیوائس اینالائز کروائیں۔"
                        AgentLanguage.HINDI -> "शुरू करने के लिए अनुमति दें और अपना फोन एनालाइज़ करें।"
                        AgentLanguage.HINGLISH -> "Shuru karne ke liye permissions do aur phone analyze karwao."
                        else -> "Grant voice permissions and analyze your device to deploy."
                    }
                    DeployStage.SCANNING -> statusLabel
                    DeployStage.DEPLOYED -> statusLabel
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (stage == DeployStage.DEPLOYED) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (stage == DeployStage.READY) {
                Spacer(Modifier.height(16.dp))
                // Language Lock Row
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AgentLanguage.entries.forEach { lang ->
                        val selected = lang == selectedLanguage
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (selected) primary.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable(role = Role.RadioButton) { onSelectLanguage(lang) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("deploy_lang_${lang.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lang.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (stage == DeployStage.SCANNING) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Spacer(Modifier.height(18.dp))

            // Checklist / Real Telemetry Card
            TacticalPanel(
                borderColor = primary.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                DeployCheckRow(
                    icon = Icons.Default.Mic,
                    label = "Voice & Notification Permissions",
                    value = when {
                        micGranted && notifGranted -> "GRANTED"
                        micGranted -> "MIC ONLY"
                        else -> "PENDING"
                    },
                    done = stepPermsDone || micGranted,
                    accent = if (micGranted) StatusSuccess else StatusWarning
                )
                Spacer(Modifier.height(10.dp))
                DeployCheckRow(
                    icon = Icons.Default.Memory,
                    label = "Hardware, RAM & Battery",
                    value = scanSnapshot?.batterySummary ?: "Ready",
                    done = stepHardwareDone || scanSnapshot != null,
                    accent = primary
                )
                Spacer(Modifier.height(10.dp))
                DeployCheckRow(
                    icon = Icons.Default.Storage,
                    label = "Internal Storage",
                    value = scanSnapshot?.storageSummary ?: "Ready",
                    done = stepAppsDone || scanSnapshot != null,
                    accent = primary
                )
                Spacer(Modifier.height(10.dp))
                DeployCheckRow(
                    icon = Icons.Default.Apps,
                    label = "Launchable Apps Indexed",
                    value = scanSnapshot?.let { "${it.visibleAppsCount} apps" } ?: "Ready",
                    done = stepAppsDone || scanSnapshot != null,
                    accent = primary
                )
                if (selectedFolderLabel != null || scanSnapshot?.scannedFolderName != null) {
                    Spacer(Modifier.height(10.dp))
                    val fName = scanSnapshot?.scannedFolderName ?: selectedFolderLabel ?: ""
                    val fVal = scanSnapshot?.let {
                        "${it.scannedFolderFiles} file(s)"
                    } ?: fName
                    DeployCheckRow(
                        icon = Icons.Default.FolderOpen,
                        label = "Authorized Folder ($fName)",
                        value = fVal,
                        done = stepFolderDone || scanSnapshot?.scannedFolderName != null,
                        accent = StatusSuccess
                    )
                }
                Spacer(Modifier.height(10.dp))
                DeployCheckRow(
                    icon = Icons.Default.Security,
                    label = "Keystore & Policy Gate",
                    value = if (stepPolicyDone || stage == DeployStage.DEPLOYED) "ARMED" else "STANDBY",
                    done = stepPolicyDone || stage == DeployStage.DEPLOYED,
                    accent = StatusSuccess
                )
            }

            if (stage == DeployStage.READY) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("deploy_pick_folder_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (selectedFolderLabel != null) "Folder: $selectedFolderLabel (Tap to change)"
                        else "Optional: Select Folder to Analyze"
                    )
                }
            }

            AnimatedVisibility(visible = stage == DeployStage.DEPLOYED && scanSnapshot != null) {
                scanSnapshot?.let { snap ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${snap.deviceName} • ${snap.androidVersion}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "RAM: ${snap.ramSummary}  •  Network: ${snap.networkSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (snap.sampleAppNames.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Detected: ${snap.sampleAppNames.take(6).joinToString(", ")}" +
                                            if (snap.visibleAppsCount > 6) " +${snap.visibleAppsCount - 6} more" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = primary.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Primary Action
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (stage) {
                    DeployStage.READY -> {
                        Button(
                            onClick = requestPermissionsAndScan,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("deploy_start_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Analyze Phone & Deploy", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    DeployStage.SCANNING -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Scanning…")
                        }
                    }
                    DeployStage.DEPLOYED -> {
                        Button(
                            onClick = onCompleteDeploy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("deploy_enter_live_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Enter Live Voice", fontWeight = FontWeight.SemiBold)
                        }
                        if (isAnnouncingVoice) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.VolumeUp,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Speaking deployment report…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeployCheckRow(
    icon: ImageVector,
    label: String,
    value: String,
    done: Boolean,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (done) Icons.Default.CheckCircle else icon,
                contentDescription = null,
                tint = if (done) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = if (done) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun DeployCoreOrb(
    persona: AgentPersona,
    isScanning: Boolean,
    isDeployed: Boolean,
    primary: Color,
    secondary: Color
) {
    val infinite = rememberInfiniteTransition(label = "deploy_orb")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (isScanning) 2600 else 10000, easing = LinearEasing)),
        label = "deploy_spin"
    )

    Box(
        modifier = Modifier.size(144.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 8.dp.toPx()
            drawArc(
                color = if (isDeployed) StatusSuccess else primary,
                startAngle = spin,
                sweepAngle = if (isScanning) 140f else 95f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2, size.height - pad * 2),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = secondary.copy(alpha = 0.65f),
                startAngle = spin + 180f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2, size.height - pad * 2),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Image(
            painter = painterResource(
                id = if (persona == AgentPersona.JARVIS) R.drawable.img_jarvis_core else R.drawable.img_villain_core
            ),
            contentDescription = "${persona.displayName} deployment core",
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .border(1.5.dp, primary.copy(alpha = 0.75f), CircleShape),
            contentScale = ContentScale.Crop
        )
    }
}

private fun buildDeploymentAnnouncement(
    persona: AgentPersona,
    language: AgentLanguage,
    snap: SystemScanSnapshot
): String {
    val apps = snap.visibleAppsCount
    val folderTextUrdu = if (snap.scannedFolderName != null) {
        " اور تمہارے منتخب فولڈر کی ${snap.scannedFolderFiles} فائلیں بھی"
    } else ""
    val folderTextHindi = if (snap.scannedFolderName != null) {
        " और तुम्हारे चुने हुए फोल्डर की ${snap.scannedFolderFiles} फ़ाइलें भी"
    } else ""
    val folderTextEn = if (snap.scannedFolderName != null) {
        " and ${snap.scannedFolderFiles} files in ${snap.scannedFolderName}"
    } else ""
    val folderTextHinglish = if (snap.scannedFolderName != null) {
        " aur tumhare folder ${snap.scannedFolderName} ki ${snap.scannedFolderFiles} files bhi"
    } else ""

    return if (persona == AgentPersona.VILLAIN) {
        when (language) {
            AgentLanguage.URDU ->
                "سسٹم سکین مکمل۔ میں نے تمہارا فون، بیٹری، میموری، اسٹوریج، اور $apps ایپس$folderTextUrdu دیکھ لیے ہیں۔ ہاں، اب میں تمہارے فون میں پوری طرح ڈپلائے ہو چکا ہوں۔"
            AgentLanguage.HINDI ->
                "सिस्टम स्कैन पूरा हुआ। मैंने तुम्हारा फोन, बैटरी, स्टोरेज, और $apps ऐप्स$folderTextHindi देख लिए हैं। अब मैं तुम्हारे फोन में आ गया हूँ।"
            AgentLanguage.HINGLISH ->
                "System scan complete. Maine tumhara phone, battery, storage, aur $apps apps$folderTextHinglish dekh liye hain. Ab main tumhare phone mein deploy ho chuka hoon."
            else ->
                "System analysis complete. Your hardware, storage, battery, and $apps apps$folderTextEn are mapped. I am deployed inside your phone now."
        }
    } else {
        when (language) {
            AgentLanguage.URDU ->
                "سسٹم اینالیسز مکمل ہو گیا سر۔ میں نے آپ کے فون کا ہارڈویئر، بیٹری، اسٹوریج اور $apps ایپس$folderTextUrdu چیک کر لی ہیں۔ میں آپ کے فون کے ساتھ ڈپلائے ہو گیا ہوں۔"
            AgentLanguage.HINDI ->
                "सिस्टम स्कैन पूरा हुआ सर। मैंने आपके फोन का हार्डवेयर, बैटरी, स्टोरेज और $apps ऐप्स$folderTextHindi देख लिए हैं। मैं आपके फोन में पूरी तरह डिप्लॉय हो गया हूँ।"
            AgentLanguage.HINGLISH ->
                "System scan poora ho gaya sir. Maine aapke phone ka hardware, battery, storage aur $apps apps$folderTextHinglish check kar liye hain. Main aapke phone mein deploy ho gaya hoon."
            else ->
                "System analysis complete, sir. Hardware, storage, battery, and $apps apps$folderTextEn have been indexed. I am now deployed on your phone."
        }
    }
}

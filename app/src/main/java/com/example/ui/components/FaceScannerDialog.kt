package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.security.FaceRecognitionHelper
import com.example.ui.theme.appColors
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

sealed class FaceScannerMode {
    data object Enroll : FaceScannerMode()
    data class Verify(val enrolledTemplate: FloatArray) : FaceScannerMode()
}

@Composable
fun FaceScannerDialog(
    mode: FaceScannerMode,
    onDismiss: () -> Unit,
    onEnrolled: (String) -> Unit = {},
    onVerified: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var statusText by remember(mode) {
        mutableStateOf(
            when (mode) {
                is FaceScannerMode.Enroll -> "Placez un visage humain face à la caméra"
                is FaceScannerMode.Verify -> "Regardez la caméra pour déverrouiller"
            }
        )
    }
    var isErrorState by remember { mutableStateOf(false) }
    var isCompleted by remember { mutableStateOf(false) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var isCheckingStaticPhoto by remember { mutableStateOf(false) }

    val enrollSamples = remember { mutableStateListOf<FloatArray>() }
    var enrollNoFaceFrames by remember { mutableIntStateOf(0) }
    var enrollAttemptLocked by remember { mutableStateOf(false) }

    var verifyMatchStreak by remember { mutableIntStateOf(0) }
    var verifyMismatchCount by remember { mutableIntStateOf(0) }
    var verifyAttemptLocked by remember { mutableStateOf(false) }
    var lastAnalyzedMs by remember { mutableStateOf(0L) }

    val galleryEnrollLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && mode is FaceScannerMode.Enroll && !isCompleted) {
            isCheckingStaticPhoto = true
            isErrorState = false
            enrollAttemptLocked = false
            statusText = "Vérification de présence d'un visage humain..."
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    ImageHelper.decodeBitmapFromUri(context, uri, 960)
                }
                if (decoded == null) {
                    isCheckingStaticPhoto = false
                    isErrorState = true
                    statusText = "Impossible de lire cette image. Choisissez une autre photo."
                    return@launch
                }

                val outcome = try {
                    withContext(Dispatchers.Default) {
                        FaceRecognitionHelper.detectHumanFaceAndExtractDescriptor(
                            bitmap = decoded,
                            strictEnrollment = true
                        )
                    }
                } finally {
                    decoded.recycle()
                }

                isCheckingStaticPhoto = false
                when (outcome) {
                    is FaceRecognitionHelper.FaceDetectionOutcome.Success -> {
                        isCompleted = true
                        isErrorState = false
                        statusText = "Visage humain vérifié et enregistré !"
                        onEnrolled(FaceRecognitionHelper.serializeTemplate(outcome.descriptor))
                    }
                    is FaceRecognitionHelper.FaceDetectionOutcome.NoFaceDetected -> {
                        enrollSamples.clear()
                        isErrorState = true
                        enrollAttemptLocked = true
                        statusText = "Échec : aucun visage humain détecté dans cette image. Sélectionnez un portrait net et de face."
                    }
                    is FaceRecognitionHelper.FaceDetectionOutcome.MultipleFacesDetected -> {
                        enrollSamples.clear()
                        isErrorState = true
                        enrollAttemptLocked = true
                        statusText = "Échec : plusieurs visages détectés. Utilisez une photo avec un seul visage humain."
                    }
                    is FaceRecognitionHelper.FaceDetectionOutcome.InvalidHumanFace -> {
                        enrollSamples.clear()
                        isErrorState = true
                        enrollAttemptLocked = true
                        statusText = "Échec : ${FaceRecognitionHelper.humanFaceFailureMessage(outcome.reason)}"
                    }
                    is FaceRecognitionHelper.FaceDetectionOutcome.Error -> {
                        enrollSamples.clear()
                        isErrorState = true
                        enrollAttemptLocked = true
                        statusText = "Échec d'analyse : ${outcome.message}"
                    }
                }
            }
        }
    }

    val detector = remember(mode) {
        val perfMode = if (mode is FaceScannerMode.Enroll) {
            FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE
        } else {
            FaceDetectorOptions.PERFORMANCE_MODE_FAST
        }
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(perfMode)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(if (mode is FaceScannerMode.Enroll) 0.18f else 0.12f)
            .build()
        FaceDetection.getClient(options)
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val isProcessingFrame = remember { AtomicBoolean(false) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            runCatching { detector.close() }
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(hasCameraPermission) {
        if (!hasCameraPermission) return@LaunchedEffect

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val cameraProvider = providerFuture.get()
                if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    cameraUnavailable = true
                    statusText = "Aucune caméra frontale détectée sur cet appareil."
                    isErrorState = true
                    return@addListener
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(480, 640),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    val now = System.currentTimeMillis()
                    if (isCompleted ||
                        verifyAttemptLocked ||
                        enrollAttemptLocked ||
                        isCheckingStaticPhoto ||
                        (now - lastAnalyzedMs) < 220L ||
                        !isProcessingFrame.compareAndSet(false, true)
                    ) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    lastAnalyzedMs = now

                    val uprightBitmap = imageProxyToUprightBitmap(imageProxy)
                    if (uprightBitmap == null) {
                        isProcessingFrame.set(false)
                        imageProxy.close()
                        return@setAnalyzer
                    }

                    val inputImage = InputImage.fromBitmap(uprightBitmap, 0)
                    detector.process(inputImage)
                        .addOnSuccessListener(ContextCompat.getMainExecutor(context)) { faces ->
                            when {
                                faces.isEmpty() -> {
                                    verifyMatchStreak = 0
                                    if (mode is FaceScannerMode.Enroll) {
                                        enrollSamples.clear()
                                        enrollNoFaceFrames++
                                        when {
                                            enrollNoFaceFrames >= 24 -> {
                                                enrollAttemptLocked = true
                                                isErrorState = true
                                                statusText = "Échec de détection : aucun visage humain visible dans l'image."
                                            }
                                            enrollNoFaceFrames >= 8 -> {
                                                isErrorState = true
                                                statusText = "Aucun visage humain détecté. Montrez un visage réel face à la caméra."
                                            }
                                            else -> {
                                                isErrorState = false
                                                statusText = "Placez un visage humain dans le cercle"
                                            }
                                        }
                                    } else {
                                        isErrorState = false
                                        statusText = "Placez votre visage dans le cercle"
                                    }
                                }
                                faces.size > 1 -> {
                                    enrollSamples.clear()
                                    isErrorState = true
                                    statusText = "Un seul visage doit apparaître à l'écran"
                                    verifyMatchStreak = 0
                                }
                                else -> {
                                    val face = faces.first()
                                    val quality = if (mode is FaceScannerMode.Enroll) {
                                        FaceRecognitionHelper.evaluateFaceQualityForEnrollment(
                                            face = face,
                                            bitmap = uprightBitmap
                                        )
                                    } else {
                                        FaceRecognitionHelper.evaluateFaceQualityForUnlock(
                                            face = face,
                                            imageWidth = uprightBitmap.width,
                                            imageHeight = uprightBitmap.height
                                        )
                                    }
                                    when (quality) {
                                        FaceRecognitionHelper.FrameQuality.TOO_SMALL -> {
                                            if (mode is FaceScannerMode.Enroll) enrollSamples.clear()
                                            isErrorState = false
                                            statusText = "Approchez légèrement votre visage"
                                            verifyMatchStreak = 0
                                        }
                                        FaceRecognitionHelper.FrameQuality.NOT_CENTERED -> {
                                            if (mode is FaceScannerMode.Enroll) {
                                                enrollSamples.clear()
                                                isErrorState = true
                                                statusText = "Cadrez et centrez bien votre visage dans le cercle"
                                            } else {
                                                isErrorState = false
                                                statusText = "Centrez votre visage dans le cercle"
                                            }
                                            verifyMatchStreak = 0
                                        }
                                        FaceRecognitionHelper.FrameQuality.NOT_FRONTAL -> {
                                            if (mode is FaceScannerMode.Enroll) enrollSamples.clear()
                                            isErrorState = false
                                            statusText = "Regardez droit vers la caméra"
                                            verifyMatchStreak = 0
                                        }
                                        FaceRecognitionHelper.FrameQuality.EYES_CLOSED -> {
                                            if (mode is FaceScannerMode.Enroll) enrollSamples.clear()
                                            isErrorState = false
                                            statusText = "Gardez les yeux ouverts"
                                            verifyMatchStreak = 0
                                        }
                                        FaceRecognitionHelper.FrameQuality.BLURRY -> {
                                            verifyMatchStreak = 0
                                            if (mode is FaceScannerMode.Enroll) {
                                                enrollSamples.clear()
                                                enrollNoFaceFrames++
                                                isErrorState = true
                                                if (enrollNoFaceFrames >= 18) {
                                                    enrollAttemptLocked = true
                                                    statusText = "Image floue : tenez le téléphone bien stable et réessayez."
                                                } else {
                                                    statusText = "Image floue : ne bougez pas pour capturer un portrait net."
                                                }
                                            } else {
                                                isErrorState = false
                                                statusText = "Stabilisez légèrement l'image..."
                                            }
                                        }
                                        FaceRecognitionHelper.FrameQuality.LOW_LIGHTING -> {
                                            verifyMatchStreak = 0
                                            if (mode is FaceScannerMode.Enroll) {
                                                enrollSamples.clear()
                                                enrollNoFaceFrames++
                                                isErrorState = true
                                                if (enrollNoFaceFrames >= 18) {
                                                    enrollAttemptLocked = true
                                                    statusText = "Éclairage insuffisant ou trop sombre : placez-vous dans un endroit éclairé et réessayez."
                                                } else {
                                                    statusText = "Éclairage trop faible : orientez votre visage vers la lumière."
                                                }
                                            } else {
                                                isErrorState = false
                                                statusText = "Analyse du visage en cours..."
                                            }
                                        }
                                        FaceRecognitionHelper.FrameQuality.NOT_A_HUMAN_FACE -> {
                                            verifyMatchStreak = 0
                                            if (mode is FaceScannerMode.Enroll) {
                                                enrollSamples.clear()
                                                enrollNoFaceFrames++
                                                isErrorState = true
                                                if (enrollNoFaceFrames >= 20) {
                                                    enrollAttemptLocked = true
                                                    statusText = "Échec : aucun visage humain net détecté (yeux, nez et bouche requis). Réessayez."
                                                } else {
                                                    statusText = "Visage humain non confirmé : yeux, nez et bouche doivent être bien visibles."
                                                }
                                            } else {
                                                isErrorState = false
                                                statusText = "Alignez entièrement votre visage face à la caméra"
                                            }
                                        }
                                        FaceRecognitionHelper.FrameQuality.OK -> {
                                            val descriptor = FaceRecognitionHelper.extractDescriptor(
                                                bitmap = uprightBitmap,
                                                face = face,
                                                requireEyeLandmarks = mode is FaceScannerMode.Enroll
                                            )
                                            if (descriptor == null) {
                                                if (mode is FaceScannerMode.Enroll) {
                                                    enrollSamples.clear()
                                                    enrollNoFaceFrames++
                                                    isErrorState = true
                                                    if (enrollNoFaceFrames >= 18) {
                                                        enrollAttemptLocked = true
                                                        statusText = "Qualité d'image insuffisante (trop sombre ou floue). Placez-vous à la lumière et réessayez."
                                                    } else {
                                                        statusText = "Image trop sombre ou floue : aucun visage humain net détecté."
                                                    }
                                                }
                                            } else {
                                                when (mode) {
                                                    is FaceScannerMode.Enroll -> {
                                                        enrollNoFaceFrames = 0
                                                        enrollSamples.add(descriptor)
                                                        isErrorState = false
                                                        val progress = enrollSamples.size
                                                        if (progress < 3) {
                                                            statusText = "Visage net détecté ($progress/3)..."
                                                        } else {
                                                            val avg = FaceRecognitionHelper.averageTemplates(enrollSamples.toList())
                                                            if (avg != null) {
                                                                isCompleted = true
                                                                statusText = "Visage humain vérifié et enregistré !"
                                                                onEnrolled(FaceRecognitionHelper.serializeTemplate(avg))
                                                            }
                                                        }
                                                    }
                                                    is FaceScannerMode.Verify -> {
                                                        val score = FaceRecognitionHelper.similarity(descriptor, mode.enrolledTemplate)
                                                        if (score >= FaceRecognitionHelper.UNLOCK_MATCH_THRESHOLD) {
                                                            verifyMatchStreak++
                                                            verifyMismatchCount = 0
                                                            isErrorState = false
                                                            statusText = "Visage reconnu..."
                                                            if (score >= FaceRecognitionHelper.UNLOCK_STRONG_MATCH_THRESHOLD || verifyMatchStreak >= 2) {
                                                                isCompleted = true
                                                                statusText = "Identité confirmée !"
                                                                onVerified()
                                                            }
                                                        } else {
                                                            verifyMatchStreak = 0
                                                            verifyMismatchCount++
                                                            if (verifyMismatchCount >= 36) {
                                                                verifyAttemptLocked = true
                                                                isErrorState = true
                                                                statusText = "Visage non reconnu par Hitrosa"
                                                            } else {
                                                                isErrorState = false
                                                                statusText = "Analyse du visage en cours..."
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        .addOnFailureListener(ContextCompat.getMainExecutor(context)) {
                            isErrorState = true
                            statusText = "Erreur d'analyse faciale"
                        }
                        .addOnCompleteListener {
                            uprightBitmap.recycle()
                            isProcessingFrame.set(false)
                            imageProxy.close()
                        }
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )
            } catch (_: Exception) {
                cameraUnavailable = true
                isErrorState = true
                statusText = "Impossible d'ouvrir la caméra frontale"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            HitrosaScreenTitle(
                text = when (mode) {
                    is FaceScannerMode.Enroll -> "Enregistrer votre visage"
                    is FaceScannerMode.Verify -> "Reconnaissance faciale Hitrosa"
                },
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (mode is FaceScannerMode.Enroll) {
                        "Vérification locale qu'un visage humain réel est visible avant l'enregistrement."
                    } else {
                        "Profil facial local enregistré uniquement dans Hitrosa."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (isCheckingStaticPhoto) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (!hasCameraPermission) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraFront,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Autorisation caméra requise",
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Autoriser la caméra")
                    }
                } else if (cameraUnavailable) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Face,
                            contentDescription = null,
                            tint = appColors.creditText,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                } else {
                    val ringColor = when {
                        isCompleted -> appColors.paidText
                        isErrorState -> appColors.creditText
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(CircleShape)
                            .border(3.dp, ringColor, CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCompleted) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(appColors.paidSolid.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = appColors.onPaidSolid,
                                    modifier = Modifier.size(56.dp)
                                )
                            }
                        }
                    }

                    if (mode is FaceScannerMode.Enroll) {
                        LinearProgressIndicator(
                            progress = { (enrollSamples.size / 3f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = appColors.paidText
                        )
                    }
                }

                if (isErrorState) {
                    Surface(
                        color = appColors.creditContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("face_scanner_error_banner")
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.onCreditContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCompleted) appColors.paidText else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("face_scanner_status")
                    )
                }

                if (verifyAttemptLocked || enrollAttemptLocked) {
                    Button(
                        onClick = {
                            verifyMismatchCount = 0
                            verifyMatchStreak = 0
                            enrollNoFaceFrames = 0
                            enrollSamples.clear()
                            isErrorState = false
                            verifyAttemptLocked = false
                            enrollAttemptLocked = false
                            statusText = if (mode is FaceScannerMode.Enroll) {
                                "Placez un visage humain face à la caméra"
                            } else {
                                "Regardez la caméra pour déverrouiller"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("face_scanner_retry_button")
                    ) {
                        Text("Réessayer")
                    }
                }

                if (mode is FaceScannerMode.Enroll && !isCompleted && !isCheckingStaticPhoto) {
                    OutlinedButton(
                        onClick = {
                            galleryEnrollLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("enroll_face_from_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Depuis une photo")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (mode is FaceScannerMode.Verify) "Utiliser le code PIN" else "Annuler")
            }
        }
    )
}

private fun imageProxyToUprightBitmap(imageProxy: ImageProxy): Bitmap? {
    return try {
        val rawBitmap = imageProxy.toBitmap()
        val rotation = imageProxy.imageInfo.rotationDegrees
        if (rotation == 0) {
            rawBitmap
        } else {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            if (rotated != rawBitmap) rawBitmap.recycle()
            rotated
        }
    } catch (_: Exception) {
        null
    }
}

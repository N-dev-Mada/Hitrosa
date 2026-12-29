package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.FaceRecognitionHelper
import com.example.ui.components.FaceScannerDialog
import com.example.ui.components.FaceScannerMode
import com.example.ui.components.HitrosaScreenTitle
import com.example.ui.theme.appColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun AuthScreen(
    isPinConfigured: Boolean,
    pinLength: Int = 4,
    isFingerprintEnabled: Boolean = false,
    isFaceAuthEnabled: Boolean = false,
    faceTemplateSerialized: String = "",
    onVerifyPin: (String) -> Boolean,
    onAuthenticated: () -> Unit,
    onSetNewPin: (String) -> Unit,
    onSkipSetup: () -> Unit = onAuthenticated,
    enableAutoBiometric: Boolean = false,
    showHeaderLogo: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors

    var enteredPin by remember(isPinConfigured) { mutableStateOf("") }
    var confirmPin by remember(isPinConfigured) { mutableStateOf("") }
    var isSettingUpNewPin by remember(isPinConfigured) { mutableStateOf(!isPinConfigured) }
    var isConfirmingNewPin by remember(isPinConfigured) { mutableStateOf(false) }
    var setupPinLength by remember(isPinConfigured) { mutableStateOf(4) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showFaceScanner by remember { mutableStateOf(false) }

    val activePinLength = if (isSettingUpNewPin) setupPinLength else pinLength.coerceIn(4, 6)

    val enrolledFaceTemplate = remember(faceTemplateSerialized) {
        FaceRecognitionHelper.deserializeTemplate(faceTemplateSerialized)
    }
    val canUseFingerprint = remember(isFingerprintEnabled, isSettingUpNewPin, activity) {
        isFingerprintEnabled && !isSettingUpNewPin && activity != null && BiometricAuthHelper.isAvailable(context)
    }
    val canUseIndependentFaceAuth = isFaceAuthEnabled && enrolledFaceTemplate != null && !isSettingUpNewPin

    fun launchSystemFingerprint() {
        val host = activity ?: return
        BiometricAuthHelper.authenticate(
            activity = host,
            title = "Déverrouiller Hitrosa",
            subtitle = "Touchez le capteur d'empreinte du téléphone",
            negativeButtonText = "Utiliser le code PIN",
            onSuccess = onAuthenticated,
            onError = { msg ->
                if (msg.isNotBlank()) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    val shakeOffset = remember { Animatable(0f) }

    fun triggerShake() {
        scope.launch {
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 400
                    0f at 0
                    -20f at 50
                    20f at 100
                    -15f at 150
                    15f at 200
                    -10f at 250
                    10f at 300
                    0f at 400
                }
            )
        }
    }

    // Auto-launch native fingerprint first (if enabled), otherwise Hitrosa Face ID scanner
    var autoTriggered by remember(isPinConfigured) { mutableStateOf(false) }
    LaunchedEffect(isPinConfigured, canUseFingerprint, canUseIndependentFaceAuth, enableAutoBiometric) {
        if (enableAutoBiometric && !autoTriggered && isPinConfigured) {
            when {
                canUseFingerprint -> {
                    autoTriggered = true
                    launchSystemFingerprint()
                }
                canUseIndependentFaceAuth -> {
                    autoTriggered = true
                    showFaceScanner = true
                }
            }
        }
    }

    fun onDigitPress(digit: String) {
        errorMessage = null
        if (enteredPin.length < activePinLength) {
            val newPin = enteredPin + digit
            enteredPin = newPin

            if (newPin.length == activePinLength) {
                if (isSettingUpNewPin) {
                    if (!isConfirmingNewPin) {
                        // Move to confirm stage
                        confirmPin = newPin
                        enteredPin = ""
                        isConfirmingNewPin = true
                    } else {
                        // Verify confirmation
                        if (newPin == confirmPin) {
                            onSetNewPin(newPin)
                            Toast.makeText(context, "Code PIN de sécurité configuré !", Toast.LENGTH_SHORT).show()
                            onAuthenticated()
                        } else {
                            errorMessage = "Les codes ne correspondent pas"
                            triggerShake()
                            enteredPin = ""
                        }
                    }
                } else {
                    // Check against saved PIN hash
                    if (onVerifyPin(newPin)) {
                        onAuthenticated()
                    } else {
                        errorMessage = "Code PIN incorrect"
                        triggerShake()
                        enteredPin = ""
                    }
                }
            }
        }
    }

    fun onBackspacePress() {
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val minViewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minViewportHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header Section
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 24.dp)
                ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .graphicsLayer { alpha = if (showHeaderLogo) 1f else 0f }
                        .clip(CircleShape)
                        .background(appColors.paidContainer)
                        .border(1.5.dp, appColors.paidText.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hitrosa_logo_1790674724593),
                        contentDescription = "Logo Hitrosa",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                HitrosaScreenTitle(
                    text = "Hitrosa Sécurité",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("auth_header_title")
                )

                Spacer(modifier = Modifier.height(6.dp))

                val subtitle = when {
                    isSettingUpNewPin && !isConfirmingNewPin -> "Créez votre code PIN secret ($setupPinLength chiffres)"
                    isSettingUpNewPin && isConfirmingNewPin -> "Confirmez votre code PIN ($setupPinLength chiffres)"
                    else -> "Saisissez votre code PIN à $activePinLength chiffres pour déverrouiller"
                }

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            // PIN Dots Indicator Section with Shake animation
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            ) {
                if (isSettingUpNewPin && !isConfirmingNewPin) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        listOf(4, 5, 6).forEach { len ->
                            FilterChip(
                                selected = setupPinLength == len,
                                onClick = {
                                    setupPinLength = len
                                    enteredPin = ""
                                    errorMessage = null
                                },
                                label = { Text("$len chiffres") },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("auth_pin_length_$len")
                            )
                        }
                    }
                }

                val dotSize = if (activePinLength > 4) 17.dp else 20.dp
                val dotSpacing = if (activePinLength > 4) 14.dp else 18.dp
                Row(
                    horizontalArrangement = Arrangement.spacedBy(dotSpacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(activePinLength) { index ->
                        val isFilled = index < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(dotSize)
                                .clip(CircleShape)
                                .background(if (isFilled) appColors.paidText else Color.Transparent)
                                .border(
                                    width = 2.dp,
                                    color = if (isFilled) appColors.paidText else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                AnimatedVisibility(visible = errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.creditText,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .testTag("auth_error_message")
                    )
                }
            }

            // Numeric Keypad & Biometric
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (canUseFingerprint && canUseIndependentFaceAuth) {
                    Surface(
                        onClick = { showFaceScanner = true },
                        shape = RoundedCornerShape(999.dp),
                        color = appColors.paidContainer,
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .testTag("auth_face_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_face_id),
                                contentDescription = "Reconnaissance faciale Hitrosa",
                                tint = appColors.paidText,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Reconnaissance faciale",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.onPaidContainer
                            )
                        }
                    }
                }

                val keys = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("BIO", "0", "DEL")
                )

                keys.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "BIO" -> {
                                    when {
                                        canUseFingerprint -> {
                                            IconButton(
                                                onClick = { launchSystemFingerprint() },
                                                modifier = Modifier
                                                    .size(68.dp)
                                                    .testTag("auth_fingerprint_button")
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_face_id),
                                                    contentDescription = "Déverrouiller par biométrie / Face ID",
                                                    tint = appColors.paidText,
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .testTag("auth_biometric_face_icon")
                                                )
                                            }
                                        }
                                        canUseIndependentFaceAuth -> {
                                            IconButton(
                                                onClick = { showFaceScanner = true },
                                                modifier = Modifier
                                                    .size(68.dp)
                                                    .testTag("auth_face_button")
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_face_id),
                                                    contentDescription = "Reconnaissance faciale Hitrosa",
                                                    tint = appColors.paidText,
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .testTag("auth_biometric_face_icon")
                                                )
                                            }
                                        }
                                        else -> {
                                            Spacer(modifier = Modifier.size(68.dp))
                                        }
                                    }
                                }

                                "DEL" -> {
                                    IconButton(
                                        onClick = { onBackspacePress() },
                                        modifier = Modifier.size(68.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                                            contentDescription = "Effacer",
                                            tint = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }

                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            .testTag("pin_key_$key")
                                            .clickable { onDigitPress(key) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // First time skip option only if PIN has never been configured
                if (!isPinConfigured && isSettingUpNewPin) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = onSkipSetup,
                        modifier = Modifier.testTag("auth_skip_button")
                    ) {
                        Text(
                            text = "Configurer plus tard (Passer)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        }
    }

    if (showFaceScanner && enrolledFaceTemplate != null) {
        FaceScannerDialog(
            mode = FaceScannerMode.Verify(enrolledTemplate = enrolledFaceTemplate),
            onDismiss = { showFaceScanner = false },
            onVerified = {
                showFaceScanner = false
                onAuthenticated()
            }
        )
    }
}

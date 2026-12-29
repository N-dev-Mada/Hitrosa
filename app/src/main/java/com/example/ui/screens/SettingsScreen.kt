package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricAvailability
import com.example.data.util.MadagascarPhoneFormatter
import com.example.ui.components.FaceScannerDialog
import com.example.ui.components.FaceScannerMode
import com.example.ui.components.HitrosaScreenTitle
import com.example.ui.components.ImageHelper
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: CarnetViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors

    val shopName by viewModel.shopName.collectAsStateWithLifecycle()
    val shopPhone by viewModel.shopPhone.collectAsStateWithLifecycle()
    val shopFacebook by viewModel.shopFacebook.collectAsStateWithLifecycle()
    val shopLogoUri by viewModel.shopLogoUri.collectAsStateWithLifecycle()

    val isPinEnabled by viewModel.isSecurityPinEnabled.collectAsStateWithLifecycle()
    val isPinConfigured by viewModel.isPinConfigured.collectAsStateWithLifecycle()
    val pinLength by viewModel.pinLength.collectAsStateWithLifecycle()
    val isFingerprintEnabled by viewModel.isFingerprintEnabled.collectAsStateWithLifecycle()
    val isFaceAuthEnabled by viewModel.isFaceAuthEnabled.collectAsStateWithLifecycle()
    val isFaceConfigured by viewModel.isFaceConfigured.collectAsStateWithLifecycle()
    val isCinRequired by viewModel.isCinRequired.collectAsStateWithLifecycle()

    var biometricAvailability by remember {
        mutableStateOf(BiometricAuthHelper.checkAvailability(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricAvailability = BiometricAuthHelper.checkAvailability(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
    val darkModePref by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val isDarkTheme = darkModePref ?: isSystemInDarkTheme()

    var editShopName by remember(shopName) { mutableStateOf(shopName) }
    val formattedInitialPhone = remember(shopPhone) {
        MadagascarPhoneFormatter.formatPhoneInput(shopPhone)
    }
    var editShopPhoneField by remember(shopPhone) {
        mutableStateOf(
            TextFieldValue(
                text = formattedInitialPhone,
                selection = TextRange(formattedInitialPhone.length)
            )
        )
    }
    var editShopFacebook by remember(shopFacebook) { mutableStateOf(shopFacebook) }

    val hasFrontCamera = remember(context) {
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FRONT) ||
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)
    }

    // Dialog state for modifying PIN
    var showPinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    // Dialog state for independent Hitrosa Face enrollment
    var showFaceEnrollDialog by remember { mutableStateOf(false) }

    // Dialog state for purging data
    var showPurgeConfirmDialog by remember { mutableStateOf(false) }
    var isPurging by remember { mutableStateOf(false) }

    // Logo image picker
    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    ImageHelper.saveUriToFile(context, uri, "shop_logo")
                }
                if (savedPath != null) {
                    viewModel.updateShopLogo(savedPath)
                    Toast.makeText(context, "Logo du commerce mis à jour !", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    HitrosaScreenTitle(
                        text = "Paramètres",
                        modifier = Modifier.testTag("settings_header_title")
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setDarkMode(!isDarkTheme)
                        },
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                            contentDescription = if (isDarkTheme) {
                                "Mode sombre activé, basculer vers le mode clair"
                            } else {
                                "Mode clair activé, basculer vers le mode sombre"
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("settings_lazy_column"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ==================================================================
            // SECTION 1 : PARAMÈTRES DU COMMERCE
            // ==================================================================
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.5.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SettingsSectionHeader(
                            icon = Icons.Outlined.Info,
                            title = "Informations"
                        )

                        // Logo du commerce centré + statut aligné juste en dessous
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            IconButton(
                                onClick = {
                                    logoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .testTag("shop_logo_picker_button")
                            ) {
                                if (!shopLogoUri.isNullOrBlank() && File(shopLogoUri!!).exists()) {
                                    AsyncImage(
                                        model = File(shopLogoUri!!),
                                        contentDescription = "Logo du commerce",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AddPhotoAlternate,
                                        contentDescription = "Choisir le logo de la boutique",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = if (!shopLogoUri.isNullOrBlank() && File(shopLogoUri!!).exists()) "Logo enregistré" else "Aucun logo défini",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = editShopName,
                            onValueChange = { editShopName = it },
                            label = { Text("Nom") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shop_name_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val detectedOperator = MadagascarPhoneFormatter.detectOperator(editShopPhoneField.text)
                        OutlinedTextField(
                            value = editShopPhoneField,
                            onValueChange = { incoming ->
                                val formatted = MadagascarPhoneFormatter.formatPhoneInput(
                                    rawInput = incoming.text,
                                    previousFormatted = editShopPhoneField.text
                                )
                                editShopPhoneField = TextFieldValue(
                                    text = formatted,
                                    selection = TextRange(formatted.length)
                                )
                            },
                            label = { Text("Téléphone") },
                            placeholder = { Text("+261 38 70 233 67") },
                            supportingText = if (detectedOperator != null) {
                                {
                                    Text(text = "Format Madagascar • Opérateur : $detectedOperator")
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shop_phone_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = editShopFacebook,
                            onValueChange = { editShopFacebook = it },
                            label = { Text("Facebook") },
                            placeholder = { Text("ex: fb.com/maboutique") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shop_facebook_input")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.updateSettings(
                                    name = editShopName.trim(),
                                    phone = editShopPhoneField.text.trim(),
                                    facebook = editShopFacebook.trim()
                                )
                                Toast.makeText(context, "Paramètres du commerce enregistrés !", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(imageVector = Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enregistrer les modifications")
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Badge,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Numéro CIN",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Switch(
                                checked = isCinRequired,
                                onCheckedChange = { required ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setCinRequired(required)
                                    Toast.makeText(
                                        context,
                                        if (required) "CIN obligatoire activé" else "CIN facultatif",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.testTag("settings_cin_required_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = appColors.paidSolid,
                                    checkedThumbColor = appColors.onPaidSolid
                                )
                            )
                        }
                    }
                }
            }

            // ==================================================================
            // SECTION 2 : SÉCURITÉ
            // ==================================================================
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.5.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SettingsSectionHeader(
                            icon = Icons.Outlined.Shield,
                            title = "Sécurité"
                        )

                        // Protection par code PIN (4 à 6 chiffres)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Pin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Protection par Code PIN",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Switch(
                                checked = isPinEnabled,
                                onCheckedChange = { enable ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (enable && !isPinConfigured) {
                                        newPinInput = ""
                                        confirmPinInput = ""
                                        pinError = null
                                        showPinDialog = true
                                    } else {
                                        viewModel.toggleSecurityPinEnabled(enable)
                                    }
                                },
                                modifier = Modifier.testTag("settings_pin_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = appColors.paidSolid,
                                    checkedThumbColor = appColors.onPaidSolid
                                )
                            )
                        }

                        // Bouton modifier le code PIN
                        if (isPinEnabled || isPinConfigured) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    newPinInput = ""
                                    confirmPinInput = ""
                                    pinError = null
                                    showPinDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_pin_edit_button")
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isPinConfigured) "Modifier le code PIN" else "Définir le code PIN")
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Option 1 : Empreinte digitale native du système Android
                        val fingerprintReady = biometricAvailability == BiometricAvailability.AVAILABLE
                        val fingerprintSubtitle = when {
                            biometricAvailability == BiometricAvailability.NO_HARDWARE ->
                                "Aucun capteur d'empreinte détecté sur cet appareil"
                            biometricAvailability == BiometricAvailability.NONE_ENROLLED ->
                                "Aucune empreinte enregistrée dans les paramètres du téléphone"
                            biometricAvailability == BiometricAvailability.UNAVAILABLE ->
                                "Capteur biométrique indisponible actuellement"
                            !isPinConfigured ->
                                "Définissez d'abord un code PIN (4 à 6 chiffres)"
                            !isPinEnabled ->
                                "Activez d'abord la protection par Code PIN"
                            isFingerprintEnabled ->
                                "Activée • Empreintes enregistrées du téléphone"
                            else ->
                                "Utiliser l'empreinte du téléphone pour déverrouiller"
                        }
                        val fingerprintSubtitleColor = when {
                            !fingerprintReady || !isPinConfigured || !isPinEnabled -> appColors.warningText
                            isFingerprintEnabled -> appColors.paidText
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = null,
                                    tint = if (isFingerprintEnabled && fingerprintReady && isPinEnabled) appColors.paidText else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Empreinte digitale",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = fingerprintSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = fingerprintSubtitleColor
                                    )
                                }
                            }

                            Switch(
                                checked = isFingerprintEnabled && isPinConfigured && isPinEnabled && fingerprintReady,
                                onCheckedChange = { enable ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!enable) {
                                        viewModel.toggleFingerprintEnabled(false)
                                        Toast.makeText(context, "Empreinte digitale désactivée", Toast.LENGTH_SHORT).show()
                                    } else {
                                        when {
                                            biometricAvailability == BiometricAvailability.NO_HARDWARE ||
                                                biometricAvailability == BiometricAvailability.UNAVAILABLE -> {
                                                Toast.makeText(
                                                    context,
                                                    "Aucun capteur d'empreinte disponible sur cet appareil.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            biometricAvailability == BiometricAvailability.NONE_ENROLLED -> {
                                                Toast.makeText(
                                                    context,
                                                    "Ajoutez d'abord une empreinte dans les paramètres de votre téléphone.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            !isPinConfigured -> {
                                                Toast.makeText(
                                                    context,
                                                    "Définissez d'abord un code PIN (4 à 6 chiffres).",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                newPinInput = ""
                                                confirmPinInput = ""
                                                pinError = null
                                                showPinDialog = true
                                            }
                                            !isPinEnabled -> {
                                                Toast.makeText(
                                                    context,
                                                    "Activez d'abord la protection par Code PIN ci-dessus.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            else -> {
                                                val host = context as? FragmentActivity
                                                if (host != null) {
                                                    BiometricAuthHelper.authenticate(
                                                        activity = host,
                                                        title = "Activer l'empreinte digitale",
                                                        subtitle = "Confirmez avec l'empreinte enregistrée sur ce téléphone",
                                                        negativeButtonText = "Annuler",
                                                        onSuccess = {
                                                            viewModel.toggleFingerprintEnabled(true)
                                                            Toast.makeText(context, "Déverrouillage par empreinte activé !", Toast.LENGTH_SHORT).show()
                                                        },
                                                        onError = { msg ->
                                                            if (msg.isNotBlank()) {
                                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    )
                                                } else {
                                                    viewModel.toggleFingerprintEnabled(true)
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("fingerprint_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = appColors.paidSolid,
                                    checkedThumbColor = appColors.onPaidSolid
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Option 2 : Reconnaissance faciale indépendante Hitrosa (CameraX + ML Kit)
                        val faceSubtitle = when {
                            !hasFrontCamera ->
                                "Aucune caméra disponible sur cet appareil"
                            !isPinConfigured ->
                                "Définissez d'abord un code PIN (4 à 6 chiffres)"
                            !isPinEnabled ->
                                "Activez d'abord la protection par Code PIN"
                            isFaceAuthEnabled && isFaceConfigured ->
                                "Activée • Profil facial Hitrosa indépendant"
                            isFaceConfigured ->
                                "Profil enregistré dans Hitrosa (désactivé)"
                            else ->
                                "Indépendante du téléphone • Enregistrer votre visage"
                        }
                        val faceSubtitleColor = when {
                            !hasFrontCamera || !isPinConfigured || !isPinEnabled -> appColors.warningText
                            isFaceAuthEnabled && isFaceConfigured -> appColors.paidText
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Face,
                                    contentDescription = null,
                                    tint = if (isFaceAuthEnabled && isFaceConfigured && isPinEnabled) appColors.paidText else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Reconnaissance faciale",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = faceSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = faceSubtitleColor
                                    )
                                }
                            }

                            Switch(
                                checked = isFaceAuthEnabled && isFaceConfigured && isPinConfigured && isPinEnabled,
                                onCheckedChange = { enable ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!enable) {
                                        viewModel.toggleFaceAuthEnabled(false)
                                        Toast.makeText(context, "Reconnaissance faciale désactivée", Toast.LENGTH_SHORT).show()
                                    } else {
                                        when {
                                            !hasFrontCamera -> {
                                                Toast.makeText(
                                                    context,
                                                    "Aucune caméra frontale disponible pour la reconnaissance faciale.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            !isPinConfigured -> {
                                                Toast.makeText(
                                                    context,
                                                    "Définissez d'abord un code PIN (4 à 6 chiffres).",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                                newPinInput = ""
                                                confirmPinInput = ""
                                                pinError = null
                                                showPinDialog = true
                                            }
                                            !isPinEnabled -> {
                                                Toast.makeText(
                                                    context,
                                                    "Activez d'abord la protection par Code PIN ci-dessus.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            isFaceConfigured -> {
                                                viewModel.toggleFaceAuthEnabled(true)
                                                Toast.makeText(context, "Reconnaissance faciale Hitrosa activée !", Toast.LENGTH_SHORT).show()
                                            }
                                            else -> {
                                                showFaceEnrollDialog = true
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("face_auth_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = appColors.paidSolid,
                                    checkedThumbColor = appColors.onPaidSolid
                                )
                            )
                        }

                        if (isPinConfigured && isPinEnabled && hasFrontCamera) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFaceEnrollDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enroll_face_button")
                            ) {
                                Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isFaceConfigured) "Ré-enregistrer mon visage Hitrosa" else "Enregistrer mon visage Hitrosa")
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Bouton Verrouiller maintenant
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.lockApp()
                                Toast.makeText(context, "Application verrouillée !", Toast.LENGTH_SHORT).show()
                            },
                            enabled = isPinEnabled && isPinConfigured,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (isPinEnabled && isPinConfigured) "Verrouiller l'application maintenant"
                                else "Activez un code PIN pour verrouiller"
                            )
                        }
                    }
                }
            }

            // ==================================================================
            // SECTION 3 : SAUVEGARDE
            // ==================================================================
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.5.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SettingsSectionHeader(
                            icon = Icons.Outlined.Storage,
                            title = "Données"
                        )

                        // Statut de scellement (lecture seule, bouton Vérifier supprimé)
                        val isValid = auditReport?.isChainValid ?: true
                        Surface(
                            color = if (isValid) appColors.paidContainer else appColors.creditContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isValid) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (isValid) appColors.paidText else appColors.creditText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isValid) "Intégrité du registre vérifiée" else "Alerte : Altération détectée",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isValid) appColors.onPaidContainer else appColors.onCreditContainer
                                    )
                                    Text(
                                        text = "${auditReport?.totalBlocks ?: 0} blocs enregistrés",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Bouton Export JSON
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    try {
                                        val jsonString = viewModel.exportLedgerJson()
                                        val file = withContext(Dispatchers.IO) {
                                            val fileName = "Hitrosa_Backup_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())}.json"
                                            val outFile = File(context.filesDir, fileName)
                                            FileOutputStream(outFile).use { out ->
                                                out.write(jsonString.toByteArray(Charsets.UTF_8))
                                            }
                                            outFile
                                        }

                                        val contentUri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )

                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_STREAM, contentUri)
                                            putExtra(Intent.EXTRA_SUBJECT, "Sauvegarde du registre Hitrosa")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, "Exporter la sauvegarde"))
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                        Toast.makeText(context, "Erreur lors de l'export", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Exporter la Sauvegarde (JSON)")
                        }

                        // Zone de réinitialisation complète
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "ZONE DE RÉINITIALISATION",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = appColors.creditText
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showPurgeConfirmDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = appColors.creditText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_all_data_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Effacer les données", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // ==================================================================
            // SECTION 4 : CRÉATEUR (Design créatif et minimaliste)
            // ==================================================================
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                ) {
                    val openCreatorGithub: () -> Unit = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val intent = Intent(Intent.ACTION_VIEW, "https://github.com/N-dev-Mada".toUri())
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                "Impossible d'ouvrir le navigateur : https://github.com/N-dev-Mada",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    val avatarInteraction = remember { MutableInteractionSource() }
                    val avatarPressed by avatarInteraction.collectIsPressedAsState()
                    val avatarHovered by avatarInteraction.collectIsHoveredAsState()
                    val avatarScale by animateFloatAsState(
                        targetValue = when {
                            avatarPressed -> 0.94f
                            avatarHovered -> 1.05f
                            else -> 1f
                        },
                        animationSpec = tween(durationMillis = 120),
                        label = "CreatorAvatarScale"
                    )

                    val nameInteraction = remember { MutableInteractionSource() }
                    val namePressed by nameInteraction.collectIsPressedAsState()
                    val nameHovered by nameInteraction.collectIsHoveredAsState()
                    val nameScale by animateFloatAsState(
                        targetValue = when {
                            namePressed -> 0.96f
                            nameHovered -> 1.03f
                            else -> 1f
                        },
                        animationSpec = tween(durationMillis = 120),
                        label = "CreatorNameScale"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .graphicsLayer {
                                    scaleX = avatarScale
                                    scaleY = avatarScale
                                }
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(appColors.paidText, MaterialTheme.colorScheme.primary)
                                    )
                                )
                                .clickable(
                                    interactionSource = avatarInteraction,
                                    indication = ripple(),
                                    role = Role.Button,
                                    onClickLabel = "Ouvrir le profil GitHub de N-dev-Mada",
                                    onClick = openCreatorGithub
                                )
                                .padding(2.5.dp)
                                .testTag("creator_avatar_link"),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_avatar_ndev_1790677090108),
                                contentDescription = "Avatar de N-dev-Mada (Ouvrir GitHub)",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .graphicsLayer {
                                    scaleX = nameScale
                                    scaleY = nameScale
                                }
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (nameHovered || namePressed) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .clickable(
                                    interactionSource = nameInteraction,
                                    indication = ripple(),
                                    role = Role.Button,
                                    onClickLabel = "Ouvrir le GitHub N-dev-Mada",
                                    onClick = openCreatorGithub
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("creator_name_link"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "N-dev-Mada",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (nameHovered || namePressed) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        CreatorTypewriterText()

                        Spacer(modifier = Modifier.height(10.dp))

                        Surface(
                            color = appColors.paidContainer,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, appColors.paidText.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = "Made in Madagascar 🇲🇬",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.onPaidContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Hitrosa v1.0.0 • Hors-ligne",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    // Modal Dialog épuré : Définir / Modifier le Code PIN (4 à 6 chiffres)
    if (showPinDialog) {
        val isValidPinLength = newPinInput.length in 4..6
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = {
                Text(
                    text = "Code PIN",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = {
                            if (it.length <= 6 && it.all { char -> char.isDigit() }) {
                                newPinInput = it
                                pinError = null
                            }
                        },
                        label = { Text("Code (4 à 6 chiffres)") },
                        trailingIcon = {
                            Text(
                                text = "${newPinInput.length}/6",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isValidPinLength) appColors.paidText else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_pin_input")
                    )

                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = {
                            if (it.length <= 6 && it.all { char -> char.isDigit() }) {
                                confirmPinInput = it
                                pinError = null
                            }
                        },
                        label = { Text("Confirmer") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_pin_confirm_input")
                    )

                    if (pinError != null) {
                        Text(
                            text = pinError!!,
                            color = appColors.creditText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("settings_pin_error")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPinInput.length !in 4..6 || !newPinInput.all { it.isDigit() }) {
                            pinError = "4 à 6 chiffres requis"
                            return@Button
                        }
                        if (newPinInput != confirmPinInput) {
                            pinError = "Codes différents"
                            return@Button
                        }
                        viewModel.setSecurityPin(newPinInput)
                        showPinDialog = false
                        Toast.makeText(context, "Code PIN enregistré", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("settings_pin_save_button")
                ) {
                    Text("Valider")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    // Modal Dialog: Confirmation de Purge intégrale
    if (showPurgeConfirmDialog) {
        AlertDialog(
            onDismissRequest = { if (!isPurging) showPurgeConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = appColors.creditText,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text("Effacer toutes les données ?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "Cette action réinitialisera l'application à son état d'usine : clients, crédits, transactions, photos, signatures, logo de la boutique et préférences (nom, téléphone, Facebook, code PIN, biométrie) seront définitivement supprimés. Cette opération est irréversible.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isPurging = true
                        viewModel.clearAllData {
                            isPurging = false
                            showPurgeConfirmDialog = false
                            Toast.makeText(context, "Toutes les données ont été effacées.", Toast.LENGTH_LONG).show()
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.creditSolid,
                        contentColor = appColors.onCreditSolid
                    ),
                    shape = RoundedCornerShape(10.dp),
                    enabled = !isPurging
                ) {
                    if (isPurging) {
                        CircularProgressIndicator(color = appColors.onCreditSolid, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Suppression...")
                    } else {
                        Text("Oui, tout effacer")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPurgeConfirmDialog = false },
                    enabled = !isPurging
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    // Modal Dialog: Enregistrement du profil facial indépendant Hitrosa
    if (showFaceEnrollDialog) {
        FaceScannerDialog(
            mode = FaceScannerMode.Enroll,
            onDismiss = { showFaceEnrollDialog = false },
            onEnrolled = { template ->
                viewModel.enrollFaceProfile(template)
                showFaceEnrollDialog = false
                Toast.makeText(
                    context,
                    "Visage Hitrosa enregistré et activé !",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(containerColor)
                    .border(1.dp, accentColor.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 12.dp, bottom = 14.dp),
            thickness = 0.8.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    }
}

@Composable
private fun CreatorTypewriterText(
    modifier: Modifier = Modifier
) {
    val roles = remember {
        listOf(
            "Créateur de Hitrosa",
            "Développeur Full-Stack",
            "Application Web",
            "Application Mobile",
            "Application Desktop"
        )
    }
    var typedText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        var index = 0
        while (true) {
            val target = roles[index]
            for (i in 1..target.length) {
                typedText = target.substring(0, i)
                delay(55L)
            }
            delay(1450L)
            for (i in target.length - 1 downTo 0) {
                typedText = target.substring(0, i)
                delay(28L)
            }
            delay(260L)
            index = (index + 1) % roles.size
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "typewriterCursor")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorBlink"
    )

    Row(
        modifier = modifier
            .height(22.dp)
            .testTag("creator_typewriter_text"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = typedText,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "|",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 1.dp)
                .alpha(cursorAlpha)
        )
    }
}

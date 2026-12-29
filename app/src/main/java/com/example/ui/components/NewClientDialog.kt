package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.Client
import com.example.data.util.ClientTextFormatter
import com.example.data.util.MadagascarPhoneFormatter
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale

private enum class PhotoSlot(val filePrefix: String) {
    CLIENT("client_photo"),
    CIN_RECTO("client_cin_recto"),
    CIN_VERSO("client_cin_verso")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewClientDialog(
    viewModel: CarnetViewModel,
    currency: String = "Ar",
    onDismiss: () -> Unit,
    onClientCreated: (Client) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appColors = MaterialTheme.appColors
    val scope = rememberCoroutineScope()
    val isCinRequired by viewModel.isCinRequired.collectAsStateWithLifecycle()
    val numberFormatter = remember { NumberFormat.getNumberInstance(Locale.FRANCE) }

    // Champs texte dans l'ordre
    var nomField by remember { mutableStateOf(TextFieldValue("")) }
    var prenomField by remember { mutableStateOf(TextFieldValue("")) }
    var telephoneField by remember { mutableStateOf(TextFieldValue("")) }
    var adresseField by remember { mutableStateOf(TextFieldValue("")) }
    var plafondInput by remember { mutableStateOf("") }
    var remarque by remember { mutableStateOf("") }
    var showCinInfo by remember { mutableStateOf(false) }

    // Photos justificatives
    var photoUri by remember { mutableStateOf<String?>(null) }
    var cinRectoUri by remember { mutableStateOf<String?>(null) }
    var cinVersoUri by remember { mutableStateOf<String?>(null) }

    var activePhotoSlot by remember { mutableStateOf(PhotoSlot.CLIENT) }
    var pendingCameraSlot by remember { mutableStateOf<PhotoSlot?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun assignPhotoPath(slot: PhotoSlot, path: String?) {
        if (path == null) return
        validationError = null
        when (slot) {
            PhotoSlot.CLIENT -> photoUri = path
            PhotoSlot.CIN_RECTO -> cinRectoUri = path
            PhotoSlot.CIN_VERSO -> cinVersoUri = path
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        val slot = activePhotoSlot
        if (bitmap != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    ImageHelper.saveBitmapToFile(context, bitmap, slot.filePrefix)
                }
                assignPhotoPath(slot, savedPath)
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val slot = activePhotoSlot
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    ImageHelper.saveUriToFile(context, uri, slot.filePrefix)
                }
                assignPhotoPath(slot, savedPath)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        val slot = pendingCameraSlot
        pendingCameraSlot = null
        if (isGranted && slot != null) {
            activePhotoSlot = slot
            cameraLauncher.launch()
        } else {
            Toast.makeText(context, "Permission caméra requise pour prendre une photo", Toast.LENGTH_LONG).show()
        }
    }

    fun launchCamera(slot: PhotoSlot) {
        activePhotoSlot = slot
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraLauncher.launch()
        } else {
            pendingCameraSlot = slot
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchGallery(slot: PhotoSlot) {
        activePhotoSlot = slot
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val clientOperator = MadagascarPhoneFormatter.detectOperator(telephoneField.text)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header épuré
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HitrosaScreenTitle(
                        text = "Nouveau Client",
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("new_client_dialog_title")
                    )

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Fermer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Formulaire fluide et continu
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Nom & 2. Prénoms
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LabeledFormField(
                            label = "Nom",
                            required = true,
                            value = nomField,
                            onValueChange = { incoming ->
                                nomField = ClientTextFormatter.applyFormatted(incoming, ClientTextFormatter::formatNom)
                                validationError = null
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            fieldTestTag = "new_client_nom_input",
                            modifier = Modifier.weight(1f)
                        )

                        LabeledFormField(
                            label = "Prénoms",
                            required = true,
                            value = prenomField,
                            onValueChange = { incoming ->
                                prenomField = ClientTextFormatter.applyFormatted(incoming, ClientTextFormatter::formatPrenoms)
                                validationError = null
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            fieldTestTag = "new_client_prenom_input",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // 3. Téléphone
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FieldLabelText(label = "Téléphone", required = true)
                            if (clientOperator != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = clientOperator,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = telephoneField,
                            onValueChange = { incoming ->
                                validationError = null
                                val formatted = MadagascarPhoneFormatter.formatPhoneInput(
                                    rawInput = incoming.text,
                                    previousFormatted = telephoneField.text
                                )
                                telephoneField = TextFieldValue(
                                    text = formatted,
                                    selection = TextRange(formatted.length)
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = minimalistTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_client_phone_input")
                        )
                    }

                    // 4. Adresse
                    LabeledFormField(
                        label = "Adresse",
                        required = true,
                        value = adresseField,
                        onValueChange = { incoming ->
                            adresseField = ClientTextFormatter.applyFormatted(incoming, ClientTextFormatter::formatAdresse)
                            validationError = null
                        },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        fieldTestTag = "new_client_address_input",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 5. Plafond (vide par défaut, suggestions rapides + saisie manuelle)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LabeledFormField(
                            label = "Plafond",
                            required = true,
                            value = plafondInput,
                            onValueChange = { raw ->
                                validationError = null
                                plafondInput = raw.filter { it.isDigit() }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            trailingIcon = {
                                Text(
                                    text = currency,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 14.dp)
                                )
                            },
                            fieldTestTag = "new_client_plafond_input",
                            modifier = Modifier.fillMaxWidth()
                        )

                        val quickPlafonds = listOf(5_000L, 10_000L, 100_000L, 1_000_000L)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            quickPlafonds.forEach { preset ->
                                val presetStr = preset.toString()
                                val selected = plafondInput == presetStr
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        plafondInput = presetStr
                                        validationError = null
                                    },
                                    label = {
                                        Text(
                                            text = "${numberFormatter.format(preset)} $currency",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("plafond_chip_$preset")
                                )
                            }
                        }
                    }

                    // 6. Remarque (champ facultatif)
                    LabeledFormField(
                        label = "Remarque",
                        required = false,
                        optionalHint = "Facultatif",
                        value = remarque,
                        onValueChange = { remarque = it },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        fieldTestTag = "new_client_remarque_input",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Photo du client
                    Spacer(modifier = Modifier.height(2.dp))
                    ClientPhotoRowCard(
                        title = "Photo du client",
                        photoPath = photoUri,
                        onCameraClick = { launchCamera(PhotoSlot.CLIENT) },
                        onGalleryClick = { launchGallery(PhotoSlot.CLIENT) }
                    )

                    // Info discrète au-dessus des pièces CIN
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedVisibility(
                                visible = showCinInfo,
                                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Surface(
                                    color = appColors.infoContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .widthIn(max = 260.dp)
                                        .testTag("cin_info_message")
                                ) {
                                    Text(
                                        text = "L'obligation du CIN peut être activée ou désactivée dans les « Paramètres ».",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            if (!showCinInfo && !isCinRequired) {
                                Text(
                                    text = "Facultatif",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }

                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showCinInfo = !showCinInfo
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("cin_info_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "Information sur l'obligation du CIN",
                                    tint = if (showCinInfo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // CIN Recto & CIN Verso (côte à côte)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CinPhotoSlotCard(
                                title = "CIN Recto",
                                required = isCinRequired,
                                photoPath = cinRectoUri,
                                onCameraClick = { launchCamera(PhotoSlot.CIN_RECTO) },
                                onGalleryClick = { launchGallery(PhotoSlot.CIN_RECTO) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cin_recto_card")
                            )

                            CinPhotoSlotCard(
                                title = "CIN Verso",
                                required = isCinRequired,
                                photoPath = cinVersoUri,
                                onCameraClick = { launchCamera(PhotoSlot.CIN_VERSO) },
                                onGalleryClick = { launchGallery(PhotoSlot.CIN_VERSO) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cin_verso_card")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }

                AnimatedVisibility(visible = validationError != null) {
                    Surface(
                        color = appColors.creditContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = appColors.onCreditContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Barre d'actions
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("new_client_cancel_button")
                    ) {
                        Text("Annuler")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val plafond = plafondInput.toLongOrNull() ?: 0L
                            val formattedNom = ClientTextFormatter.formatNom(nomField.text.trim())
                            val formattedPrenom = ClientTextFormatter.formatPrenoms(prenomField.text.trim())
                            val formattedAdresse = ClientTextFormatter.formatAdresse(adresseField.text.trim())
                            val err = when {
                                formattedNom.isBlank() -> "Le nom est obligatoire."
                                formattedPrenom.isBlank() -> "Les prénoms sont obligatoires."
                                telephoneField.text.isBlank() -> "Le numéro de téléphone est obligatoire."
                                formattedAdresse.isBlank() -> "L'adresse est obligatoire."
                                plafond <= 0L -> "Le plafond de crédit est obligatoire."
                                photoUri.isNullOrBlank() -> "La photo du client est obligatoire."
                                isCinRequired && cinRectoUri.isNullOrBlank() -> "La photo CIN Recto est obligatoire."
                                isCinRequired && cinVersoUri.isNullOrBlank() -> "La photo CIN Verso est obligatoire."
                                else -> null
                            }

                            if (err != null) {
                                validationError = err
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            viewModel.createClient(
                                nom = formattedNom,
                                prenom = formattedPrenom,
                                telephone = telephoneField.text.trim(),
                                residence = formattedAdresse,
                                cin = null,
                                matricule = null,
                                plafondCredit = plafond,
                                note = remarque,
                                photoUri = photoUri,
                                photoCinUri = cinRectoUri,
                                photoCinVersoUri = cinVersoUri,
                                empreinteUri = null,
                                onSuccess = { created ->
                                    Toast.makeText(context, "Client ${created.nomComplet} enregistré !", Toast.LENGTH_SHORT).show()
                                    onClientCreated(created)
                                    onDismiss()
                                },
                                onError = { apiErr ->
                                    validationError = apiErr
                                    Toast.makeText(context, apiErr, Toast.LENGTH_LONG).show()
                                }
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 11.dp),
                        modifier = Modifier.testTag("new_client_submit_button")
                    ) {
                        Text(
                            text = "Enregistrer",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldLabelText(
    label: String,
    required: Boolean
) {
    val appColors = MaterialTheme.appColors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (required) {
            Text(
                text = " *",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = appColors.creditText
            )
        }
    }
}

@Composable
private fun minimalistTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
)

@Composable
private fun LabeledFormField(
    label: String,
    required: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    optionalHint: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
    fieldTestTag: String? = null
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FieldLabelText(label = label, required = required)
            if (optionalHint != null) {
                Text(
                    text = optionalHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            trailingIcon = trailingIcon,
            shape = RoundedCornerShape(12.dp),
            colors = minimalistTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )
    }
}

@Composable
private fun LabeledFormField(
    label: String,
    required: Boolean,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    optionalHint: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
    fieldTestTag: String? = null
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FieldLabelText(label = label, required = required)
            if (optionalHint != null) {
                Text(
                    text = optionalHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            trailingIcon = trailingIcon,
            shape = RoundedCornerShape(12.dp),
            colors = minimalistTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )
    }
}

@Composable
private fun ClientPhotoRowCard(
    title: String,
    photoPath: String?,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val hasValidFile = !photoPath.isNullOrBlank() && File(photoPath).exists()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasValidFile) appColors.paidText.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("client_photo_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasValidFile) appColors.paidContainer else MaterialTheme.colorScheme.surfaceContainer
                    )
                    .border(
                        width = 1.dp,
                        color = if (hasValidFile) appColors.paidText else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (hasValidFile) {
                    AsyncImage(
                        model = File(photoPath!!),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                FieldLabelText(label = title, required = true)
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasValidFile) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = appColors.paidText,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Photo ajoutée",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.paidText
                        )
                    } else {
                        Text(
                            text = "Portrait requis",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PhotoActionPillButton(
                    icon = Icons.Default.CameraAlt,
                    label = "Caméra",
                    onClick = onCameraClick
                )
                PhotoActionPillButton(
                    icon = Icons.Default.PhotoLibrary,
                    label = "Galerie",
                    onClick = onGalleryClick
                )
            }
        }
    }
}

@Composable
private fun CinPhotoSlotCard(
    title: String,
    required: Boolean,
    photoPath: String?,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val hasValidFile = !photoPath.isNullOrBlank() && File(photoPath).exists()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasValidFile) appColors.paidText.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FieldLabelText(label = title, required = required)
                if (hasValidFile) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "$title enregistrée",
                        tint = appColors.paidText,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (hasValidFile) appColors.paidContainer else MaterialTheme.colorScheme.surfaceContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (hasValidFile) {
                    AsyncImage(
                        model = File(photoPath!!),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onCameraClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text(
                        text = "Caméra",
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onGalleryClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text(
                        text = "Galerie",
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoActionPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

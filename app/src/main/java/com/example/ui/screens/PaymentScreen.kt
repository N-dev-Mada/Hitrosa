package com.example.ui.screens

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.location.CreditLocationData
import com.example.data.location.CreditLocationHelper
import com.example.ui.components.HitrosaScreenTitle
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentScreen(
    viewModel: CarnetViewModel,
    initialClientId: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appColors = MaterialTheme.appColors

    val allClients by viewModel.allClientsWithBalances.collectAsStateWithLifecycle()
    val currency by viewModel.currency.collectAsStateWithLifecycle()

    var selectedClientId by remember { mutableStateOf(initialClientId ?: allClients.firstOrNull()?.client?.id) }
    var clientDropdownExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(initialClientId, allClients) {
        if (initialClientId != null && allClients.any { it.client.id == initialClientId }) {
            selectedClientId = initialClientId
        } else if (selectedClientId == null) {
            selectedClientId = allClients.firstOrNull()?.client?.id
        }
    }

    val selectedClient = allClients.find { it.client.id == selectedClientId }
    val soldeActuel = selectedClient?.soldeDu ?: 0L

    var montantInput by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf("Espèces") }
    var noteInput by remember { mutableStateOf("Règlement par Espèces") }
    var isSubmitting by remember { mutableStateOf(false) }
    var showLocationRationaleDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val montantPaye = montantInput.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val isExceedingDebt = soldeActuel > 0 && montantPaye > soldeActuel
    val hasNoDebt = soldeActuel <= 0L
    val soldeRestantApres = maxOf(0L, soldeActuel - montantPaye)
    val isFullyCleared = soldeActuel > 0 && montantPaye >= soldeActuel
    val numberFormatter = remember { NumberFormat.getNumberInstance(Locale.FRANCE) }

    fun launchPaymentSubmission(skipLocation: Boolean = false) {
        val targetClientId = selectedClientId ?: return
        if (hasNoDebt || montantPaye <= 0L || isExceedingDebt || isSubmitting) return

        val finalNote = if (selectedMode == "Autre" && noteInput.isNotBlank()) {
            "Règlement par ${noteInput.trim()}"
        } else {
            noteInput.ifBlank { "Règlement par Espèces" }
        }

        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        isSubmitting = true
        scope.launch {
            val capturedLocation = if (skipLocation) {
                CreditLocationData(status = CreditLocationHelper.STATUS_PERMISSION_DENIED)
            } else {
                try {
                    CreditLocationHelper.captureCurrentLocation(context)
                } catch (_: Exception) {
                    CreditLocationData(status = CreditLocationHelper.STATUS_UNAVAILABLE)
                }
            }

            viewModel.recordPayment(
                clientId = targetClientId,
                montant = montantPaye,
                note = finalNote,
                locationData = capturedLocation,
                onSuccess = {
                    isSubmitting = false
                    Toast.makeText(context, "Payement enregistré !", Toast.LENGTH_SHORT).show()
                    onBack()
                },
                onError = { err ->
                    isSubmitting = false
                    Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        launchPaymentSubmission(skipLocation = false)
    }

    if (showLocationRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showLocationRationaleDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "Localisation du payement",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Hitrosa enregistre la position géographique ainsi que la date et l'heure lors de chaque payement afin de renforcer vos preuves de règlement hors-ligne.\n\nSi vous refusez ou si le GPS est indisponible, le payement sera quand même enregistré.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLocationRationaleDialog = false
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    modifier = Modifier.testTag("payment_location_rationale_allow_button")
                ) {
                    Text("Autoriser")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showLocationRationaleDialog = false
                        launchPaymentSubmission(skipLocation = true)
                    },
                    modifier = Modifier.testTag("payment_location_rationale_skip_button")
                ) {
                    Text("Continuer sans localisation")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    HitrosaScreenTitle(
                        text = "Payement",
                        modifier = Modifier.testTag("payment_screen_title")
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
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Client selection
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "CLIENT CONCERNÉ",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        ExposedDropdownMenuBox(
                            expanded = clientDropdownExpanded,
                            onExpandedChange = { clientDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = selectedClient?.client?.nomComplet ?: "Sélectionnez un client...",
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = clientDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                                )
                            )

                            ExposedDropdownMenu(
                                expanded = clientDropdownExpanded,
                                onDismissRequest = { clientDropdownExpanded = false }
                            ) {
                                allClients.forEach { cwb ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(cwb.client.nomComplet, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        cwb.client.residence,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = "${numberFormatter.format(cwb.soldeDu)} $currency",
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (cwb.soldeDu > 0) appColors.creditText else appColors.paidText
                                                )
                                            }
                                        },
                                        onClick = {
                                            selectedClientId = cwb.client.id
                                            clientDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Current Debt Banner & Quick Solder Action
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = if (soldeActuel > 0) appColors.creditContainer else appColors.paidContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Dette actuelle inscrite au carnet :",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (soldeActuel > 0) appColors.onCreditContainer else appColors.onPaidContainer
                                    )
                                    Text(
                                        text = "${numberFormatter.format(soldeActuel)} $currency",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = if (soldeActuel > 0) appColors.creditText else appColors.paidText
                                    )
                                }

                                if (soldeActuel > 0) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            montantInput = soldeActuel.toString()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Tout solder", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Amount Input & Quick Chips
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "MONTANT VERSÉ",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        if (hasNoDebt) {
                            Surface(
                                color = appColors.paidContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = appColors.paidText, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Ce client n'a aucune dette en cours (0 $currency). Aucun règlement n'est nécessaire.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = appColors.onPaidContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        OutlinedTextField(
                            value = montantInput,
                            onValueChange = { raw -> montantInput = raw.filter { it.isDigit() } },
                            label = { Text("Montant reçu en paiement ($currency) *") },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            isError = isExceedingDebt,
                            supportingText = {
                                if (isExceedingDebt) {
                                    Text(
                                        text = "⚠️ Règlement supérieur à la dette actuelle (${numberFormatter.format(soldeActuel)} $currency) !",
                                        color = appColors.creditText,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface
                            )
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Quick amount suggestions
                        if (soldeActuel > 0L) {
                            val allPossibleSuggestions = listOf(1000L, 2000L, 5000L, 10000L, 25000L, 50000L)
                            val suggestions = allPossibleSuggestions.filter { it <= soldeActuel }
                            if (suggestions.isNotEmpty()) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(suggestions.size) { i ->
                                        val amt = suggestions[i]
                                        Surface(
                                            color = if (montantPaye == amt) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                montantInput = amt.toString()
                                            }
                                        ) {
                                            Text(
                                                text = "+${numberFormatter.format(amt)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (montantPaye == amt) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Payment mode
                        Text(
                            text = "MODE DE RÈGLEMENT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        val modes = listOf("Espèces", "MVola", "Orange Money", "Airtel Money", "Autre")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(modes.size) { i ->
                                val mode = modes[i]
                                val selected = selectedMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedMode = mode
                                        if (mode == "Autre") {
                                            if (noteInput.startsWith("Règlement par ")) {
                                                noteInput = ""
                                            }
                                        } else {
                                            noteInput = "Règlement par $mode"
                                        }
                                    },
                                    label = { Text(if (mode == "Autre") "Autre (Saisir à la main)" else mode) },
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it },
                            label = { Text(if (selectedMode == "Autre") "Saisir le mode ou motif personnalisé *" else "Justificatif / Note") },
                            placeholder = { if (selectedMode == "Autre") Text("Ex: Virement bancaire, Chèque, etc.") else null },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 3. Calculation Preview Card
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = if (isFullyCleared) appColors.paidContainer else MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "SIMULATION DU NOUVEAU SOLDE",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isFullyCleared) appColors.onPaidContainer else MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Dette initiale :", style = MaterialTheme.typography.bodyMedium)
                            Text("${numberFormatter.format(soldeActuel)} $currency", style = MaterialTheme.typography.bodyMedium)
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Règlement appliqué :", style = MaterialTheme.typography.bodyMedium, color = appColors.paidText)
                            Text("-${numberFormatter.format(montantPaye)} $currency", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = appColors.paidText)
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Nouveau solde restant :",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (soldeRestantApres == 0L) "COMPTE SOLDÉ (0 $currency)" else "${numberFormatter.format(soldeRestantApres)} $currency",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = if (soldeRestantApres == 0L) appColors.paidText else appColors.creditText
                            )
                        }
                    }
                }
            }

            // 4. Submit Button
            item {
                Button(
                    onClick = {
                        if (selectedClientId == null) {
                            Toast.makeText(context, "Veuillez sélectionner un client", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (hasNoDebt) {
                            Toast.makeText(context, "Ce client n'a aucune dette en cours", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (montantPaye <= 0L) {
                            Toast.makeText(context, "Veuillez saisir un montant supérieur à zéro", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (isExceedingDebt) {
                            Toast.makeText(context, "Impossible de régler plus que la dette (${numberFormatter.format(soldeActuel)} $currency) !", Toast.LENGTH_LONG).show()
                            return@Button
                        }

                        if (CreditLocationHelper.hasAnyLocationPermission(context)) {
                            launchPaymentSubmission(skipLocation = false)
                        } else {
                            showLocationRationaleDialog = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.paidSolid,
                        contentColor = appColors.onPaidSolid
                    ),
                    shape = RoundedCornerShape(16.dp),
                    enabled = !isSubmitting && montantPaye > 0L && !isExceedingDebt && !hasNoDebt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("submit_payment_button")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = appColors.onPaidSolid, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Enregistrement...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Valider",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

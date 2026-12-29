package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.security.ClientFaceSearchHelper
import com.example.data.security.ClientPhotoSearchResult
import com.example.ui.components.ClientCard
import com.example.ui.components.HitrosaScreenTitle
import com.example.ui.components.ImageHelper
import com.example.ui.components.WhatsAppHelper
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.CarnetViewModel
import com.example.ui.viewmodel.ClientFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: CarnetViewModel,
    onNavigateToNewCredit: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onSelectClient: (String) -> Unit,
    onOpenNewClientDialog: () -> Unit,
    playEntranceCascade: Boolean = false,
    onCascadeFinished: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appColors = MaterialTheme.appColors

    val clients by viewModel.filteredClients.collectAsStateWithLifecycle()
    val allClients by viewModel.allClientsWithBalances.collectAsStateWithLifecycle()
    val globalCreances by viewModel.globalCreances.collectAsStateWithLifecycle()
    val shopName by viewModel.shopName.collectAsStateWithLifecycle()
    val shopLogoUri by viewModel.shopLogoUri.collectAsStateWithLifecycle()
    val currency by viewModel.currency.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val currentFilter by viewModel.activeFilter.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    val debtorsCount = allClients.count { it.soldeDu > 0 }
    val numberFormatter = remember { NumberFormat.getNumberInstance(Locale.FRANCE) }
    val formattedGlobal = numberFormatter.format(globalCreances)
    val shouldPlayCascade = remember(playEntranceCascade) { playEntranceCascade }
    val scope = rememberCoroutineScope()

    var showPhotoSearchDialog by remember { mutableStateOf(false) }
    var isSearchingByPhoto by remember { mutableStateOf(false) }
    var photoSearchFeedback by remember { mutableStateOf<String?>(null) }
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }

    fun searchClientWithBitmap(bitmap: android.graphics.Bitmap?) {
        if (bitmap == null) {
            isSearchingByPhoto = false
            photoSearchFeedback = "Impossible de lire la photo sélectionnée."
            return
        }
        isSearchingByPhoto = true
        photoSearchFeedback = null
        scope.launch {
            val result = try {
                ClientFaceSearchHelper.findClientByPhoto(
                    queryBitmap = bitmap,
                    clients = allClients.map { it.client }
                )
            } finally {
                bitmap.recycle()
            }
            isSearchingByPhoto = false
            when (result) {
                is ClientPhotoSearchResult.Matched -> {
                    showPhotoSearchDialog = false
                    photoSearchFeedback = null
                    Toast.makeText(
                        context,
                        "Client trouvé : ${result.client.nomComplet}",
                        Toast.LENGTH_SHORT
                    ).show()
                    onSelectClient(result.client.id)
                }
                is ClientPhotoSearchResult.NoFaceInQuery -> {
                    photoSearchFeedback = result.message
                }
                is ClientPhotoSearchResult.NoMatch -> {
                    photoSearchFeedback = result.message
                }
                is ClientPhotoSearchResult.Error -> {
                    photoSearchFeedback = result.message
                }
            }
        }
    }

    val photoSearchCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedFile = pendingCaptureFile
        pendingCaptureFile = null
        if (success && capturedFile != null && capturedFile.exists()) {
            isSearchingByPhoto = true
            photoSearchFeedback = null
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    val decoded = ImageHelper.decodeBitmapFromFile(capturedFile.absolutePath, 960)
                    runCatching { capturedFile.delete() }
                    decoded
                }
                searchClientWithBitmap(bmp)
            }
        } else {
            runCatching { capturedFile?.delete() }
        }
    }

    fun launchCameraForClientSearch() {
        runCatching {
            val tempFile = File.createTempFile("search_client_", ".jpg", context.cacheDir)
            pendingCaptureFile = tempFile
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tempFile
            )
            photoSearchCameraLauncher.launch(uri)
        }.onFailure {
            pendingCaptureFile = null
            photoSearchFeedback = "Aucune application caméra disponible sur cet appareil."
        }
    }

    val photoSearchCameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraForClientSearch()
        } else {
            photoSearchFeedback = "Permission caméra refusée. Vous pouvez choisir une photo dans la galerie."
        }
    }

    val photoSearchGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isSearchingByPhoto = true
            photoSearchFeedback = null
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    ImageHelper.decodeBitmapFromUri(context, uri, 960)
                }
                searchClientWithBitmap(bmp)
            }
        }
    }

    LaunchedEffect(shouldPlayCascade) {
        if (shouldPlayCascade) {
            delay(340)
            onCascadeFinished()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!shopLogoUri.isNullOrBlank() && File(shopLogoUri!!).exists()) {
                            AsyncImage(
                                model = File(shopLogoUri!!),
                                contentDescription = "Logo de la boutique",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_hitrosa_logo_1790674724593),
                                contentDescription = "Icône de l'application Hitrosa",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.5.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        CircleShape
                                    )
                                    .testTag("home_app_logo")
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        HitrosaScreenTitle(
                            text = shopName,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("home_header_title")
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNavigateToSettings()
                        },
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Paramètres de l'application",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Secondary FAB: Add Client
                FloatingActionButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenNewClientDialog()
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = "Ajouter un client",
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Primary Action: Nouveau Crédit
                ExtendedFloatingActionButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onNavigateToNewCredit()
                    },
                    containerColor = appColors.creditSolid,
                    contentColor = appColors.onCreditSolid,
                    shape = RoundedCornerShape(16.dp),
                    icon = {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null)
                    },
                    text = {
                        Text(
                            text = "Nouveau Crédit",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.refreshData()
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("home_pull_to_refresh")
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home_client_list"),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
            // Aerodynamic Hero Banner: Total Créances
            item {
                HomeCascadeItem(enabled = shouldPlayCascade, delayMs = 0) {
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = appColors.heroGradientStart
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        appColors.heroGradientStart,
                                        appColors.heroGradientEnd
                                    )
                                )
                            )
                            .border(
                                BorderStroke(1.dp, appColors.heroBorder),
                                RoundedCornerShape(22.dp)
                            )
                            .padding(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CRÉANCES TOTALES DU CARNET",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.onHeroMuted,
                                    letterSpacing = 0.5.sp
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "$formattedGlobal $currency",
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Black,
                                    color = if (globalCreances > 0) appColors.creditText else appColors.paidText
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Sub-metrics row
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "$debtorsCount",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.onHero
                                        )
                                        Text(
                                            text = "en dette",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = appColors.onHeroMuted
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(26.dp)
                                            .background(appColors.heroDivider)
                                    )

                                    Column {
                                        Text(
                                            text = "${allClients.size}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.onHero
                                        )
                                        Text(
                                            text = "au registre",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = appColors.onHeroMuted
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            CreancesOverviewChart(
                                debtorBalances = allClients.map { it.soldeDu }.filter { it > 0L },
                                totalCreances = globalCreances,
                                modifier = Modifier
                                    .width(108.dp)
                                    .height(78.dp)
                                    .testTag("home_creances_chart")
                            )
                        }
                    }
                }
                }
            }

            // Search Bar
            item {
                HomeCascadeItem(enabled = shouldPlayCascade, delayMs = 35) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.searchQuery.value = it },
                    placeholder = {
                        Text(
                            text = "Rechercher",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Recherche",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Effacer la recherche"
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    photoSearchFeedback = null
                                    showPhotoSearchDialog = true
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_search_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = "Rechercher un client par photo",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("home_search_input")
                )
                }
            }

            // Filter Chips
            item {
                HomeCascadeItem(enabled = shouldPlayCascade, delayMs = 70) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = currentFilter == ClientFilter.ALL,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.activeFilter.value = ClientFilter.ALL
                            },
                            label = { Text("Tous (${allClients.size})") },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    item {
                        FilterChip(
                            selected = currentFilter == ClientFilter.DEBTORS_ONLY,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.activeFilter.value = ClientFilter.DEBTORS_ONLY
                            },
                            label = { Text("En dette ($debtorsCount)") },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = appColors.creditContainer,
                                selectedLabelColor = appColors.onCreditContainer
                            )
                        )
                    }
                    item {
                        val overdueCount = allClients.count { it.isOverdue }
                        FilterChip(
                            selected = currentFilter == ClientFilter.OVERDUE_ONLY,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.activeFilter.value = ClientFilter.OVERDUE_ONLY
                            },
                            label = { Text("En retard ($overdueCount)") },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = appColors.creditContainer,
                                selectedLabelColor = appColors.onCreditContainer
                            )
                        )
                    }
                    item {
                        val overLimitCount = allClients.count { it.isOverLimit }
                        FilterChip(
                            selected = currentFilter == ClientFilter.OVER_LIMIT_ONLY,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.activeFilter.value = ClientFilter.OVER_LIMIT_ONLY
                            },
                            label = { Text("Plafond dépassé ($overLimitCount)") },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
                }
            }

            // Client List or Polished Empty State
            if (clients.isEmpty()) {
                item {
                    HomeCascadeItem(enabled = shouldPlayCascade, delayMs = 100) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (searchQuery.isNotEmpty()) Icons.Default.Search else Icons.Default.Group,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = if (searchQuery.isNotEmpty()) "Aucun client trouvé pour \"$searchQuery\"" else "Votre registre est vide",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = if (searchQuery.isNotEmpty())
                                "Vérifiez l'orthographe du nom ou réinitialisez le filtre de recherche."
                            else
                                "Enregistrez vos clients réguliers pour tenir leurs crédits en toute sécurité avec signature tactile.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        if (searchQuery.isEmpty()) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = onOpenNewClientDialog,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Ajouter mon premier client")
                            }
                        }
                    }
                    }
                }
            } else {
                itemsIndexed(clients, key = { _, cwb -> cwb.client.id }) { index, cwb ->
                    HomeCascadeItem(
                        enabled = shouldPlayCascade && index < 6,
                        delayMs = 90 + (index.coerceAtMost(5) * 18)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                            ClientCard(
                                clientWithBalance = cwb,
                                currency = currency,
                                onClick = { onSelectClient(cwb.client.id) },
                                onCallClick = { WhatsAppHelper.makePhoneCall(context, cwb.client.telephone) }
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showPhotoSearchDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSearchingByPhoto) {
                    showPhotoSearchDialog = false
                    photoSearchFeedback = null
                }
            },
            title = {
                HitrosaScreenTitle(
                    text = "Recherche par photo",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("photo_search_dialog"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Prenez ou sélectionnez une photo du client pour retrouver sa fiche et ses crédits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (isSearchingByPhoto) {
                        CircularProgressIndicator(modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = "Analyse du visage en cours...",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                    PackageManager.PERMISSION_GRANTED
                                ) {
                                    launchCameraForClientSearch()
                                } else {
                                    photoSearchCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("photo_search_camera_option")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Prendre une photo")
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                photoSearchGalleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("photo_search_gallery_option")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Choisir dans la galerie")
                        }
                    }

                    if (!photoSearchFeedback.isNullOrBlank()) {
                        Surface(
                            color = appColors.creditContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("photo_search_feedback")
                        ) {
                            Text(
                                text = photoSearchFeedback!!,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = appColors.onCreditContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        showPhotoSearchDialog = false
                        photoSearchFeedback = null
                    },
                    enabled = !isSearchingByPhoto
                ) {
                    Text("Fermer")
                }
            }
        )
    }
}

@Composable
private fun HomeCascadeItem(
    enabled: Boolean,
    delayMs: Int,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    val offsetPx = with(LocalDensity.current) { 10.dp.toPx() }

    LaunchedEffect(enabled) {
        if (enabled && progress.value < 1f) {
            if (delayMs > 0) delay(delayMs.toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
            )
        } else if (!enabled && progress.value < 1f) {
            progress.snapTo(1f)
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val value = progress.value
            alpha = value
            translationY = (1f - value) * offsetPx
        }
    ) {
        content()
    }
}

@Composable
private fun CreancesOverviewChart(
    debtorBalances: List<Long>,
    totalCreances: Long,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val hasDebt = totalCreances > 0L && debtorBalances.isNotEmpty()
    val revealProgress by animateFloatAsState(
        targetValue = if (hasDebt) 1f else 0.99f,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "CreancesChartReveal"
    )

    val barsCount = 5
    val normalizedBars = remember(debtorBalances, totalCreances) {
        if (!hasDebt) {
            List(barsCount) { 0f }
        } else {
            val top = debtorBalances.sortedDescending().take(barsCount).reversed()
            val maxVal = top.maxOrNull()?.coerceAtLeast(1L) ?: 1L
            val padded = List(barsCount - top.size) { 0f } + top.map {
                (it.toFloat() / maxVal.toFloat()).coerceIn(0.18f, 1f)
            }
            padded
        }
    }

    val animatedBar0 by animateFloatAsState(normalizedBars[0], tween(450, easing = FastOutSlowInEasing), label = "bar0")
    val animatedBar1 by animateFloatAsState(normalizedBars[1], tween(480, easing = FastOutSlowInEasing), label = "bar1")
    val animatedBar2 by animateFloatAsState(normalizedBars[2], tween(510, easing = FastOutSlowInEasing), label = "bar2")
    val animatedBar3 by animateFloatAsState(normalizedBars[3], tween(540, easing = FastOutSlowInEasing), label = "bar3")
    val animatedBar4 by animateFloatAsState(normalizedBars[4], tween(570, easing = FastOutSlowInEasing), label = "bar4")
    val bars = listOf(animatedBar0, animatedBar1, animatedBar2, animatedBar3, animatedBar4)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padH = 6.dp.toPx()
        val padBottom = 8.dp.toPx()
        val padTop = 8.dp.toPx()
        val usableW = (w - padH * 2).coerceAtLeast(1f)
        val usableH = (h - padTop - padBottom).coerceAtLeast(1f)
        val baselineY = h - padBottom

        // Ligne de base discrète
        drawLine(
            color = appColors.heroDivider.copy(alpha = 0.55f),
            start = Offset(padH, baselineY),
            end = Offset(w - padH, baselineY),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )

        val slotW = usableW / barsCount
        val barW = (slotW * 0.48f).coerceAtLeast(4.dp.toPx())

        if (!hasDebt) {
            // Rendu propre et discret lorsque les montants sont à 0
            val quietBarH = 5.dp.toPx()
            for (i in 0 until barsCount) {
                val left = padH + slotW * i + (slotW - barW) / 2f
                drawRoundRect(
                    color = appColors.paidText.copy(alpha = 0.18f),
                    topLeft = Offset(left, baselineY - quietBarH - 2.dp.toPx()),
                    size = Size(barW, quietBarH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
            val calmY = baselineY - quietBarH - 6.dp.toPx()
            drawLine(
                color = appColors.paidText.copy(alpha = 0.45f * revealProgress),
                start = Offset(padH + barW * 0.3f, calmY),
                end = Offset(w - padH - barW * 0.3f, calmY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = appColors.paidText.copy(alpha = 0.70f),
                radius = 2.8.dp.toPx(),
                center = Offset(w - padH - barW * 0.4f, calmY)
            )
        } else {
            val peakPoints = mutableListOf<Offset>()
            bars.forEachIndexed { idx, ratio ->
                val scaledH = (usableH * ratio * revealProgress).coerceAtLeast(4.dp.toPx())
                val left = padH + slotW * idx + (slotW - barW) / 2f
                val top = baselineY - scaledH
                if (ratio > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                appColors.creditText.copy(alpha = 0.85f),
                                appColors.creditText.copy(alpha = 0.22f)
                            ),
                            startY = top,
                            endY = baselineY
                        ),
                        topLeft = Offset(left, top),
                        size = Size(barW, scaledH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    peakPoints.add(Offset(left + barW / 2f, top))
                } else {
                    drawRoundRect(
                        color = appColors.heroDivider.copy(alpha = 0.28f),
                        topLeft = Offset(left, baselineY - 4.dp.toPx()),
                        size = Size(barW, 4.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
            }

            if (peakPoints.size >= 2) {
                val linePath = Path().apply {
                    moveTo(peakPoints.first().x, peakPoints.first().y)
                    for (i in 1 until peakPoints.size) {
                        val prev = peakPoints[i - 1]
                        val curr = peakPoints[i]
                        val midX = (prev.x + curr.x) / 2f
                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                    }
                }
                drawPath(
                    path = linePath,
                    color = appColors.creditText,
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            peakPoints.lastOrNull()?.let { peak ->
                drawCircle(
                    color = appColors.creditText,
                    radius = 3.2.dp.toPx(),
                    center = peak
                )
            }
        }
    }
}

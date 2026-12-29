package com.example

import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.repository.UserPreferencesRepository
import com.example.ui.components.NewClientDialog
import com.example.ui.components.ReceiptSuccessDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ClientDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NewCreditScreen
import com.example.ui.screens.PaymentScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CarnetViewModel
import com.example.ui.viewmodel.Screen
import kotlinx.coroutines.delay

private enum class SplashPhase {
    REVEALING,
    HANDOFF,
    DONE
}

class MainActivity : AppCompatActivity() {

    private val mainViewModel: CarnetViewModel by viewModels()
    private var splashRemoveCallback: (() -> Unit)? = null
    private var splashExitListenerTriggered by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val skipSplash = savedInstanceState != null

        // Only install and intercept the Android 12+ system SplashScreen on API 31+ (Android 12+).
        // Pre-API 31 (including Android 10 / EMUI 10) uses standard opaque Theme.MyApplication directly.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val splashScreen = installSplashScreen()
                if (!skipSplash) {
                    splashScreen.setOnExitAnimationListener { splashScreenViewProvider ->
                        runCatching { splashScreenViewProvider.view.alpha = 0f }
                        splashRemoveCallback = {
                            runCatching { splashScreenViewProvider.remove() }
                        }
                        splashExitListenerTriggered = true
                    }
                } else {
                    splashExitListenerTriggered = true
                }
            }.onFailure {
                splashExitListenerTriggered = true
            }
        } else {
            splashExitListenerTriggered = true
        }

        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        val initialCachedDarkMode = UserPreferencesRepository.readCachedDarkMode(this)

        setContent {
            val darkModePref by mainViewModel.isDarkMode.collectAsStateWithLifecycle()
            val isDarkTheme = darkModePref ?: initialCachedDarkMode ?: isSystemInDarkTheme()

            // Fallback in case windowIsTranslucent causes Android 12+ to skip setOnExitAnimationListener
            LaunchedEffect(Unit) {
                if (!splashExitListenerTriggered) {
                    delay(16L)
                    splashExitListenerTriggered = true
                }
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDarkTheme
                    controller.isAppearanceLightNavigationBars = !isDarkTheme
                }
            }

            MyApplicationTheme(darkTheme = isDarkTheme) {
                CarnetApp(
                    viewModel = mainViewModel,
                    skipSplashAnimation = skipSplash,
                    startSplashAnimation = splashExitListenerTriggered,
                    onSplashAnimationFinished = {
                        splashRemoveCallback?.invoke()
                        splashRemoveCallback = null
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        splashRemoveCallback?.invoke()
        splashRemoveCallback = null
        super.onDestroy()
    }
}

@Composable
fun CarnetApp(
    viewModel: CarnetViewModel = viewModel(),
    skipSplashAnimation: Boolean = false,
    startSplashAnimation: Boolean = true,
    onSplashAnimationFinished: () -> Unit = {}
) {
    val isAppUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()
    val securityPreferences by viewModel.securityPreferences.collectAsStateWithLifecycle()

    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val selectedClientId by viewModel.selectedClientId.collectAsStateWithLifecycle()
    val lastResult by viewModel.lastTransactionResult.collectAsStateWithLifecycle()
    val currency by viewModel.currency.collectAsStateWithLifecycle()
    val shopFacebook by viewModel.shopFacebook.collectAsStateWithLifecycle()

    var showNewClientDialog by remember { mutableStateOf(false) }

    // Custom Hitrosa startup animation (max 500 ms total: 400 ms reveal + 100 ms handoff)
    var splashPhase by remember {
        mutableStateOf(if (skipSplashAnimation) SplashPhase.DONE else SplashPhase.REVEALING)
    }
    var revealCompleted by remember { mutableStateOf(skipSplashAnimation) }
    var playHomeCascade by remember { mutableStateOf(!skipSplashAnimation) }
    val revealProgress = remember { Animatable(if (skipSplashAnimation) 1f else 0f) }
    val handoffProgress = remember { Animatable(if (skipSplashAnimation) 1f else 0f) }

    LaunchedEffect(skipSplashAnimation, startSplashAnimation) {
        if (!skipSplashAnimation && startSplashAnimation && !revealCompleted) {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            )
            revealCompleted = true
        }
    }

    val prefs = securityPreferences
    LaunchedEffect(revealCompleted, prefs) {
        if (revealCompleted && prefs != null && splashPhase == SplashPhase.REVEALING) {
            splashPhase = SplashPhase.HANDOFF
            handoffProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing)
            )
            splashPhase = SplashPhase.DONE
            onSplashAnimationFinished()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (prefs != null && splashPhase != SplashPhase.REVEALING) {
                val needsLock = prefs.isPinEnabled && !isAppUnlocked
                if (needsLock) {
                    val authVisibleAlpha = if (splashPhase == SplashPhase.HANDOFF) handoffProgress.value else 1f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = authVisibleAlpha }
                    ) {
                        AuthScreen(
                            isPinConfigured = prefs.isPinConfigured,
                            pinLength = prefs.pinLength,
                            isFingerprintEnabled = prefs.isFingerprintEnabled,
                            isFaceAuthEnabled = prefs.isFaceAuthEnabled,
                            faceTemplateSerialized = prefs.faceTemplateSerialized,
                            onVerifyPin = viewModel::verifySecurityPin,
                            onAuthenticated = { viewModel.unlockApp() },
                            onSetNewPin = { newPin ->
                                viewModel.setSecurityPin(newPin)
                                viewModel.unlockApp()
                            },
                            onSkipSetup = {
                                viewModel.toggleSecurityPinEnabled(false)
                                viewModel.unlockApp()
                            },
                            enableAutoBiometric = false,
                            showHeaderLogo = splashPhase == SplashPhase.DONE
                        )
                    }
                } else {
                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "ScreenTransition"
                    ) { targetScreen ->
                        when (targetScreen) {
                            Screen.HOME -> HomeScreen(
                                viewModel = viewModel,
                                onNavigateToNewCredit = { viewModel.navigateTo(Screen.NEW_CREDIT) },
                                onNavigateToSettings = { viewModel.navigateTo(Screen.SETTINGS) },
                                onSelectClient = { clientId -> viewModel.navigateTo(Screen.CLIENT_DETAIL, clientId) },
                                onOpenNewClientDialog = { showNewClientDialog = true },
                                playEntranceCascade = playHomeCascade,
                                onCascadeFinished = { playHomeCascade = false }
                            )

                            Screen.CLIENT_DETAIL -> ClientDetailScreen(
                                viewModel = viewModel,
                                onBack = { viewModel.navigateTo(Screen.HOME) },
                                onAddCredit = { clientId -> viewModel.navigateTo(Screen.NEW_CREDIT, clientId) },
                                onAddPayment = { clientId -> viewModel.navigateTo(Screen.NEW_PAYMENT, clientId) }
                            )

                            Screen.NEW_CREDIT -> NewCreditScreen(
                                viewModel = viewModel,
                                initialClientId = selectedClientId,
                                onBack = {
                                    if (selectedClientId != null) viewModel.navigateTo(Screen.CLIENT_DETAIL, selectedClientId)
                                    else viewModel.navigateTo(Screen.HOME)
                                },
                                onOpenNewClientDialog = { showNewClientDialog = true }
                            )

                            Screen.NEW_PAYMENT -> PaymentScreen(
                                viewModel = viewModel,
                                initialClientId = selectedClientId,
                                onBack = {
                                    if (selectedClientId != null) viewModel.navigateTo(Screen.CLIENT_DETAIL, selectedClientId)
                                    else viewModel.navigateTo(Screen.HOME)
                                }
                            )

                            Screen.SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                onBack = { viewModel.navigateTo(Screen.HOME) }
                            )
                        }
                    }
                }
            }

            if (splashPhase != SplashPhase.DONE) {
                val isLockedPath = prefs?.let { it.isPinEnabled && !isAppUnlocked } ?: false
                HitrosaStartupSplashOverlay(
                    revealProgress = revealProgress.value,
                    handoffProgress = handoffProgress.value,
                    isMovingToLockScreen = splashPhase == SplashPhase.HANDOFF && isLockedPath
                )
            }
        }
    }

    // Modal dialog for creating new client
    if (showNewClientDialog) {
        NewClientDialog(
            viewModel = viewModel,
            currency = currency,
            onDismiss = { showNewClientDialog = false },
            onClientCreated = { newClient ->
                viewModel.selectClient(newClient.id)
            }
        )
    }

    // Modal receipt dialog after saving transaction
    lastResult?.let { result ->
        ReceiptSuccessDialog(
            client = result.client,
            transaction = result.transaction,
            receiptText = result.receiptText,
            currency = currency,
            shopFacebook = shopFacebook,
            onDismiss = { viewModel.clearLastTransactionResult() }
        )
    }
}

@Composable
private fun HitrosaStartupSplashOverlay(
    revealProgress: Float,
    handoffProgress: Float,
    isMovingToLockScreen: Boolean
) {
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("startup_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        // Adaptive opaque background during reveal; crossfades smoothly during handoff
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - handoffProgress }
                .background(MaterialTheme.colorScheme.background)
        )

        val halfHeightPx = with(density) { (maxHeight / 2f).toPx() }
        val splashLogoCenterYPx = halfHeightPx - with(density) { 24.dp.toPx() }
        val authLogoCenterYPx = with(density) { (18.dp + 24.dp + 36.dp).toPx() }
        val deltaUpPx = (authLogoCenterYPx - splashLogoCenterYPx).coerceAtMost(0f)

        val revealScale = 0.92f + (0.08f * revealProgress)
        val lockTargetScale = 72f / 84f
        val logoScale = if (isMovingToLockScreen) {
            revealScale * (1f + (lockTargetScale - 1f) * handoffProgress)
        } else {
            revealScale
        }
        val logoTranslationY = if (isMovingToLockScreen) deltaUpPx * handoffProgress else 0f
        val logoAlpha = if (isMovingToLockScreen) revealProgress else revealProgress * (1f - handoffProgress)
        val titleAlpha = revealProgress * (1f - handoffProgress)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                translationY = logoTranslationY
            }
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .graphicsLayer {
                        alpha = logoAlpha
                        scaleX = logoScale
                        scaleY = logoScale
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        shape = CircleShape
                    ),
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

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Hitrosa",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha
                    scaleX = revealScale
                    scaleY = revealScale
                }
            )
        }
    }
}

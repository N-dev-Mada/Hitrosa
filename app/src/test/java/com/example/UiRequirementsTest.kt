package com.example

import android.Manifest
import android.app.Application
import android.location.Address
import android.location.Location
import android.location.LocationManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.crypto.CryptoSecurity
import com.example.data.db.AppDatabase
import com.example.data.location.CreditLocationHelper
import com.example.data.model.Client
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionWithItems
import com.example.data.repository.LedgerRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.data.security.FaceRecognitionHelper
import com.example.data.util.ClientTextFormatter
import com.example.ui.components.NewClientDialog
import com.example.ui.components.ReceiptSuccessDialog
import com.example.ui.components.TouchSignaturePad
import com.example.ui.components.TransactionCard
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ClientDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NewCreditScreen
import com.example.ui.screens.PaymentScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class UiRequirementsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        runBlocking {
            UserPreferencesRepository(app).markInitialCleanDone()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            val prefs = UserPreferencesRepository(app)
            prefs.setSecurityPin("")
            prefs.setCinRequired(true)
        }
    }

    @Test
    fun `client text formatter applies per-word title case to adresse and preserves cursor`() {
        assertEquals("RAKOTO", ClientTextFormatter.formatNom("rakoto"))
        assertEquals("Jean-Luc Marie", ClientTextFormatter.formatPrenoms("JEAN-LUC marie"))
        assertEquals("Lot Ii B Analakely", ClientTextFormatter.formatAdresse("LOT II B ANALAKELY"))
        assertEquals("123 Rue Tsaralalana", ClientTextFormatter.formatAdresse("123 RUE TSARALALANA"))
        assertEquals("Lot Iv-45 Antananarivo", ClientTextFormatter.formatAdresse("lot iv-45 ANTANANARIVO"))

        // Typing a character in the middle of an existing surname keeps cursor right after inserted char
        val midNom = TextFieldValue(text = "RAxKOTO", selection = TextRange(3))
        val formattedNom = ClientTextFormatter.applyFormatted(midNom, ClientTextFormatter::formatNom)
        assertEquals("RAXKOTO", formattedNom.text)
        assertEquals(TextRange(3), formattedNom.selection)

        // Typing in the middle of first names keeps cursor position exact
        val midPrenom = TextFieldValue(text = "JeAn Paul", selection = TextRange(4))
        val formattedPrenom = ClientTextFormatter.applyFormatted(midPrenom, ClientTextFormatter::formatPrenoms)
        assertEquals("Jean Paul", formattedPrenom.text)
        assertEquals(TextRange(4), formattedPrenom.selection)

        // Typing in the middle of multi-word address keeps cursor position exact
        val midAddr = TextFieldValue(text = "lot iV 45 aNTANA", selection = TextRange(10))
        val formattedAddr = ClientTextFormatter.applyFormatted(midAddr, ClientTextFormatter::formatAdresse)
        assertEquals("Lot Iv 45 Antana", formattedAddr.text)
        assertEquals(TextRange(10), formattedAddr.selection)
    }

    @Test
    fun `newClientDialog formats nom prenoms and adresse with title case live`() {
        val viewModel = CarnetViewModel(app)
        composeRule.setContent {
            MyApplicationTheme {
                NewClientDialog(
                    viewModel = viewModel,
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("new_client_nom_input").performTextInput("rabe")
        composeRule.onNodeWithTag("new_client_prenom_input").performTextInput("jean-luc marie")
        composeRule.onNodeWithTag("new_client_address_input").performTextInput("LOT II B ANALAKELY")

        composeRule.onNodeWithText("RABE").assertIsDisplayed()
        composeRule.onNodeWithText("Jean-Luc Marie").assertIsDisplayed()
        composeRule.onNodeWithText("Lot Ii B Analakely").assertIsDisplayed()
    }

    @Test
    fun `clientDetailScreen uses Payement message share icon and flip card for CIN`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val rectoFile = File(app.filesDir, "test_cin_recto.jpg").apply { writeText("recto") }
        val versoFile = File(app.filesDir, "test_cin_verso.jpg").apply { writeText("verso") }
        val client = Client(
            id = "cli-detail-ui-${System.currentTimeMillis()}",
            nom = "RASOA",
            prenom = "Miora",
            telephone = "+261 34 11 222 33",
            residence = "Analakely",
            plafondCredit = 50000L,
            photoCinUri = rectoFile.absolutePath,
            photoCinVersoUri = versoFile.absolutePath
        )
        runBlocking {
            repo.insertClient(client)
        }
        val viewModel = CarnetViewModel(app)
        viewModel.selectClient(client.id)

        composeRule.setContent {
            MyApplicationTheme {
                ClientDetailScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onAddCredit = {},
                    onAddPayment = {}
                )
            }
        }

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("client_payment_button").fetchSemanticsNodes().isNotEmpty()
        }

        // Payement button & top-bar message share button replace large statement button
        composeRule.onNodeWithText("Payement").assertIsDisplayed()
        composeRule.onNodeWithTag("client_credit_button").assertIsDisplayed()
        composeRule.onNodeWithTag("client_credit_coins_icon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Payment").assertDoesNotExist()
        composeRule.onNodeWithText("Partager le relevé de compte").assertDoesNotExist()
        composeRule.onNodeWithTag("share_statement_message_button").assertIsDisplayed()
        composeRule.onNodeWithTag("client_call_button").assertIsDisplayed()

        // No certified or SHA-256 badges
        composeRule.onNodeWithText("Registre Certifié", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Scellé SHA-256").assertDoesNotExist()

        // Recto shows client info; CIN Recto/Verso are NOT shown on front side
        composeRule.onNodeWithTag("client_card_flip_button").assertIsDisplayed()
        composeRule.onNodeWithText("CIN Recto").assertDoesNotExist()
        composeRule.onNodeWithText("CIN Verso").assertDoesNotExist()

        // Flip card to verso -> Pièces d'identité header, CIN Recto & CIN Verso become displayed
        composeRule.onNodeWithTag("client_card_flip_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pièces d'identité").assertIsDisplayed()
        composeRule.onNodeWithText("CIN Recto").assertIsDisplayed()
        composeRule.onNodeWithText("CIN Verso").assertIsDisplayed()

        // Flip back to recto
        composeRule.onNodeWithTag("client_card_flip_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("CIN Recto").assertDoesNotExist()

        rectoFile.delete()
        versoFile.delete()
    }

    @Test
    fun `paymentScreen displays Payement title and Valider submit button`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-pay-ui-${System.currentTimeMillis()}",
            nom = "RAKOTOBE",
            prenom = "Hery",
            telephone = "+261 34 55 666 77",
            residence = "Antsirabe",
            plafondCredit = 50000L
        )
        runBlocking {
            repo.insertClient(client)
        }
        val viewModel = CarnetViewModel(app)

        composeRule.setContent {
            MyApplicationTheme {
                PaymentScreen(
                    viewModel = viewModel,
                    initialClientId = client.id,
                    onBack = {}
                )
            }
        }

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("payment_screen_title").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Payement").assertIsDisplayed()
        composeRule.onNodeWithText("Enregistrer un Règlement").assertDoesNotExist()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("submit_payment_button"))
        composeRule.onNodeWithTag("submit_payment_button").assertIsDisplayed()
        composeRule.onNodeWithText("Valider").assertIsDisplayed()
        composeRule.onNodeWithText("Valider le Règlement (Sceller SHA-256)").assertDoesNotExist()
    }

    @Test
    fun `pin security supports 4 to 6 digits in crypto prefs settings and auth screen`() {
        val hash5 = CryptoSecurity.hashPin("12345")
        val hash6 = CryptoSecurity.hashPin("987654")
        assertTrue(CryptoSecurity.verifyPin("12345", hash5))
        assertTrue(CryptoSecurity.verifyPin("987654", hash6))
        assertFalse(CryptoSecurity.verifyPin("123", CryptoSecurity.hashPin("123")))
        assertFalse(CryptoSecurity.verifyPin("1234567", CryptoSecurity.hashPin("1234567")))
        assertFalse(CryptoSecurity.verifyPin("12a4", hash5))

        val prefsRepo = UserPreferencesRepository(app)
        runBlocking {
            prefsRepo.setSecurityPin("12345")
            val prefs = prefsRepo.securityPreferences.first()
            assertTrue(prefs.isPinConfigured)
            assertTrue(prefs.isPinEnabled)
            assertEquals(5, prefs.pinLength)
        }

        // AuthScreen unlock with 5-digit PIN
        var unlocked = false
        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(
                    isPinConfigured = true,
                    pinLength = 5,
                    onVerifyPin = { it == "12345" },
                    onAuthenticated = { unlocked = true },
                    onSetNewPin = {}
                )
            }
        }

        listOf("1", "2", "3", "4", "5").forEach { digit ->
            composeRule.onNodeWithTag("pin_key_$digit").performClick()
        }
        assertTrue("Expected 5-digit PIN to unlock AuthScreen", unlocked)
    }

    @Test
    fun `settingsScreen PIN modal validates 4 to 6 digits and saves 6 digit PIN`() {
        runBlocking {
            UserPreferencesRepository(app).setSecurityPin("")
        }
        val viewModel = CarnetViewModel(app)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyApplicationTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNode(hasScrollAction()).performScrollToIndex(1)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("settings_pin_switch").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeByFrame()

        // Try invalid 3-digit PIN
        composeRule.onNodeWithTag("settings_pin_input").performTextInput("123")
        composeRule.onNodeWithTag("settings_pin_confirm_input").performTextInput("123")
        composeRule.onNodeWithTag("settings_pin_save_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("settings_pin_error").assertIsDisplayed()

        // Complete to valid 6-digit PIN
        composeRule.onNodeWithTag("settings_pin_input").performTextInput("456")
        composeRule.onNodeWithTag("settings_pin_confirm_input").performTextInput("456")
        composeRule.onNodeWithTag("settings_pin_save_button").performClick()

        val deadline = System.currentTimeMillis() + 5_000L
        while ((viewModel.pinLength.value != 6 || !viewModel.isPinConfigured.value) &&
            System.currentTimeMillis() < deadline
        ) {
            composeRule.mainClock.advanceTimeByFrame()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        assertEquals(6, viewModel.pinLength.value)
        assertTrue(viewModel.verifySecurityPin("123456"))
    }

    @Test
    fun `newCreditScreen uses Credit title removes location hint and uses Accorder button`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-credit-ui-${System.currentTimeMillis()}",
            nom = "RANDRIA",
            telephone = "+261 32 00 111 22",
            residence = "Mahajanga",
            plafondCredit = 80000L
        )
        runBlocking {
            repo.insertClient(client)
        }
        val viewModel = CarnetViewModel(app)

        composeRule.setContent {
            MyApplicationTheme {
                NewCreditScreen(
                    viewModel = viewModel,
                    initialClientId = client.id,
                    onBack = {},
                    onOpenNewClientDialog = {}
                )
            }
        }

        // Title renamed to "Crédit"
        composeRule.onNodeWithTag("credit_screen_title").assertIsDisplayed()
        composeRule.onNodeWithText("Crédit").assertIsDisplayed()
        composeRule.onNodeWithText("Accorder un Crédit").assertDoesNotExist()

        // Toggle mandataire switch and verify free-text relationship input replaces chips
        composeRule.onNodeWithTag("emissaire_switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("emissaire_lien_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("emissaire_lien_input").performTextInput("Cousin éloigné")
        composeRule.onNodeWithText("Cousin éloigné").assertIsDisplayed()
        composeRule.onNodeWithText("Frère/Sœur").assertDoesNotExist()

        // Scroll to Articles & Marchandises (LazyColumn item 2)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(2)

        // Add button shows "+" only (no "Ajouter article")
        composeRule.onNodeWithTag("add_article_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("+").assertIsDisplayed()
        composeRule.onNodeWithText("Ajouter article").assertDoesNotExist()

        // Article fields start empty showing only placeholders
        composeRule.onNodeWithTag("article_designation_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Article (ex: Sac de riz, Sucre...)").assertIsDisplayed()
        composeRule.onNodeWithTag("article_price_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Prix unit. (Ar)").assertIsDisplayed()
        composeRule.onNodeWithTag("article_qty_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Qté").assertIsDisplayed()
        composeRule.onNodeWithText("Marchandises diverses").assertDoesNotExist()

        // Scroll to Acompte & Echeance (item 3) then Submit (item 6)
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(3)
        composeRule.onNodeWithText("Note facultative / Référence").assertDoesNotExist()

        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(6)
        composeRule.onNodeWithText("Position géographique enregistrée lors de l'octroi (hors-ligne)").assertDoesNotExist()
        composeRule.onNodeWithTag("submit_credit_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Accorder").assertIsDisplayed()
        composeRule.onNodeWithText("Valider & Sceller le Crédit (SHA-256)").assertDoesNotExist()
    }

    @Test
    fun `credit transaction card and receipt dialog show embedded offline minimap and no sha256 labels`() {
        val tx = TransactionEntity(
            id = "tx-map-123456",
            clientId = "cli-1",
            type = "CREDIT",
            dateCredit = 1710000000000L,
            grandTotal = 25000L,
            acompteVerse = 5000L,
            resteAPayer = 20000L,
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "abcdef1234567890abcdef1234567890",
            locationLatitude = -18.87919,
            locationLongitude = 47.50791,
            locationAccuracy = 14f,
            locationCapturedAt = 1710000000000L,
            locationLabel = "Analakely, Antananarivo",
            locationStatus = "CAPTURED"
        )
        val txWithItems = TransactionWithItems(transaction = tx, items = emptyList())

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TransactionCard(
                        txWithItems = txWithItems,
                        onShareClick = {}
                    )
                }
            }
        }

        // Expand credit card to inspect satellite mini-map & verify raw coordinates and SHA-256 seal are gone
        composeRule.onNodeWithText("Voir les détails").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("credit_location_minimap_${tx.id}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Vue satellite", substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("credit_location_address_${tx.id}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("-18.87919, 47.50791").assertDoesNotExist()
        composeRule.onNodeWithTag("copy_location_button_${tx.id}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_map_button_${tx.id}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Scellé Cryptographique SHA-256").assertDoesNotExist()
        composeRule.onNodeWithText("Hash:", substring = true).assertDoesNotExist()
    }

    @Test
    fun `credit transaction card shows clean fallback address when full address is unavailable`() {
        val tx = TransactionEntity(
            id = "tx-map-noaddr",
            clientId = "cli-1",
            type = "CREDIT",
            dateCredit = 1710000000000L,
            grandTotal = 15000L,
            acompteVerse = 0L,
            resteAPayer = 15000L,
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "abcdef1234567890abcdef1234567890",
            locationLatitude = -18.87919,
            locationLongitude = 47.50791,
            locationAccuracy = null,
            locationCapturedAt = 1710000000000L,
            locationLabel = null,
            locationStatus = "CAPTURED"
        )
        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TransactionCard(
                        txWithItems = TransactionWithItems(tx, emptyList()),
                        onShareClick = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Voir les détails").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("credit_location_minimap_${tx.id}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Vue satellite • Hors-ligne", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("credit_location_address_${tx.id}", useUnmergedTree = true)
            .performScrollTo()
            .assert(hasText("Adresse complète indisponible (position hors-ligne enregistrée)"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("-18.87919, 47.50791").assertDoesNotExist()
    }

    @Test
    fun `formatAddressLabel formats Pays Region Ville order cleanly`() {
        val fullAddress = Address(Locale.FRANCE).apply {
            countryName = "Madagascar"
            adminArea = "Analamanga"
            locality = "Antananarivo"
        }
        assertEquals(
            "Madagascar, Analamanga, Antananarivo",
            CreditLocationHelper.formatAddressLabel(fullAddress)
        )

        val partialAddress = Address(Locale.FRANCE).apply {
            countryName = "Madagascar"
            subAdminArea = "Boeny"
        }
        assertEquals("Madagascar, Boeny", CreditLocationHelper.formatAddressLabel(partialAddress))
    }

    @Test
    fun `receiptSuccessDialog shows satellite minimap and address without raw coordinates or sha256 seal`() {
        val client = Client(
            id = "cli-rec-1",
            nom = "RAVELO",
            prenom = "Soa",
            telephone = "+261 34 00 111 22",
            residence = "Antananarivo"
        )
        val tx = TransactionEntity(
            id = "tx-rec-abcdef",
            clientId = client.id,
            type = "CREDIT",
            dateCredit = 1710000000000L,
            grandTotal = 18000L,
            acompteVerse = 0L,
            resteAPayer = 18000L,
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "1234567890abcdef1234567890abcdef",
            locationLatitude = -18.87919,
            locationLongitude = 47.50791,
            locationAccuracy = 12f,
            locationCapturedAt = 1710000000000L,
            locationLabel = "Madagascar, Analamanga, Antananarivo",
            locationStatus = "CAPTURED"
        )

        composeRule.setContent {
            MyApplicationTheme {
                ReceiptSuccessDialog(
                    client = client,
                    transaction = tx,
                    receiptText = "Recu test",
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Crédit Enregistré !").assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_location_address", useUnmergedTree = true)
            .performScrollTo()
            .assert(hasText("Madagascar, Analamanga, Antananarivo"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("-18.87919, 47.50791").assertDoesNotExist()
        composeRule.onNodeWithTag("receipt_location_minimap").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_open_map_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Crédit Scellé !").assertDoesNotExist()
        composeRule.onNodeWithText("Sceau SHA-256", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("SHA-256", substring = true).assertDoesNotExist()
    }

    @Test
    fun `homeScreen removes EN COURS badge and displays animated receivables chart`() {
        val viewModel = CarnetViewModel(app)
        composeRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    viewModel = viewModel,
                    onNavigateToNewCredit = {},
                    onNavigateToSettings = {},
                    onSelectClient = {},
                    onOpenNewClientDialog = {}
                )
            }
        }

        composeRule.onNodeWithText("EN COURS").assertDoesNotExist()
        composeRule.onNodeWithText("Scellé SHA-256").assertDoesNotExist()
        composeRule.onNodeWithTag("home_creances_chart").assertIsDisplayed()
    }

    @Test
    fun `settingsScreen persists CIN requirement toggle`() {
        val prefsRepo = UserPreferencesRepository(app)
        runBlocking {
            prefsRepo.setCinRequired(true)
        }
        val viewModel = CarnetViewModel(app)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyApplicationTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        // Scroll in small steps inside LazyColumn item 0 until the switch center is well inside the viewport
        var swipes = 0
        while (swipes < 15) {
            val nodes = composeRule.onAllNodesWithTag("settings_cin_required_switch").fetchSemanticsNodes()
            val listNodes = composeRule.onAllNodesWithTag("settings_lazy_column").fetchSemanticsNodes()
            if (nodes.isNotEmpty() && listNodes.isNotEmpty()) {
                val switchBounds = nodes.first().boundsInRoot
                val listBounds = listNodes.first().boundsInRoot
                val centerY = (switchBounds.top + switchBounds.bottom) / 2f
                if (centerY > listBounds.top + 24f && centerY < listBounds.bottom - 24f) {
                    break
                }
            }
            composeRule.onNodeWithTag("settings_lazy_column").performTouchInput {
                swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f)
            }
            composeRule.mainClock.advanceTimeByFrame()
            swipes++
        }

        // Let any residual LazyColumn fling settle so the click hits the Switch rather than stopping a fling
        composeRule.mainClock.advanceTimeBy(1_000L)

        val swipedNodes = composeRule.onAllNodesWithTag("settings_cin_required_switch").fetchSemanticsNodes()
        val listBoundsDbg = composeRule.onAllNodesWithTag("settings_lazy_column").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        val switchBoundsDbg = swipedNodes.firstOrNull()?.boundsInRoot

        composeRule.onNodeWithTag("settings_cin_required_switch").assertIsDisplayed().performClick()

        val deadline = System.currentTimeMillis() + 5_000L
        while (viewModel.isCinRequired.value && System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeByFrame()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        val persistedNow = runBlocking { prefsRepo.isCinRequired.first() }
        assertFalse(
            "Expected isCinRequired=false (persisted=$persistedNow, swipes=$swipes, switchBounds=$switchBoundsDbg, listBounds=$listBoundsDbg, toast=${org.robolectric.shadows.ShadowToast.getTextOfLatestToast()})",
            viewModel.isCinRequired.value
        )
        assertFalse(persistedNow)
    }

    @Test
    fun `newClientDialog removes CIN number field and title while keeping plafond presets and CIN info`() {
        val prefsRepo = UserPreferencesRepository(app)
        runBlocking {
            prefsRepo.setCinRequired(false)
        }
        val viewModel = CarnetViewModel(app)
        composeRule.setContent {
            MyApplicationTheme {
                NewClientDialog(
                    viewModel = viewModel,
                    onDismiss = {}
                )
            }
        }

        // Wait until optional CIN setting propagates to NewClientDialog
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("new_client_plafond_input").fetchSemanticsNodes().isNotEmpty() &&
                !viewModel.isCinRequired.value
        }

        // Removed CIN number field & Pièces & numéro CIN title
        composeRule.onNodeWithTag("new_client_cin_input").assertDoesNotExist()
        composeRule.onNodeWithText("Numéro CIN").assertDoesNotExist()
        composeRule.onNodeWithText("Pièces & numéro CIN").assertDoesNotExist()

        // Plafond starts empty by default (no "50000" pre-filled)
        composeRule.onNodeWithTag("new_client_plafond_input").performScrollTo().assert(hasText(""))

        // Quick preset chips populate plafond when tapped
        composeRule.onNodeWithTag("plafond_chip_5000").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plafond_chip_10000").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plafond_chip_100000").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plafond_chip_1000000").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("plafond_chip_100000").performClick()
        composeRule.onNodeWithTag("new_client_plafond_input").assert(hasText("100000"))

        // Discreet info icon reveals settings message when clicked
        composeRule.onNodeWithTag("cin_info_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("cin_info_message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "L'obligation du CIN peut être activée ou désactivée dans les « Paramètres »."
        ).assertIsDisplayed()

        // CIN Recto / Verso cards remain accessible and submitting without CIN number succeeds validation up to photo
        composeRule.onNodeWithTag("cin_recto_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cin_verso_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("new_client_nom_input").performScrollTo().performTextInput("RAKOTO")
        composeRule.onNodeWithTag("new_client_prenom_input").performScrollTo().performTextInput("Jean")
        composeRule.onNodeWithTag("new_client_phone_input").performScrollTo().performTextInput("0341234567")
        composeRule.onNodeWithTag("new_client_address_input").performScrollTo().performTextInput("Analakely")
        composeRule.onNodeWithTag("new_client_submit_button").performClick()

        // Only photo validation should block submission, NOT CIN
        composeRule.onNodeWithText("La photo du client est obligatoire.").assertIsDisplayed()
        composeRule.onNodeWithText("Le numéro CIN est obligatoire.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `settingsScreen uses simplified CIN and PIN labels without subtitles and compact PIN dialog`() {
        runBlocking {
            UserPreferencesRepository(app).setSecurityPin("")
        }
        val viewModel = CarnetViewModel(app)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyApplicationTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        // Scroll to CIN row
        repeat(10) {
            val nodes = composeRule.onAllNodesWithTag("settings_cin_required_switch").fetchSemanticsNodes()
            val listNodes = composeRule.onAllNodesWithTag("settings_lazy_column").fetchSemanticsNodes()
            if (nodes.isNotEmpty() && listNodes.isNotEmpty()) {
                val switchBounds = nodes.first().boundsInRoot
                val listBounds = listNodes.first().boundsInRoot
                val centerY = (switchBounds.top + switchBounds.bottom) / 2f
                if (centerY > listBounds.top + 24f && centerY < listBounds.bottom - 24f) return@repeat
            }
            composeRule.onNodeWithTag("settings_lazy_column").performTouchInput {
                swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f)
            }
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.mainClock.advanceTimeBy(500L)

        composeRule.onNodeWithText("Numéro CIN").assertIsDisplayed()
        composeRule.onNodeWithText("Numéro CIN obligatoire").assertDoesNotExist()
        composeRule.onNodeWithText("Exigé lors de l'ajout d'un nouveau client").assertDoesNotExist()

        // Scroll to Security section
        composeRule.onNode(hasScrollAction()).performScrollToIndex(1)
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("Protection par Code PIN").assertIsDisplayed()
        composeRule.onNodeWithText("Protection par Code PIN (4 à 6 chiffres)").assertDoesNotExist()
        composeRule.onNodeWithText("Aucun code configuré").assertDoesNotExist()
        composeRule.onNodeWithText("Code configuré", substring = true).assertDoesNotExist()

        // Open streamlined PIN dialog
        composeRule.onNodeWithTag("settings_pin_switch").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("Code PIN").assertIsDisplayed()
        composeRule.onNodeWithText("Code (4 à 6 chiffres)").assertIsDisplayed()
        composeRule.onNodeWithText("Saisissez un code secret", substring = true).assertDoesNotExist()
    }

    @Test
    fun `homeScreen shows saved clients immediately on first load and supports pull to refresh`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-home-immediate-${System.currentTimeMillis()}",
            nom = "ANDRIANA",
            prenom = "Tiana",
            telephone = "+261 34 77 888 99",
            residence = "Ivandry",
            plafondCredit = 75000L
        )
        runBlocking {
            repo.insertClient(client)
        }
        val viewModel = CarnetViewModel(app)

        composeRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    viewModel = viewModel,
                    onNavigateToNewCredit = {},
                    onNavigateToSettings = {},
                    onSelectClient = {},
                    onOpenNewClientDialog = {},
                    playEntranceCascade = true
                )
            }
        }

        // Wait until Room Flow emits and verify client card is immediately visible without manual refresh
        composeRule.waitUntil(5_000L) {
            viewModel.filteredClients.value.any { it.client.id == client.id }
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.onNodeWithText(client.nomComplet).performScrollTo().assertIsDisplayed()

        // Pull-to-refresh container exists and refreshData runs cleanly
        composeRule.onNodeWithTag("home_pull_to_refresh").assertIsDisplayed()
        composeRule.onNodeWithTag("home_client_list").performTouchInput {
            swipeDown()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(client.nomComplet).assertIsDisplayed()
    }

    @Test
    fun `authScreen does not auto launch facial recognition on startup by default`() {
        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(
                    isPinConfigured = true,
                    pinLength = 4,
                    isFingerprintEnabled = false,
                    isFaceAuthEnabled = true,
                    faceTemplateSerialized = "1.0,2.0,3.0",
                    onVerifyPin = { false },
                    onAuthenticated = {},
                    onSetNewPin = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Face scanner dialog should NOT auto-open on startup
        composeRule.onNodeWithTag("face_scanner_dialog").assertDoesNotExist()
        // PIN keypad remains directly usable
        composeRule.onNodeWithTag("pin_key_1").assertIsDisplayed()
    }

    @Test
    fun `touchSignaturePad clear button is icon only with no Effacer text`() {
        composeRule.setContent {
            MyApplicationTheme {
                TouchSignaturePad(
                    onSignatureCaptured = {}
                )
            }
        }

        // Draw a stroke on the signature area
        composeRule.onNodeWithText("✍️ Signer au doigt au-dessus de la ligne").assertIsDisplayed()
        composeRule.onNodeWithText("✍️ Signer au doigt au-dessus de la ligne").performTouchInput {
            swipeRight()
        }
        composeRule.waitForIdle()

        // Clear button should appear as icon-only without "Effacer" text
        composeRule.onNodeWithTag("signature_clear_button").assertIsDisplayed()
        composeRule.onNodeWithText("Effacer").assertDoesNotExist()

        // Tapping clear resets the pad
        composeRule.onNodeWithTag("signature_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("✍️ Signer au doigt au-dessus de la ligne").assertIsDisplayed()
    }

    @Test
    fun `paymentScreen captures geolocation and timestamp automatically when permitted`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-pay-loc-${System.currentTimeMillis()}",
            nom = "RAZAFY",
            prenom = "Noro",
            telephone = "+261 33 44 555 66",
            residence = "Antanimena",
            plafondCredit = 100000L
        )
        runBlocking {
            repo.insertClient(client)
            repo.recordCreditTransaction(
                clientId = client.id,
                dateCredit = System.currentTimeMillis() - 10_000L,
                dateRemboursementPrevue = null,
                grandTotal = 20000L,
                acompteVerse = 0L,
                raison = "Achat",
                signatureUri = null,
                items = listOf("Huile" to (20000L to 1.0))
            )
        }

        org.robolectric.Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val locationManager = app.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
        val shadowLm = org.robolectric.Shadows.shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        @Suppress("DEPRECATION")
        shadowLm.setLastKnownLocation(
            LocationManager.GPS_PROVIDER,
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = -18.90123
                longitude = 47.52345
                accuracy = 15f
                time = System.currentTimeMillis()
            }
        )

        val viewModel = CarnetViewModel(app)
        var navigatedBack = false
        composeRule.setContent {
            MyApplicationTheme {
                PaymentScreen(
                    viewModel = viewModel,
                    initialClientId = client.id,
                    onBack = { navigatedBack = true }
                )
            }
        }

        composeRule.waitUntil(5_000L) {
            viewModel.allClientsWithBalances.value.any { it.client.id == client.id && it.soldeDu == 20000L }
        }

        composeRule.onNodeWithText("Tout solder").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("submit_payment_button"))
        composeRule.onNodeWithTag("submit_payment_button").performClick()

        val deadline = System.currentTimeMillis() + 8_000L
        while (!navigatedBack && System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        assertTrue("Expected payment to complete and call onBack", navigatedBack)

        val savedTxs = runBlocking { db.transactionDao().getTransactionsWithItemsForClient(client.id).first() }
        val paymentTx = savedTxs.first { it.transaction.type == "REMBOURSEMENT" }.transaction
        assertEquals(CreditLocationHelper.STATUS_CAPTURED, paymentTx.locationStatus)
        assertEquals(-18.90123, paymentTx.locationLatitude!!, 0.0001)
        assertEquals(47.52345, paymentTx.locationLongitude!!, 0.0001)
        assertTrue(paymentTx.dateCredit > 0L)
    }

    @Test
    fun `paymentScreen rationale skip still saves payment offline with PERMISSION_DENIED status`() {
        org.robolectric.Shadows.shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-pay-skip-${System.currentTimeMillis()}",
            nom = "RASOANIRINA",
            prenom = "Fanja",
            telephone = "+261 34 88 999 00",
            residence = "Behoririka",
            plafondCredit = 100000L
        )
        runBlocking {
            repo.insertClient(client)
            repo.recordCreditTransaction(
                clientId = client.id,
                dateCredit = System.currentTimeMillis() - 10_000L,
                dateRemboursementPrevue = null,
                grandTotal = 15000L,
                acompteVerse = 0L,
                raison = "Achat",
                signatureUri = null,
                items = listOf("Sucre" to (15000L to 1.0))
            )
        }

        val viewModel = CarnetViewModel(app)
        var navigatedBack = false
        composeRule.setContent {
            MyApplicationTheme {
                PaymentScreen(
                    viewModel = viewModel,
                    initialClientId = client.id,
                    onBack = { navigatedBack = true }
                )
            }
        }

        composeRule.waitUntil(5_000L) {
            viewModel.allClientsWithBalances.value.any { it.client.id == client.id && it.soldeDu == 15000L }
        }

        composeRule.onNodeWithText("Tout solder").performClick()
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("submit_payment_button"))
        composeRule.onNodeWithTag("submit_payment_button").performClick()

        composeRule.onNodeWithText("Localisation du payement").assertIsDisplayed()
        composeRule.onNodeWithTag("payment_location_rationale_skip_button").performClick()

        val deadline = System.currentTimeMillis() + 8_000L
        while (!navigatedBack && System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        assertTrue("Expected payment to complete when location is skipped", navigatedBack)

        val savedTxs = runBlocking { db.transactionDao().getTransactionsWithItemsForClient(client.id).first() }
        val paymentTx = savedTxs.first { it.transaction.type == "REMBOURSEMENT" }.transaction
        assertEquals(CreditLocationHelper.STATUS_PERMISSION_DENIED, paymentTx.locationStatus)
    }

    @Test
    fun `payment transactionCard and receiptSuccessDialog show timestamp and satellite map`() {
        val client = Client(
            id = "cli-pay-disp",
            nom = "RAZAFY",
            prenom = "Noro",
            telephone = "+261 33 44 555 66",
            residence = "Antanimena"
        )
        val paymentTx = TransactionEntity(
            id = "tx-pay-loc-1",
            clientId = client.id,
            type = "REMBOURSEMENT",
            dateCredit = 1710000000000L,
            grandTotal = 20000L,
            acompteVerse = 20000L,
            resteAPayer = 0L,
            raison = "Règlement par Espèces",
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "abcdef1234567890abcdef1234567890",
            statutPaiement = "SOLDE",
            locationLatitude = -18.90123,
            locationLongitude = 47.52345,
            locationAccuracy = 15f,
            locationCapturedAt = 1710000000000L,
            locationLabel = "Madagascar, Analamanga, Antananarivo",
            locationStatus = CreditLocationHelper.STATUS_CAPTURED
        )

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TransactionCard(
                        txWithItems = TransactionWithItems(paymentTx, emptyList()),
                        onShareClick = {}
                    )
                    ReceiptSuccessDialog(
                        client = client,
                        transaction = paymentTx,
                        receiptText = "Recu",
                        onDismiss = {}
                    )
                }
            }
        }

        // Verify ReceiptSuccessDialog displays Payement timestamp, address, and satellite mini-map
        composeRule.onNodeWithText("Payement Enregistré !").assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_timestamp", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_location_address", useUnmergedTree = true)
            .performScrollTo()
            .assert(hasText("Madagascar, Analamanga, Antananarivo"))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("receipt_location_minimap").performScrollTo().assertIsDisplayed()

        // Close dialog then verify TransactionCard expanded payment details
        composeRule.onNodeWithText("Fermer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Voir les détails").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Localisation du payement", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("transaction_timestamp_${paymentTx.id}", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("credit_location_minimap_${paymentTx.id}", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `whatsapp receipt for geolocated REMBOURSEMENT includes location section`() {
        val db = AppDatabase.getInstance(app)
        val repo = LedgerRepository(db)
        val client = Client(
            id = "cli-wa-loc",
            nom = "RAKOTO",
            prenom = "Mamy",
            telephone = "+261 34 11 222 33",
            residence = "Analakely"
        )
        val paymentTx = TransactionEntity(
            id = "tx-wa-pay-1",
            clientId = client.id,
            type = "REMBOURSEMENT",
            dateCredit = 1710000000000L,
            grandTotal = 15000L,
            acompteVerse = 15000L,
            resteAPayer = 0L,
            raison = "Règlement par Espèces",
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "abcdef1234567890",
            statutPaiement = "SOLDE",
            locationLatitude = -18.90123,
            locationLongitude = 47.52345,
            locationAccuracy = 12f,
            locationCapturedAt = 1710000000000L,
            locationLabel = "Madagascar, Analamanga, Antananarivo",
            locationStatus = CreditLocationHelper.STATUS_CAPTURED
        )

        val receipt = repo.buildWhatsAppReceipt(
            shopName = "Épicerie Hitrosa",
            client = client,
            transaction = paymentTx,
            items = emptyList()
        )

        assertTrue(receipt.contains("📍 Lieu : Madagascar, Analamanga, Antananarivo"))
    }

    @Test
    fun `authScreen displays Face ID icon for biometric unlock button`() {
        val sampleTemplate = FaceRecognitionHelper.serializeTemplate(
            FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { 0.1f }
        )

        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(
                    isPinConfigured = true,
                    pinLength = 4,
                    isFingerprintEnabled = false,
                    isFaceAuthEnabled = true,
                    faceTemplateSerialized = sampleTemplate,
                    onVerifyPin = { true },
                    onAuthenticated = {},
                    onSetNewPin = {}
                )
            }
        }

        composeRule.onNodeWithTag("auth_header_title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_face_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_biometric_face_icon", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `homeScreen search bar has camera button that opens photo search dialog`() {
        val viewModel = CarnetViewModel(app)
        composeRule.setContent {
            MyApplicationTheme {
                HomeScreen(
                    viewModel = viewModel,
                    onNavigateToNewCredit = {},
                    onNavigateToSettings = {},
                    onSelectClient = {},
                    onOpenNewClientDialog = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_search_camera_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_camera_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("photo_search_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("photo_search_camera_option").assertIsDisplayed()
        composeRule.onNodeWithTag("photo_search_gallery_option").assertIsDisplayed()
    }

    @Test
    fun `newClientDialog info tooltip renders to the left of info button and fits within screen`() {
        val viewModel = CarnetViewModel(app)
        composeRule.setContent {
            MyApplicationTheme {
                NewClientDialog(
                    viewModel = viewModel,
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("cin_info_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cin_info_message").performScrollTo().assertIsDisplayed()

        val tooltipBounds = composeRule.onNodeWithTag("cin_info_message").getBoundsInRoot()
        val buttonBounds = composeRule.onNodeWithTag("cin_info_button").getBoundsInRoot()

        assertTrue(
            "Tooltip left (${tooltipBounds.left}) must be >= 0 on screen",
            tooltipBounds.left >= 0.dp
        )
        assertTrue(
            "Tooltip right (${tooltipBounds.right}) must be to the left of info button left (${buttonBounds.left})",
            tooltipBounds.right <= buttonBounds.left + 1.dp
        )
    }

    @Test
    fun `faceRecognitionHelper validates human face landmarks and rejects non-human objects`() {
        val box = android.graphics.Rect(100, 100, 300, 340)

        // Valid human face with eyes, nose, and mouth in anatomical vertical order
        val valid = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 180f),
            rightEye = android.graphics.PointF(240f, 180f),
            noseBase = android.graphics.PointF(200f, 230f),
            mouthPoint = android.graphics.PointF(200f, 285f),
            headEulerAngleX = 2f,
            headEulerAngleY = -3f,
            headEulerAngleZ = 1f,
            leftEyeOpenProbability = 0.92f,
            rightEyeOpenProbability = 0.90f
        )
        assertEquals(FaceRecognitionHelper.HumanFaceValidationResult.VALID, valid)

        // Missing facial features (e.g., object/texture falsely boxed without nose/mouth)
        val missingFeatures = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 180f),
            rightEye = android.graphics.PointF(240f, 180f),
            noseBase = null,
            mouthPoint = null,
            headEulerAngleX = 0f,
            headEulerAngleY = 0f,
            headEulerAngleZ = 0f,
            leftEyeOpenProbability = 0.9f,
            rightEyeOpenProbability = 0.9f
        )
        assertEquals(
            FaceRecognitionHelper.HumanFaceValidationResult.MISSING_FACIAL_FEATURES,
            missingFeatures
        )

        // Disordered landmarks (e.g., inverted pattern, not a human face)
        val invertedOrder = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 260f),
            rightEye = android.graphics.PointF(240f, 260f),
            noseBase = android.graphics.PointF(200f, 170f),
            mouthPoint = android.graphics.PointF(200f, 285f),
            headEulerAngleX = 0f,
            headEulerAngleY = 0f,
            headEulerAngleZ = 0f,
            leftEyeOpenProbability = 0.9f,
            rightEyeOpenProbability = 0.9f
        )
        assertEquals(
            FaceRecognitionHelper.HumanFaceValidationResult.MISSING_FACIAL_FEATURES,
            invertedOrder
        )

        // Eyes closed rejected
        val eyesClosed = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 180f),
            rightEye = android.graphics.PointF(240f, 180f),
            noseBase = android.graphics.PointF(200f, 230f),
            mouthPoint = android.graphics.PointF(200f, 285f),
            headEulerAngleX = 0f,
            headEulerAngleY = 0f,
            headEulerAngleZ = 0f,
            leftEyeOpenProbability = 0.05f,
            rightEyeOpenProbability = 0.90f
        )
        assertEquals(
            FaceRecognitionHelper.HumanFaceValidationResult.EYES_CLOSED,
            eyesClosed
        )
    }

    @Test
    fun `faceRecognitionHelper enforces strict framing and sharpness on enrollment while relaxing unlock`() {
        val box = android.graphics.Rect(100, 100, 300, 340)

        // Strict enrollment rejects tilted face (yaw = 22f), while relaxed unlock accepts it
        val tiltedEnroll = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 180f),
            rightEye = android.graphics.PointF(240f, 180f),
            noseBase = android.graphics.PointF(200f, 230f),
            mouthPoint = android.graphics.PointF(200f, 285f),
            headEulerAngleX = 0f,
            headEulerAngleY = 22f,
            headEulerAngleZ = 0f,
            leftEyeOpenProbability = 0.85f,
            rightEyeOpenProbability = 0.85f,
            strictEnrollment = true
        )
        assertEquals(FaceRecognitionHelper.HumanFaceValidationResult.NOT_FRONTAL, tiltedEnroll)

        val tiltedUnlock = FaceRecognitionHelper.validateHumanFaceGeometry(
            boundingBox = box,
            imageWidth = 480,
            imageHeight = 640,
            leftEye = android.graphics.PointF(160f, 180f),
            rightEye = android.graphics.PointF(240f, 180f),
            noseBase = null,
            mouthPoint = null,
            headEulerAngleX = 0f,
            headEulerAngleY = 22f,
            headEulerAngleZ = 0f,
            leftEyeOpenProbability = 0.85f,
            rightEyeOpenProbability = 0.85f,
            strictEnrollment = false
        )
        assertEquals(FaceRecognitionHelper.HumanFaceValidationResult.VALID, tiltedUnlock)
        assertTrue(FaceRecognitionHelper.UNLOCK_MATCH_THRESHOLD < FaceRecognitionHelper.MATCH_THRESHOLD)

        // Sharpness & brightness metrics distinguish crisp facial contrast vs dark/blurry crop
        val darkBlurBitmap = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        darkBlurBitmap.eraseColor(android.graphics.Color.rgb(18, 18, 18))
        val darkMetrics = FaceRecognitionHelper.evaluateCropSharpnessAndBrightness(
            darkBlurBitmap,
            android.graphics.Rect(10, 10, 110, 110)
        )
        assertTrue(darkMetrics.meanLuminance < 42f)
        assertTrue(darkMetrics.sharpnessScore < 4.2f)
        darkBlurBitmap.recycle()

        val crispBitmap = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        crispBitmap.eraseColor(android.graphics.Color.rgb(165, 130, 110))
        val canvas = android.graphics.Canvas(crispBitmap)
        val darkPaint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(30, 25, 22) }
        canvas.drawRect(30f, 35f, 48f, 45f, darkPaint)
        canvas.drawRect(72f, 35f, 90f, 45f, darkPaint)
        canvas.drawRect(56f, 52f, 64f, 70f, darkPaint)
        canvas.drawRect(44f, 82f, 76f, 90f, darkPaint)
        val crispMetrics = FaceRecognitionHelper.evaluateCropSharpnessAndBrightness(
            crispBitmap,
            android.graphics.Rect(10, 10, 110, 110)
        )
        assertTrue(crispMetrics.meanLuminance in 42f..228f)
        assertTrue("Expected crisp sharpness >= 7.5, got ${crispMetrics.sharpnessScore}", crispMetrics.sharpnessScore >= 7.5f)

        val tiny = android.graphics.Bitmap.createScaledBitmap(crispBitmap, 10, 10, true)
        val blurredBitmap = android.graphics.Bitmap.createScaledBitmap(tiny, 120, 120, true)
        val blurredMetrics = FaceRecognitionHelper.evaluateCropSharpnessAndBrightness(
            blurredBitmap,
            android.graphics.Rect(10, 10, 110, 110)
        )
        assertTrue(
            "Expected blurred sharpness (${blurredMetrics.sharpnessScore}) < 7.5",
            blurredMetrics.sharpnessScore < 7.5f
        )
        tiny.recycle()
        blurredBitmap.recycle()
        crispBitmap.recycle()
    }

    @Test
    fun `payment transactionCard hides summary details when collapsed and reveals them when expanded`() {
        val paymentTx = TransactionEntity(
            id = "tx-pay-collapsed",
            clientId = "cli-1",
            type = "REMBOURSEMENT",
            dateCredit = 1710000000000L,
            grandTotal = 20000L,
            acompteVerse = 35000L,
            resteAPayer = 15000L,
            raison = "Règlement par Espèces",
            previousHash = CryptoSecurity.GENESIS_HASH,
            currentHash = "abcdef1234567890abcdef1234567890",
            statutPaiement = "PARTIEL",
            locationLatitude = -18.90123,
            locationLongitude = 47.52345,
            locationAccuracy = 15f,
            locationCapturedAt = 1710000000000L,
            locationLabel = "Madagascar, Analamanga, Antananarivo",
            locationStatus = CreditLocationHelper.STATUS_CAPTURED
        )
        val expectedRef = CryptoSecurity.generateReferenceCode(paymentTx.id, paymentTx.type)

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TransactionCard(
                        txWithItems = TransactionWithItems(paymentTx, emptyList()),
                        onShareClick = {}
                    )
                }
            }
        }

        // Collapsed ("Masquer les détails"): ONLY title, ref, amount, and date/time are visible
        composeRule.onNodeWithText("Règlement").assertIsDisplayed()
        composeRule.onNodeWithText(expectedRef).assertIsDisplayed()
        composeRule.onNodeWithText("-20", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Voir les détails").assertIsDisplayed()

        composeRule.onNodeWithText("Solde avant règlement :").assertDoesNotExist()
        composeRule.onNodeWithText("Mode de règlement :").assertDoesNotExist()
        composeRule.onNodeWithText("Nouveau solde restant :").assertDoesNotExist()
        composeRule.onNodeWithText("Localisation du payement").assertDoesNotExist()

        // Expand ("Voir les détails"): detailed summary and geolocation appear
        composeRule.onNodeWithText("Voir les détails").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Solde avant règlement :", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Mode de règlement :", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Nouveau solde restant :", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Localisation du payement", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }
}

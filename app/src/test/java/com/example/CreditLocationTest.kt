package com.example

import android.Manifest
import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.location.CreditLocationData
import com.example.data.location.CreditLocationHelper
import com.example.data.model.Client
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionWithItems
import com.example.data.repository.LedgerRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.ui.components.TransactionCard
import com.example.ui.screens.NewCreditScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLocationManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class CreditLocationAndroid10Test {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
    }

    @Test
    fun `captureCurrentLocation returns PERMISSION_DENIED on Android 10 when permissions are not granted`() = runBlocking<Unit> {
        shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        val result = CreditLocationHelper.captureCurrentLocation(context)
        assertEquals(CreditLocationHelper.STATUS_PERMISSION_DENIED, result.status)
        assertNull(result.latitude)
        assertNull(result.longitude)
    }

    @Test
    fun `captureCurrentLocation returns LOCATION_DISABLED on Android 10 when location services are off`() = runBlocking<Unit> {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm: ShadowLocationManager = shadowOf(locationManager)
        shadowLm.setLocationEnabled(false)

        val result = CreditLocationHelper.captureCurrentLocation(context)
        assertEquals(CreditLocationHelper.STATUS_LOCATION_DISABLED, result.status)
        assertNull(result.latitude)
        assertNull(result.longitude)
    }

    @Test
    fun `captureCurrentLocation captures offline last known coordinates on Android 10`() = runBlocking<Unit> {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm: ShadowLocationManager = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val mockLoc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = -18.87919
            longitude = 47.50791
            accuracy = 14.5f
            time = System.currentTimeMillis()
        }
        @Suppress("DEPRECATION")
        shadowLm.setLastKnownLocation(LocationManager.GPS_PROVIDER, mockLoc)

        val result = CreditLocationHelper.captureCurrentLocation(context)
        assertEquals(CreditLocationHelper.STATUS_CAPTURED, result.status)
        assertNotNull(result.latitude)
        assertNotNull(result.longitude)
        assertEquals(-18.87919, result.latitude!!, 0.0001)
        assertEquals(47.50791, result.longitude!!, 0.0001)
        assertEquals(14.5f, result.accuracyMeters!!, 0.1f)
        assertNotNull(result.capturedAt)
    }

    @Test
    fun `captureCurrentLocation returns UNAVAILABLE on Android 10 when no provider yields fix`() = runBlocking<Unit> {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm: ShadowLocationManager = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowLm.setProviderEnabled(LocationManager.PASSIVE_PROVIDER, false)

        val result = CreditLocationHelper.captureCurrentLocation(context)
        assertEquals(CreditLocationHelper.STATUS_UNAVAILABLE, result.status)
        assertNull(result.latitude)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreditLocationFeatureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: LedgerRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LedgerRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `migration 5 to 6 preserves legacy transactions and supports location fields`() = runBlocking<Unit> {
        val dbName = "migration_v5_v6_test.db"
        app.deleteDatabase(dbName)

        val v5Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS clients (
                                id TEXT NOT NULL PRIMARY KEY,
                                nom TEXT NOT NULL,
                                prenom TEXT,
                                telephone TEXT NOT NULL,
                                residence TEXT NOT NULL,
                                cin TEXT,
                                matricule TEXT,
                                plafond_credit INTEGER NOT NULL,
                                note TEXT,
                                photo_uri TEXT,
                                photo_cin_uri TEXT,
                                photo_cin_verso_uri TEXT,
                                empreinte_uri TEXT,
                                statut TEXT NOT NULL DEFAULT 'ACTIF',
                                created_at INTEGER NOT NULL,
                                updated_at INTEGER NOT NULL DEFAULT 0
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS transactions (
                                id TEXT NOT NULL PRIMARY KEY,
                                client_id TEXT NOT NULL,
                                type TEXT NOT NULL,
                                date_credit INTEGER NOT NULL,
                                date_remboursement_prevue INTEGER,
                                grand_total INTEGER NOT NULL,
                                acompte_verse INTEGER NOT NULL,
                                reste_a_payer INTEGER NOT NULL,
                                raison TEXT,
                                signature_uri TEXT,
                                previous_hash TEXT NOT NULL,
                                current_hash TEXT NOT NULL,
                                statut_paiement TEXT NOT NULL,
                                is_emissaire INTEGER NOT NULL,
                                emissaire_nom TEXT,
                                emissaire_lien TEXT,
                                emissaire_telephone TEXT,
                                emissaire_confirmation TEXT,
                                emissaire_photo_uri TEXT,
                                created_at INTEGER NOT NULL,
                                FOREIGN KEY(client_id) REFERENCES clients(id) ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_transactions_client_id ON transactions(client_id)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS transaction_items (
                                id TEXT NOT NULL PRIMARY KEY,
                                transaction_id TEXT NOT NULL,
                                designation TEXT NOT NULL,
                                prix_unitaire INTEGER NOT NULL,
                                quantite REAL NOT NULL,
                                total_ligne INTEGER NOT NULL,
                                FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_transaction_items_transaction_id ON transaction_items(transaction_id)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        v5Helper.writableDatabase.use { sqlite ->
            sqlite.execSQL(
                "INSERT INTO clients (id, nom, telephone, residence, plafond_credit, created_at) VALUES ('c1', 'Rakoto', '+261 34 00 000 00', 'Tana', 50000, 1000)"
            )
            sqlite.execSQL(
                """
                INSERT INTO transactions (
                    id, client_id, type, date_credit, grand_total, acompte_verse, reste_a_payer,
                    previous_hash, current_hash, statut_paiement, is_emissaire, created_at
                ) VALUES ('tx-legacy', 'c1', 'CREDIT', 1000, 10000, 0, 10000, '0000', 'hash1', 'NON_PAYE', 0, 1000)
                """.trimIndent()
            )
        }
        v5Helper.close()

        val migratedDb = Room.databaseBuilder(app, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6
            )
            .build()

        val txs = migratedDb.transactionDao().getAllTransactionsChronological()
        assertEquals(1, txs.size)
        assertEquals("tx-legacy", txs[0].id)
        assertNull(txs[0].locationStatus)
        assertNull(txs[0].locationLatitude)

        val repo = LedgerRepository(migratedDb)
        val newTx = repo.recordCreditTransaction(
            clientId = "c1",
            dateCredit = 2000L,
            dateRemboursementPrevue = null,
            grandTotal = 25000L,
            acompteVerse = 5000L,
            raison = "Test loc",
            signatureUri = null,
            items = listOf("Sucre" to (5000L to 5.0)),
            locationData = CreditLocationData(
                latitude = -18.91,
                longitude = 47.52,
                accuracyMeters = 18f,
                capturedAt = 2000L,
                label = "Analakely, Antananarivo",
                status = CreditLocationHelper.STATUS_CAPTURED
            )
        )
        assertEquals(CreditLocationHelper.STATUS_CAPTURED, newTx.locationStatus)
        assertEquals("Analakely, Antananarivo", newTx.locationLabel)

        migratedDb.close()
        app.deleteDatabase(dbName)
    }

    @Test
    fun `transactionCard displays captured coordinates and copies to clipboard`() {
        val tx = TransactionEntity(
            id = "tx-loc-1",
            clientId = "c1",
            type = "CREDIT",
            dateCredit = 1_700_000_000_000L,
            grandTotal = 20000L,
            acompteVerse = 0L,
            resteAPayer = 20000L,
            previousHash = "0000",
            currentHash = "abcdef1234567890",
            locationLatitude = -18.87919,
            locationLongitude = 47.50791,
            locationAccuracy = 12f,
            locationCapturedAt = 1_700_000_000_000L,
            locationLabel = "Analakely, Antananarivo",
            locationStatus = CreditLocationHelper.STATUS_CAPTURED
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

        // Expand card details
        composeRule.onNodeWithText("Voir les détails").performScrollTo().performClick()

        composeRule.onNodeWithTag("credit_location_card_tx-loc-1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("credit_location_address_tx-loc-1", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("-18.87919, 47.50791").assertDoesNotExist()
        composeRule.onNodeWithTag("copy_location_button_tx-loc-1", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_map_button_tx-loc-1", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("copy_location_button_tx-loc-1").performScrollTo().performClick()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("-18.87919, 47.50791", copied)
    }

    @Test
    fun `transactionCard displays fallback status for unavailable and legacy credits`() {
        val unavailableTx = TransactionEntity(
            id = "tx-unavail",
            clientId = "c1",
            type = "CREDIT",
            dateCredit = 1_700_000_000_000L,
            grandTotal = 15000L,
            acompteVerse = 0L,
            resteAPayer = 15000L,
            previousHash = "0000",
            currentHash = "hash1",
            locationStatus = CreditLocationHelper.STATUS_LOCATION_DISABLED
        )

        composeRule.setContent {
            MyApplicationTheme {
                TransactionCard(
                    txWithItems = TransactionWithItems(unavailableTx, emptyList()),
                    onShareClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Voir les détails").performClick()
        composeRule.onNodeWithText("Localisation désactivée").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_location_button_tx-unavail").assertDoesNotExist()
        assertEquals(
            "Non enregistrée (ancien crédit)",
            CreditLocationHelper.statusDisplayText(null)
        )
    }

    @Test
    fun `newCreditScreen rationale skip still saves credit offline with PERMISSION_DENIED status`() {
        shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        val liveDb = AppDatabase.getInstance(app)
        val liveRepo = LedgerRepository(liveDb)
        val client = Client(
            id = "cli-loc-${System.currentTimeMillis()}",
            nom = "Andria",
            telephone = "+261 38 11 222 33",
            residence = "Antsirabe",
            plafondCredit = 100000L
        )
        runBlocking {
            UserPreferencesRepository(app).markInitialCleanDone()
            liveRepo.insertClient(client)
        }
        val viewModel = CarnetViewModel(app)
        val insertedClient = runBlocking { liveDb.clientDao().getClientById(client.id) }
        assertNotNull("Client must exist in liveDb before NewCreditScreen", insertedClient)

        var navigatedBack = false
        composeRule.setContent {
            MyApplicationTheme {
                NewCreditScreen(
                    viewModel = viewModel,
                    initialClientId = client.id,
                    onBack = { navigatedBack = true },
                    onOpenNewClientDialog = {}
                )
            }
        }

        // Scroll LazyColumn down to article fields
        repeat(4) {
            if (composeRule.onAllNodesWithTag("article_designation_0").fetchSemanticsNodes().isEmpty()) {
                composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            }
        }
        composeRule.onNodeWithTag("article_designation_0").performTextInput("Riz")
        composeRule.onNodeWithTag("article_price_0").performTextInput("12000")
        composeRule.onNodeWithTag("article_qty_0").performTextInput("1")

        // Scroll LazyColumn down to submit button
        repeat(6) {
            if (composeRule.onAllNodesWithTag("submit_credit_button").fetchSemanticsNodes().isEmpty()) {
                composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            }
        }
        composeRule.onNodeWithTag("submit_credit_button").performClick()

        // Aucune modale d'autorisation personnalisée ne doit bloquer l'octroi du crédit
        composeRule.onNodeWithText("Localisation du crédit").assertDoesNotExist()
        composeRule.onNodeWithTag("location_rationale_skip_button").assertDoesNotExist()

        val deadline = System.currentTimeMillis() + 8_000L
        while (!navigatedBack && System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        val clientCountNow = runBlocking { liveDb.clientDao().getAllClients().first().size }
        assertTrue(
            "Expected onBack to be called after credit save; clientCount=$clientCountNow, latest toast=${org.robolectric.shadows.ShadowToast.getTextOfLatestToast()}",
            navigatedBack
        )

        val txs = runBlocking {
            liveDb.transactionDao().getTransactionsWithItemsForClient(client.id).first()
        }
        assertEquals(1, txs.size)
        val savedTx = txs[0].transaction
        assertEquals(12000L, savedTx.grandTotal)
        assertEquals(CreditLocationHelper.STATUS_PERMISSION_DENIED, savedTx.locationStatus)
        assertNull(savedTx.locationLatitude)
    }
}

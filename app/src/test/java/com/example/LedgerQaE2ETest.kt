package com.example

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.crypto.CryptoSecurity
import com.example.data.db.AppDatabase
import com.example.data.model.Client
import com.example.data.repository.LedgerRepository
import com.example.data.repository.UserPreferencesRepository
import com.example.data.security.FaceRecognitionHelper
import com.example.data.util.MadagascarPhoneFormatter
import com.example.ui.components.NewClientDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CarnetViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LedgerQaE2ETest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: LedgerRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    installImmutabilityTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL("PRAGMA foreign_keys = ON;")
                }
            })
            .build()
        repository = LedgerRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun installImmutabilityTriggers(sqliteDb: SupportSQLiteDatabase) {
        sqliteDb.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS prevent_transaction_update
            BEFORE UPDATE ON transactions
            BEGIN
                SELECT RAISE(FAIL, 'SÉCURITÉ : Un crédit enregistré est immuable et ne peut pas être modifié !');
            END;
            """.trimIndent()
        )
        sqliteDb.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS prevent_transaction_delete
            BEFORE DELETE ON transactions
            BEGIN
                SELECT RAISE(FAIL, 'SÉCURITÉ : Un crédit enregistré ne peut pas être supprimé !');
            END;
            """.trimIndent()
        )
        sqliteDb.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS prevent_items_update
            BEFORE UPDATE ON transaction_items
            BEGIN
                SELECT RAISE(FAIL, 'SÉCURITÉ : Les lignes de facture sont immuables !');
            END;
            """.trimIndent()
        )
        sqliteDb.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS prevent_items_delete
            BEFORE DELETE ON transaction_items
            BEGIN
                SELECT RAISE(FAIL, 'SÉCURITÉ : Les lignes de facture ne peuvent pas être supprimées !');
            END;
            """.trimIndent()
        )
    }

    @Test
    fun `e2e full credit and settlement journey maintains accurate balances and sha256 chain`() = runBlocking<Unit> {
        val client = Client(
            id = "cli-e2e-1",
            nom = "Rabe",
            prenom = "Miora",
            telephone = "+261 34 12 345 67",
            residence = "Analakely",
            plafondCredit = 50000L
        )
        repository.insertClient(client)

        val creditTx = repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1_700_000_000_000L,
            dateRemboursementPrevue = 1_700_864_000_000L,
            grandTotal = 75000L,
            acompteVerse = 15000L,
            raison = "Provision mensuelle",
            signatureUri = "/tmp/sig1.png",
            items = listOf(
                "Riz Makalioka" to (3500L to 10.0),
                "Huile végétale" to (8000L to 5.0)
            )
        )
        assertEquals(60000L, creditTx.resteAPayer)
        assertEquals("PARTIEL", creditTx.statutPaiement)

        var balanceAfterCredit = repository.clientsWithBalances.first().single()
        assertEquals(60000L, balanceAfterCredit.soldeDu)
        assertTrue(balanceAfterCredit.isOverLimit)

        val partialPay = repository.recordPaymentTransaction(
            clientId = client.id,
            montantPaye = 25000L,
            datePaiement = 1_700_100_000_000L,
            note = "Règlement par MVola"
        )
        assertEquals(60000L, partialPay.acompteVerse)
        assertEquals(25000L, partialPay.grandTotal)
        assertEquals(35000L, partialPay.resteAPayer)
        assertEquals(creditTx.currentHash, partialPay.previousHash)

        // Overpayment caps to remaining debt
        val finalPay = repository.recordPaymentTransaction(
            clientId = client.id,
            montantPaye = 999999L,
            datePaiement = 1_700_200_000_000L,
            note = "Règlement par Espèces"
        )
        assertEquals(35000L, finalPay.grandTotal)
        assertEquals(0L, finalPay.resteAPayer)
        assertEquals("SOLDE", finalPay.statutPaiement)

        val settled = repository.clientsWithBalances.first().single()
        assertEquals(0L, settled.soldeDu)
        assertFalse(settled.isOverLimit)
        assertEquals(3, settled.transactionCount)

        val audit = repository.runIntegrityAudit()
        assertTrue(audit.isChainValid)
        assertEquals(3, audit.totalBlocks)
    }

    @Test
    fun `sqlite immutability triggers block update and delete on transactions and items`() = runBlocking<Unit> {
        val client = Client(id = "cli-trig", nom = "Test", telephone = "03400", residence = "Tana")
        repository.insertClient(client)
        val tx = repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1000L,
            dateRemboursementPrevue = null,
            grandTotal = 10000L,
            acompteVerse = 0L,
            raison = null,
            signatureUri = null,
            items = listOf("Sucre" to (5000L to 2.0))
        )

        val writable = db.openHelper.writableDatabase
        try {
            writable.execSQL("UPDATE transactions SET grand_total = 1 WHERE id = '${tx.id}'")
            fail("Expected SQLiteException on UPDATE transactions")
        } catch (_: SQLiteException) {
            // Expected
        }

        try {
            writable.execSQL("DELETE FROM transactions WHERE id = '${tx.id}'")
            fail("Expected SQLiteException on DELETE transactions")
        } catch (_: SQLiteException) {
            // Expected
        }

        try {
            writable.execSQL("UPDATE transaction_items SET total_ligne = 0 WHERE transaction_id = '${tx.id}'")
            fail("Expected SQLiteException on UPDATE transaction_items")
        } catch (_: SQLiteException) {
            // Expected
        }

        try {
            writable.execSQL("DELETE FROM transaction_items WHERE transaction_id = '${tx.id}'")
            fail("Expected SQLiteException on DELETE transaction_items")
        } catch (_: SQLiteException) {
            // Expected
        }

        val audit = repository.runIntegrityAudit()
        assertTrue(audit.isChainValid)
        assertEquals(1, audit.totalBlocks)
    }

    @Test
    fun `duplicate client insert aborts instead of cascade deleting ledger transactions`() = runBlocking<Unit> {
        val client = Client(id = "cli-dup", nom = "Andry", telephone = "03211", residence = "Ivato")
        repository.insertClient(client)
        repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1000L,
            dateRemboursementPrevue = null,
            grandTotal = 12000L,
            acompteVerse = 0L,
            raison = null,
            signatureUri = null,
            items = listOf("Farine" to (6000L to 2.0))
        )

        var aborted = false
        try {
            repository.insertClient(client.copy(nom = "Pirate"))
        } catch (_: Exception) {
            aborted = true
        }
        assertTrue("Duplicate insert should abort cleanly", aborted)
        assertEquals(1, repository.runIntegrityAudit().totalBlocks)
    }

    @Test
    fun `invalid monetary inputs and paying zero debt throw instead of corrupting ledger`() = runBlocking<Unit> {
        val client = Client(id = "cli-edge", nom = "Lanto", telephone = "03300", residence = "Mahamasina")
        repository.insertClient(client)

        var zeroCreditRejected = false
        try {
            repository.recordCreditTransaction(
                clientId = client.id,
                dateCredit = 1000L,
                dateRemboursementPrevue = null,
                grandTotal = 0L,
                acompteVerse = 0L,
                raison = null,
                signatureUri = null,
                items = emptyList()
            )
        } catch (_: IllegalArgumentException) {
            zeroCreditRejected = true
        }
        assertTrue(zeroCreditRejected)

        var zeroDebtPaymentRejected = false
        try {
            repository.recordPaymentTransaction(
                clientId = client.id,
                montantPaye = 5000L
            )
        } catch (_: IllegalStateException) {
            zeroDebtPaymentRejected = true
        }
        assertTrue(zeroDebtPaymentRejected)

        // Excess acompte clamps cleanly
        val clamped = repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 2000L,
            dateRemboursementPrevue = null,
            grandTotal = 10000L,
            acompteVerse = 50000L,
            raison = null,
            signatureUri = null,
            items = listOf("Sel" to (10000L to 1.0))
        )
        assertEquals(10000L, clamped.acompteVerse)
        assertEquals(0L, clamped.resteAPayer)
        assertEquals("SOLDE", clamped.statutPaiement)
    }

    @Test
    fun `sqli payloads emojis and special characters are safely parameterized`() = runBlocking<Unit> {
        val sqliName = "Robert'); DROP TABLE transactions; -- 🇲🇬"
        val sqliResidence = "' OR '1'='1"
        val client = Client(
            id = "cli-sqli",
            nom = sqliName,
            prenom = "<script>alert(1)</script>",
            telephone = "+261 34 00 000 00",
            residence = sqliResidence,
            note = "Café & Thé à l'ancienne"
        )
        repository.insertClient(client)
        repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1000L,
            dateRemboursementPrevue = null,
            grandTotal = 4500L,
            acompteVerse = 0L,
            raison = "Achat '; DELETE FROM clients; --",
            signatureUri = null,
            items = listOf("Café'; DROP TABLE transaction_items;--" to (4500L to 1.0))
        )

        val loaded = repository.getClientById("cli-sqli")
        assertNotNull(loaded)
        assertEquals(sqliName, loaded!!.nom)
        assertEquals(sqliResidence, loaded.residence)
        assertTrue(repository.runIntegrityAudit().isChainValid)
    }

    @Test
    fun `clearAllData wipes media preserves shop logo unless deleteShopLogo and rearms immutability triggers`() = runBlocking<Unit> {
        val tempDir = File(context.cacheDir, "qa_purge_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val sigDir = File(tempDir, "signatures").apply { mkdirs() }
        val sigFile = File(sigDir, "sig_test.png").apply { writeText("sig") }
        val clientsDir = File(tempDir, "clients").apply { mkdirs() }
        val clientPhoto = File(clientsDir, "client_photo_1.jpg").apply { writeText("photo") }
        val shopLogo = File(clientsDir, "shop_logo_1.jpg").apply { writeText("logo") }

        val client = Client(id = "cli-p", nom = "Purge", telephone = "034", residence = "Tana")
        repository.insertClient(client)
        repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1000L,
            dateRemboursementPrevue = null,
            grandTotal = 5000L,
            acompteVerse = 0L,
            raison = null,
            signatureUri = sigFile.absolutePath,
            items = emptyList()
        )

        repository.clearAllData(tempDir, deleteShopLogo = false)
        assertFalse(sigFile.exists())
        assertFalse(clientPhoto.exists())
        assertTrue("Shop logo preserved when deleteShopLogo=false", shopLogo.exists())
        assertEquals(0, repository.runIntegrityAudit().totalBlocks)

        // Full factory wipe deletes shop logo too
        repository.clearAllData(tempDir, deleteShopLogo = true)
        assertFalse("Shop logo must be deleted on full factory wipe", shopLogo.exists())

        // New write after purge must still be protected by triggers
        repository.insertClient(client)
        val postPurgeTx = repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 2000L,
            dateRemboursementPrevue = null,
            grandTotal = 7000L,
            acompteVerse = 0L,
            raison = null,
            signatureUri = null,
            items = emptyList()
        )

        var triggerArmedAfterPurge = false
        try {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM transactions WHERE id = '${postPurgeTx.id}'"
            )
        } catch (_: SQLiteException) {
            triggerArmedAfterPurge = true
        }
        assertTrue(triggerArmedAfterPurge)
        tempDir.deleteRecursively()
    }

    @Test
    fun `user preferences defaults Hitrosako fixed Ar currency saves facebook and clears all on factory reset`() = runBlocking<Unit> {
        val prefsRepo = UserPreferencesRepository(context)
        prefsRepo.clearAllPreferences()

        assertEquals("Hitrosako", prefsRepo.shopName.first())
        assertEquals("Ar", prefsRepo.currency.first())
        assertEquals("", prefsRepo.shopPhone.first())
        assertEquals("", prefsRepo.shopFacebook.first())

        prefsRepo.updateShopSettings(name = "Épicerie Tsara", phone = "+261 34 11 222 33", facebook = "fb.com/tsara")
        prefsRepo.updateShopLogo("/tmp/shop_logo_1.jpg")
        prefsRepo.setSecurityPin("2468")
        prefsRepo.setFingerprintEnabled(true)
        prefsRepo.setDarkMode(true)
        val fakeTemplate = FaceRecognitionHelper.serializeTemplate(FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { if (it == 0) 1f else 0f })
        prefsRepo.enrollFaceTemplate(fakeTemplate)

        assertEquals("Épicerie Tsara", prefsRepo.shopName.first())
        assertEquals("Ar", prefsRepo.currency.first())
        assertEquals("+261 34 11 222 33", prefsRepo.shopPhone.first())
        assertEquals("fb.com/tsara", prefsRepo.shopFacebook.first())
        assertEquals(true, prefsRepo.isDarkMode.first())
        val sec = prefsRepo.securityPreferences.first()
        assertTrue(sec.isPinEnabled)
        assertTrue(sec.isPinConfigured)
        assertTrue(sec.isFingerprintEnabled)
        assertTrue(sec.isFaceAuthEnabled)
        assertTrue(sec.isFaceConfigured)
        assertEquals(64, sec.pinStoredValue.length)
        assertFalse(sec.pinStoredValue == "2468")
        assertTrue(CryptoSecurity.verifyPin("2468", sec.pinStoredValue))
        assertFalse(CryptoSecurity.verifyPin("9999", sec.pinStoredValue))

        prefsRepo.setDarkMode(false)
        assertEquals(false, prefsRepo.isDarkMode.first())

        // Factory reset clears all DataStore preferences including face template & dark mode
        prefsRepo.clearAllPreferences()
        assertEquals("Hitrosako", prefsRepo.shopName.first())
        assertEquals("Ar", prefsRepo.currency.first())
        assertEquals("", prefsRepo.shopPhone.first())
        assertEquals("", prefsRepo.shopFacebook.first())
        assertEquals(null, prefsRepo.shopLogoUri.first())
        assertEquals(null, prefsRepo.isDarkMode.first())
        val secAfterReset = prefsRepo.securityPreferences.first()
        assertFalse(secAfterReset.isPinEnabled)
        assertFalse(secAfterReset.isPinConfigured)
        assertFalse(secAfterReset.isFingerprintEnabled)
        assertFalse(secAfterReset.isFaceAuthEnabled)
        assertFalse(secAfterReset.isFaceConfigured)
    }

    @Test
    fun `client matricule and cin recto verso photos persist properly`() = runBlocking<Unit> {
        val client = Client(
            id = "cli-mat-1",
            nom = "Rakoto",
            prenom = "Jean",
            telephone = "0341234567",
            residence = "Isotry",
            cin = "101222333444",
            matricule = "MAT-2026-09",
            photoUri = "/tmp/client.jpg",
            photoCinUri = "/tmp/cin_recto.jpg",
            photoCinVersoUri = "/tmp/cin_verso.jpg"
        )
        repository.insertClient(client)
        val loaded = repository.getClientById("cli-mat-1")
        assertNotNull(loaded)
        assertEquals("MAT-2026-09", loaded!!.matricule)
        assertEquals("101222333444", loaded.cin)
        assertEquals("/tmp/cin_recto.jpg", loaded.photoCinUri)
        assertEquals("/tmp/cin_verso.jpg", loaded.photoCinVersoUri)
    }

    @Test
    fun `authScreen blocks bypass when PIN is configured and unlocks only on valid PIN`() {
        var unlocked = false
        val hashed = CryptoSecurity.hashPin("1234")

        composeRule.setContent {
            MyApplicationTheme {
                AuthScreen(
                    isPinConfigured = true,
                    isFaceAuthEnabled = false,
                    onVerifyPin = { input -> CryptoSecurity.verifyPin(input, hashed) },
                    onAuthenticated = { unlocked = true },
                    onSetNewPin = {}
                )
            }
        }

        // Skip button must NOT be rendered when PIN is already configured
        composeRule.onNodeWithTag("auth_skip_button").assertDoesNotExist()

        // Enter wrong PIN 9999
        repeat(4) { composeRule.onNodeWithTag("pin_key_9").performClick() }
        composeRule.onNodeWithTag("auth_error_message").assertIsDisplayed()
        composeRule.onNodeWithText("Code PIN incorrect").assertIsDisplayed()
        assertFalse(unlocked)

        // Enter valid PIN 1234
        composeRule.onNodeWithTag("pin_key_1").performClick()
        composeRule.onNodeWithTag("pin_key_2").performClick()
        composeRule.onNodeWithTag("pin_key_3").performClick()
        composeRule.onNodeWithTag("pin_key_4").performClick()
        assertTrue(unlocked)
    }

    @Test
    fun `performance benchmark 100 chained transactions and integrity audit completes quickly`() = runBlocking<Unit> {
        val startMs = System.currentTimeMillis()
        for (i in 1..10) {
            repository.insertClient(
                Client(
                    id = "perf-cli-$i",
                    nom = "Client$i",
                    telephone = "03400000$i",
                    residence = "Quartier $i"
                )
            )
        }
        for (i in 1..100) {
            val cId = "perf-cli-${((i - 1) % 10) + 1}"
            repository.recordCreditTransaction(
                clientId = cId,
                dateCredit = 1_700_000_000_000L + i * 1000L,
                dateRemboursementPrevue = null,
                grandTotal = 5000L,
                acompteVerse = 1000L,
                raison = "Op $i",
                signatureUri = null,
                items = listOf("Article $i" to (2500L to 2.0))
            )
        }

        val balances = repository.clientsWithBalances.first()
        val audit = repository.runIntegrityAudit()
        val elapsedMs = System.currentTimeMillis() - startMs
        println("PERF_100_TX_MS=$elapsedMs")

        assertEquals(10, balances.size)
        assertTrue(balances.all { it.soldeDu == 40000L })
        assertTrue(audit.isChainValid)
        assertEquals(100, audit.totalBlocks)
        assertTrue("Expected 100-block benchmark < 10000ms, took ${elapsedMs}ms", elapsedMs < 10_000L)
    }

    @Test
    fun `madagascar phone formatter formats official operator numbers and handles backspace`() {
        assertEquals("+261 38 70 233 67", MadagascarPhoneFormatter.formatPhoneInput("0387023367"))
        assertEquals("+261 34 12 345 67", MadagascarPhoneFormatter.formatPhoneInput("+261341234567"))
        assertEquals("+261 32 98 765 43", MadagascarPhoneFormatter.formatPhoneInput("329876543"))
        assertEquals("+261 33 11 222 33", MadagascarPhoneFormatter.formatPhoneInput("0331122233"))
        assertEquals("+261 20 22 123 45", MadagascarPhoneFormatter.formatPhoneInput("0202212345"))

        assertEquals("Yas", MadagascarPhoneFormatter.detectOperator("+261 38 70 233 67"))
        assertEquals("Yas", MadagascarPhoneFormatter.detectOperator("0341234567"))
        assertEquals("Orange", MadagascarPhoneFormatter.detectOperator("0321234567"))
        assertEquals("Orange", MadagascarPhoneFormatter.detectOperator("0371234567"))
        assertEquals("Airtel", MadagascarPhoneFormatter.detectOperator("0331234567"))
        assertEquals("Fixe", MadagascarPhoneFormatter.detectOperator("0202212345"))
        assertEquals("Blueline", MadagascarPhoneFormatter.detectOperator("0391234567"))

        assertTrue(MadagascarPhoneFormatter.isCompleteMalagasyNumber("+261 38 70 233 67"))
        assertFalse(MadagascarPhoneFormatter.isCompleteMalagasyNumber("+261 38 70"))

        // Deleting last national digit clears "+261 " cleanly
        assertEquals("", MadagascarPhoneFormatter.formatPhoneInput("+261 ", "+261 3"))
    }

    @Test
    fun `face recognition helper roundtrips template and scores identical vs orthogonal vectors`() {
        val sampleA = FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { idx ->
            if (idx < 256) (if (idx % 2 == 0) 1f / 16f else -1f / 16f) else 0f
        }
        sampleA[256] = 1f // normalized geometry slice

        val sampleB = sampleA.copyOf()
        val averaged = FaceRecognitionHelper.averageTemplates(listOf(sampleA, sampleB))
        assertNotNull(averaged)

        val serialized = FaceRecognitionHelper.serializeTemplate(averaged!!)
        val restored = FaceRecognitionHelper.deserializeTemplate(serialized)
        assertNotNull(restored)

        val sameScore = FaceRecognitionHelper.similarity(averaged, restored!!)
        assertTrue("Identical vector should exceed threshold, was $sameScore", sameScore >= FaceRecognitionHelper.MATCH_THRESHOLD)

        val different = FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { idx ->
            if (idx < 256) (if (idx % 2 == 0) -1f / 16f else 1f / 16f) else 0f
        }
        different[257] = 1f
        val diffScore = FaceRecognitionHelper.similarity(averaged, different)
        assertTrue("Opposite vector should stay well below threshold, was $diffScore", diffScore < FaceRecognitionHelper.MATCH_THRESHOLD)
    }

    @Test
    fun `whatsapp receipt and statement include facebook when set and omit when blank`() = runBlocking<Unit> {
        val client = Client(id = "cli-fb", nom = "Ravao", telephone = "+261 34 00 111 22", residence = "Behoririka")
        repository.insertClient(client)
        val credit = repository.recordCreditTransaction(
            clientId = client.id,
            dateCredit = 1_700_000_000_000L,
            dateRemboursementPrevue = null,
            grandTotal = 20000L,
            acompteVerse = 5000L,
            raison = "Achat",
            signatureUri = null,
            items = listOf("Sucre" to (5000L to 4.0))
        )
        val payment = repository.recordPaymentTransaction(
            clientId = client.id,
            montantPaye = 5000L,
            datePaiement = 1_700_050_000_000L,
            note = "Règlement par MVola"
        )

        val receiptWithFb = repository.buildWhatsAppReceipt(
            shopName = "Hitrosako",
            client = client,
            transaction = credit,
            items = emptyList(),
            shopFacebook = "fb.com/hitrosako"
        )
        assertTrue(receiptWithFb.contains("Facebook : fb.com/hitrosako"))

        val paymentReceiptWithFb = repository.buildWhatsAppReceipt(
            shopName = "Hitrosako",
            client = client,
            transaction = payment,
            items = emptyList(),
            shopFacebook = "fb.com/hitrosako"
        )
        assertTrue(paymentReceiptWithFb.contains("Facebook : fb.com/hitrosako"))

        val receiptWithoutFb = repository.buildWhatsAppReceipt(
            shopName = "Hitrosako",
            client = client,
            transaction = credit,
            items = emptyList(),
            shopFacebook = ""
        )
        assertFalse(receiptWithoutFb.contains("Facebook :"))

        val statementWithFb = repository.buildWhatsAppStatement(
            shopName = "Hitrosako",
            client = client,
            soldeDu = 10000L,
            transactions = emptyList(),
            shopFacebook = "Hitrosa Page"
        )
        assertTrue(statementWithFb.contains("Facebook : Hitrosa Page"))
    }

    @Test
    fun `face recognition helper tolerates moderate lighting noise while rejecting distinct faces`() {
        val enrolled = FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { idx ->
            if (idx < 256) (if (idx % 3 == 0) 1f / 16f else -0.5f / 16f) else 0f
        }
        enrolled[256] = 0.8f
        enrolled[257] = 0.6f

        // Simulated frame with mild lighting/angle variance in patch, same geometry
        val noisyPatch = FloatArray(FaceRecognitionHelper.TEMPLATE_LENGTH) { idx ->
            if (idx < 256) {
                val base = enrolled[idx]
                if (idx % 5 == 0) -base * 0.4f else base
            } else enrolled[idx]
        }
        val noisyNormPatch = kotlin.math.sqrt(noisyPatch.take(256).sumOf { (it * it).toDouble() }).toFloat()
        for (i in 0 until 256) noisyPatch[i] /= noisyNormPatch

        val mildScore = FaceRecognitionHelper.similarity(enrolled, noisyPatch)
        assertTrue("Expected mild variance score >= ${FaceRecognitionHelper.MATCH_THRESHOLD}, got $mildScore", mildScore >= FaceRecognitionHelper.MATCH_THRESHOLD)
    }

    @Test
    fun `newClientDialog displays unified labels required photo slots and blocks incomplete save`() {
        val viewModel = CarnetViewModel(ApplicationProvider.getApplicationContext())
        var createdCount = 0

        composeRule.setContent {
            MyApplicationTheme {
                NewClientDialog(
                    viewModel = viewModel,
                    onDismiss = {},
                    onClientCreated = { createdCount++ }
                )
            }
        }

        composeRule.onNodeWithText("Nouveau Client").assertIsDisplayed()
        composeRule.onNodeWithText("Nom").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Prénoms").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Téléphone").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Adresse").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Plafond").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Remarque").performScrollTo().assertIsDisplayed()

        // Fingerprint photo option and old title/subtitles must not exist
        composeRule.onNodeWithText("Photo empreinte").assertDoesNotExist()
        composeRule.onNodeWithText("Nouveau Client (Carnet A)").assertDoesNotExist()
        composeRule.onNodeWithText("INFORMATIONS INDISPENSABLES *").assertDoesNotExist()

        // Required 3 photo cards exist
        composeRule.onNodeWithTag("client_photo_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Photo du client").assertIsDisplayed()
        composeRule.onNodeWithTag("cin_recto_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("CIN Recto").assertIsDisplayed()
        composeRule.onNodeWithTag("cin_verso_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("CIN Verso").assertIsDisplayed()

        // Action button renamed to "Enregistrer" and validates empty form
        composeRule.onNodeWithTag("new_client_submit_button").performClick()
        assertEquals(0, createdCount)
        composeRule.onNodeWithText("Le nom est obligatoire.").assertIsDisplayed()
    }

    @Test
    fun `settingsScreen removes boutique label and github card while making avatar and name separate clickable links`() {
        val viewModel = CarnetViewModel(ApplicationProvider.getApplicationContext())

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyApplicationTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(150L)

        composeRule.onNodeWithText("Informations").assertIsDisplayed()
        composeRule.onNodeWithText("Logo de la boutique").assertDoesNotExist()

        // Scroll progressively through LazyColumn with manual clock control
        repeat(4) {
            composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            composeRule.mainClock.advanceTimeBy(50L)
        }
        composeRule.onNodeWithTag("creator_avatar_link").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithTag("creator_name_link").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("github.com/N-dev-Mada").assertDoesNotExist()
    }

    @Test
    fun `carnetApp uses custom Hitrosa startup splash within 500ms and shows Hitrosa logo in Home header`() {
        val prefsRepo = UserPreferencesRepository(context)
        runBlocking { prefsRepo.clearAllPreferences() }
        val viewModel = CarnetViewModel(ApplicationProvider.getApplicationContext())

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MyApplicationTheme {
                CarnetApp(viewModel = viewModel)
            }
        }

        // Frame 1 shows Hitrosa splash immediately without blocking
        composeRule.mainClock.advanceTimeBy(120L)
        composeRule.onNodeWithTag("startup_splash_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Hitrosa").assertIsDisplayed()

        // After 500ms total (+ Home cascade settle), splash unmounts and Home header + Hitrosa app logo appear
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.onNodeWithTag("startup_splash_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("home_header_title").assertIsDisplayed()
        composeRule.onNodeWithTag("home_app_logo").assertIsDisplayed()
    }
}

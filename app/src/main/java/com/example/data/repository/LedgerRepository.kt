package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.crypto.CryptoSecurity
import com.example.data.db.AppDatabase
import com.example.data.location.CreditLocationData
import com.example.data.location.CreditLocationHelper
import com.example.data.model.Client
import com.example.data.model.ClientWithBalance
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionItemEntity
import com.example.data.model.TransactionWithItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class LedgerRepository(private val database: AppDatabase) {

    private val clientDao = database.clientDao()
    private val transactionDao = database.transactionDao()

    val activeClients: Flow<List<Client>> = clientDao.getAllActiveClients()
    val allTransactions: Flow<List<TransactionWithItems>> = transactionDao.getAllTransactionsWithItems()
    val totalTransactionsCount: Flow<Int> = transactionDao.getTotalTransactionsCount()

    /**
     * Flux réactif combinant clients et transactions pour un calcul en temps réel des soldes
     */
    val clientsWithBalances: Flow<List<ClientWithBalance>> = combine(
        clientDao.getAllActiveClients(),
        transactionDao.getAllTransactionsWithItems()
    ) { clients, allTxs ->
        val now = System.currentTimeMillis()
        val thirtyDaysMs = 30L * 24 * 60 * 60 * 1000

        clients.map { client ->
            val clientTxs = allTxs.filter { it.transaction.clientId == client.id }
            var totalCredits = 0L
            var totalRemboursements = 0L
            var derniereOp: Long? = null
            var hasOverdueCredit = false

            clientTxs.forEach { txWithItems ->
                val tx = txWithItems.transaction
                if (derniereOp == null || tx.dateCredit > derniereOp!!) {
                    derniereOp = tx.dateCredit
                }

                when (tx.type) {
                    "CREDIT" -> {
                        totalCredits += tx.resteAPayer
                        val isPastDueDate = tx.dateRemboursementPrevue != null && tx.dateRemboursementPrevue < now
                        val isOlderThan30Days = (now - tx.dateCredit) > thirtyDaysMs
                        if (isPastDueDate || isOlderThan30Days) {
                            hasOverdueCredit = true
                        }
                    }
                    "REMBOURSEMENT" -> {
                        totalRemboursements += tx.grandTotal
                    }
                    "CORRECTION" -> {
                        totalCredits += tx.resteAPayer
                    }
                }
            }

            val soldeDu = maxOf(0L, totalCredits - totalRemboursements)
            val isOverdue = soldeDu > 0L && hasOverdueCredit
            val isOverLimit = client.plafondCredit > 0L && soldeDu > client.plafondCredit

            ClientWithBalance(
                client = client,
                soldeDu = soldeDu,
                derniereOperation = derniereOp,
                totalCredits = totalCredits,
                totalRemboursements = totalRemboursements,
                transactionCount = clientTxs.size,
                isOverdue = isOverdue,
                isOverLimit = isOverLimit
            )
        }
    }

    fun getTransactionsForClient(clientId: String): Flow<List<TransactionWithItems>> {
        return transactionDao.getTransactionsWithItemsForClient(clientId)
    }

    suspend fun getClientById(id: String): Client? = clientDao.getClientById(id)

    suspend fun getClientByCin(cin: String): Client? = clientDao.getClientByCin(cin)

    suspend fun insertClient(client: Client) = clientDao.insertClient(client)

    suspend fun updateClient(client: Client) = clientDao.updateClient(client)

    suspend fun archiveClient(id: String) = clientDao.archiveClient(id)

    /**
     * Enregistre un nouveau crédit multi-articles de manière atomique
     * avec support pour mandataire / émissaire et chaînage SHA-256.
     */
    suspend fun recordCreditTransaction(
        clientId: String,
        dateCredit: Long,
        dateRemboursementPrevue: Long?,
        grandTotal: Long,
        acompteVerse: Long,
        raison: String?,
        signatureUri: String?,
        items: List<Pair<String, Pair<Long, Double>>>,
        isEmissaire: Boolean = false,
        emissaireNom: String? = null,
        emissaireLien: String? = null,
        emissaireTelephone: String? = null,
        emissaireConfirmation: String? = null,
        emissairePhotoUri: String? = null,
        locationData: CreditLocationData? = null
    ): TransactionEntity {
        return database.withTransaction {
            require(grandTotal > 0L) { "Le montant total du crédit doit être strictement positif." }
            val effectiveAcompte = acompteVerse.coerceIn(0L, grandTotal)

            val lastTx = transactionDao.getLastTransaction()
            val previousHash = lastTx?.currentHash ?: CryptoSecurity.GENESIS_HASH

            val transactionId = UUID.randomUUID().toString()
            val currentHash = CryptoSecurity.calculateTransactionHash(
                previousHash = previousHash,
                clientId = clientId,
                dateCredit = dateCredit,
                grandTotal = grandTotal,
                signatureUri = signatureUri,
                emissaireNom = if (isEmissaire) emissaireNom else null,
                emissairePhotoUri = if (isEmissaire) emissairePhotoUri else null
            )

            val resteAPayer = maxOf(0L, grandTotal - effectiveAcompte)
            val statutPaiement = when {
                resteAPayer == 0L -> "SOLDE"
                effectiveAcompte > 0L -> "PARTIEL"
                else -> "NON_PAYE"
            }

            val txEntity = TransactionEntity(
                id = transactionId,
                clientId = clientId,
                type = "CREDIT",
                dateCredit = dateCredit,
                dateRemboursementPrevue = dateRemboursementPrevue,
                grandTotal = grandTotal,
                acompteVerse = effectiveAcompte,
                resteAPayer = resteAPayer,
                raison = raison,
                signatureUri = signatureUri,
                previousHash = previousHash,
                currentHash = currentHash,
                statutPaiement = statutPaiement,
                isEmissaire = isEmissaire,
                emissaireNom = emissaireNom,
                emissaireLien = emissaireLien,
                emissaireTelephone = emissaireTelephone,
                emissaireConfirmation = emissaireConfirmation,
                emissairePhotoUri = emissairePhotoUri,
                locationLatitude = locationData?.latitude,
                locationLongitude = locationData?.longitude,
                locationAccuracy = locationData?.accuracyMeters,
                locationCapturedAt = locationData?.capturedAt,
                locationLabel = locationData?.label,
                locationStatus = locationData?.status,
                createdAt = System.currentTimeMillis()
            )

            transactionDao.insertTransaction(txEntity)

            val itemEntities = items.mapNotNull { (designation, priceQty) ->
                val (pu, qty) = priceQty
                val safePu = pu.coerceAtLeast(0L)
                val safeQty = qty.coerceAtLeast(0.0)
                if (designation.isBlank() || safePu <= 0L || safeQty <= 0.0) {
                    null
                } else {
                    val totalLigne = (safePu * safeQty).toLong()
                    TransactionItemEntity(
                        id = UUID.randomUUID().toString(),
                        transactionId = transactionId,
                        designation = designation.trim(),
                        prixUnitaire = safePu,
                        quantite = safeQty,
                        totalLigne = totalLigne
                    )
                }
            }

            if (itemEntities.isNotEmpty()) {
                transactionDao.insertTransactionItems(itemEntities)
            }

            txEntity
        }
    }

    /**
     * Enregistre un règlement / remboursement avec chaînage cryptographique
     * Calcule précisément le solde antérieur et le nouveau restant dû.
     */
    suspend fun recordPaymentTransaction(
        clientId: String,
        montantPaye: Long,
        datePaiement: Long = System.currentTimeMillis(),
        note: String? = null,
        locationData: CreditLocationData? = null
    ): TransactionEntity {
        return database.withTransaction {
            require(montantPaye > 0L) { "Le montant du règlement doit être supérieur à zéro." }

            val lastTx = transactionDao.getLastTransaction()
            val previousHash = lastTx?.currentHash ?: CryptoSecurity.GENESIS_HASH

            // Calcul du solde antérieur du client
            val clientTxs = transactionDao.getTransactionsForClientDirect(clientId)
            var totalCredits = 0L
            var totalRemboursements = 0L
            clientTxs.forEach { tx ->
                when (tx.type) {
                    "CREDIT", "CORRECTION" -> totalCredits += tx.resteAPayer
                    "REMBOURSEMENT" -> totalRemboursements += tx.grandTotal
                }
            }
            val soldeAvant = maxOf(0L, totalCredits - totalRemboursements)
            check(soldeAvant > 0L) { "Ce client n'a aucune dette en cours à régler." }

            // Impossible de payer plus que la dette
            val montantEffectif = minOf(montantPaye, soldeAvant)
            val soldeApres = maxOf(0L, soldeAvant - montantEffectif)

            val transactionId = UUID.randomUUID().toString()
            val currentHash = CryptoSecurity.calculateTransactionHash(
                previousHash = previousHash,
                clientId = clientId,
                dateCredit = datePaiement,
                grandTotal = montantEffectif,
                signatureUri = null
            )

            val txEntity = TransactionEntity(
                id = transactionId,
                clientId = clientId,
                type = "REMBOURSEMENT",
                dateCredit = datePaiement,
                dateRemboursementPrevue = null,
                grandTotal = montantEffectif,
                acompteVerse = soldeAvant, // Solde avant ce règlement
                resteAPayer = soldeApres,   // Nouveau solde restant dû
                raison = note ?: "Règlement par Espèces",
                signatureUri = null,
                previousHash = previousHash,
                currentHash = currentHash,
                statutPaiement = if (soldeApres == 0L) "SOLDE" else "PARTIEL",
                isEmissaire = false,
                emissaireNom = null,
                emissaireLien = null,
                emissaireTelephone = null,
                emissaireConfirmation = null,
                locationLatitude = locationData?.latitude,
                locationLongitude = locationData?.longitude,
                locationAccuracy = locationData?.accuracyMeters,
                locationCapturedAt = locationData?.capturedAt,
                locationLabel = locationData?.label,
                locationStatus = locationData?.status,
                createdAt = System.currentTimeMillis()
            )

            transactionDao.insertTransaction(txEntity)
            txEntity
        }
    }

    /**
     * Exécute un audit cryptographique complet du registre
     */
    suspend fun runIntegrityAudit(): CryptoSecurity.AuditReport {
        val allChronological = transactionDao.getAllTransactionsChronological()
        return CryptoSecurity.verifyChain(allChronological)
    }

    /**
     * Génère le texte structuré pour envoi de reçu
     * Présentation en tableau avec prix unitaire pour crédit,
     * et décompte dette antérieure/réglé/restant dû pour règlement.
     */
    fun buildWhatsAppReceipt(
        shopName: String,
        client: Client,
        transaction: TransactionEntity,
        items: List<TransactionItemEntity>,
        currency: String = "Ar",
        shopFacebook: String = ""
    ): String {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val dateStr = dateFormat.format(Date(transaction.dateCredit))
        val refCode = CryptoSecurity.generateReferenceCode(transaction.id, transaction.type)
        val shortHash = transaction.currentHash.take(12)
        val cinSection = if (!client.cin.isNullOrBlank()) "CIN : ${client.cin}\n" else ""
        val facebookLine = if (shopFacebook.isNotBlank()) "Facebook : $shopFacebook\n" else ""
        val numberFormatter = java.text.NumberFormat.getNumberInstance(Locale.FRANCE)

        if (transaction.type == "REMBOURSEMENT") {
            val soldeAvant = transaction.acompteVerse
            val montantRegle = transaction.grandTotal
            val restantDu = transaction.resteAPayer
            val modeReglement = transaction.raison?.ifBlank { "Règlement par Espèces" } ?: "Règlement par Espèces"

            val locationSection = if (transaction.locationLatitude != null && transaction.locationLongitude != null) {
                val coords = CreditLocationHelper.formatCoordinates(
                    transaction.locationLatitude,
                    transaction.locationLongitude
                )
                val labelPart = transaction.locationLabel?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
                "📍 Lieu : $labelPart$coords\n"
            } else ""

            return """
═══════════════════════════
🧾 REÇU DE RÈGLEMENT - HITROSA
Boutique : $shopName
${facebookLine}Réf : $refCode
Date : $dateStr
═══════════════════════════
Client Titulaire : ${client.nomComplet}
Tél : ${client.telephone}
${cinSection}Résidence : ${client.residence}
───────────────────────────
DÉTAIL DE L'OPÉRATION :
• $modeReglement
───────────────────────────
Dette Antérieure  : ${numberFormatter.format(soldeAvant)} $currency
Montant Réglé     : ${numberFormatter.format(montantRegle)} $currency
RESTANT DÛ        : ${numberFormatter.format(restantDu)} $currency
${if (restantDu == 0L) "✅ COMPTE CLIENT TOTALEMENT SOLDÉ\n" else ""}$locationSection───────────────────────────
Réf. vérification : $shortHash...
Reçu de paiement numérique Hitrosa
═══════════════════════════
Merci de votre confiance !
""".trimIndent()
        } else {
            val itemsSection = if (items.isNotEmpty()) {
                val header = "Désignation          Qté x P.U.        Total\n───────────────────────────"
                val rows = items.joinToString("\n") { item ->
                    val qtyStr = if (item.quantite % 1.0 == 0.0) item.quantite.toInt().toString() else item.quantite.toString()
                    val puStr = "${numberFormatter.format(item.prixUnitaire)} $currency"
                    val totStr = "${numberFormatter.format(item.totalLigne)} $currency"
                    "• ${item.designation}\n  └─ $qtyStr x $puStr = $totStr"
                }
                "$header\n$rows"
            } else {
                "• ${transaction.raison ?: "Opération de crédit"}"
            }

            val echeanceSection = transaction.dateRemboursementPrevue?.let {
                val dueStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(it))
                "📅 Échéance Convenue : $dueStr\n"
            } ?: ""

            val emissaireSection = if (transaction.isEmissaire && !transaction.emissaireNom.isNullOrBlank()) {
                """
🚶 RETRAIT PAR MANDATAIRE / ÉMISSAIRE :
• Nom du porteur : ${transaction.emissaireNom}
• Lien avec le client : ${transaction.emissaireLien ?: "Proche / Envoyé"}
${if (!transaction.emissaireTelephone.isNullOrBlank()) "• Tél. porteur : ${transaction.emissaireTelephone}\n" else ""}• Autorisation : ${transaction.emissaireConfirmation ?: "Accord confirmé"}
───────────────────────────
"""
            } else ""

            val locationSection = if (transaction.locationLatitude != null && transaction.locationLongitude != null) {
                val coords = CreditLocationHelper.formatCoordinates(
                    transaction.locationLatitude,
                    transaction.locationLongitude
                )
                val labelPart = transaction.locationLabel?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
                "📍 Lieu : $labelPart$coords\n"
            } else ""

            return """
═══════════════════════════
🧾 REÇU DE CRÉDIT - HITROSA
Boutique : $shopName
${facebookLine}Réf : $refCode
Date : $dateStr
═══════════════════════════
Client Titulaire : ${client.nomComplet}
Tél : ${client.telephone}
${cinSection}Résidence : ${client.residence}
───────────────────────────
$emissaireSection DÉTAIL DES ARTICLES :
$itemsSection
───────────────────────────
Total Facture   : ${numberFormatter.format(transaction.grandTotal)} $currency
Acompte Versé   : ${numberFormatter.format(transaction.acompteVerse)} $currency
RESTANT DÛ      : ${numberFormatter.format(transaction.resteAPayer)} $currency
$echeanceSection$locationSection───────────────────────────
Réf. vérification : $shortHash...
${if (transaction.isEmissaire) "Signature du Porteur Enregistrée" else "Signature Numérique Client Enregistrée"}
═══════════════════════════
Merci de votre confiance !
""".trimIndent()
        }
    }

    /**
     * Génère un relevé de compte complet pour le client
     */
    fun buildWhatsAppStatement(
        shopName: String,
        client: Client,
        soldeDu: Long,
        transactions: List<TransactionWithItems>,
        currency: String = "Ar",
        shopFacebook: String = ""
    ): String {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val dateToday = dateFormat.format(Date())
        val numberFormatter = java.text.NumberFormat.getNumberInstance(Locale.FRANCE)
        val facebookLine = if (shopFacebook.isNotBlank()) "Facebook : $shopFacebook\n" else ""

        val txLines = transactions.take(10).joinToString("\n") { txWithItems ->
            val tx = txWithItems.transaction
            val dt = dateFormat.format(Date(tx.dateCredit))
            val emissaireTag = if (tx.isEmissaire && !tx.emissaireNom.isNullOrBlank()) " [via ${tx.emissaireNom}]" else ""
            if (tx.type == "CREDIT") {
                "• $dt [CRÉDIT] +${numberFormatter.format(tx.resteAPayer)} $currency$emissaireTag"
            } else {
                "• $dt [RÈGLEMENT] -${numberFormatter.format(tx.grandTotal)} $currency"
            }
        }

        return """
═══════════════════════════
📊 RELEVÉ DE COMPTE CLIENT
Boutique : $shopName
${facebookLine}Date : $dateToday
═══════════════════════════
Client : ${client.nomComplet}
Tél : ${client.telephone}
Résidence : ${client.residence}
───────────────────────────
SOLDE ACTUEL DÛ : ${numberFormatter.format(soldeDu)} $currency
Statut : ${if (soldeDu > 0) "⚠️ EN DETTE" else "✅ COMPTE SOLDÉ"}
───────────────────────────
DERNIÈRES OPÉRATIONS :
$txLines
═══════════════════════════
Carnet numérique Hitrosa.
Merci de votre confiance !
""".trimIndent()
    }

    /**
     * Purge intégrale du registre et réinitialisation usine (pour démarrage à blanc).
     * Supprime toutes les données ajoutées par l'utilisateur et fichiers associés.
     * Notifie Room InvalidationTracker pour que l'interface se mette immédiatement à jour.
     */
    suspend fun clearAllData(
        filesDir: java.io.File? = null,
        deleteShopLogo: Boolean = false
    ) = withContext(Dispatchers.IO) {
        try {
            val db = database.openHelper.writableDatabase
            db.execSQL("PRAGMA foreign_keys = OFF;")
            db.execSQL("DROP TRIGGER IF EXISTS prevent_transaction_delete;")
            db.execSQL("DROP TRIGGER IF EXISTS prevent_transaction_update;")
            db.execSQL("DROP TRIGGER IF EXISTS prevent_items_update;")
            db.execSQL("DROP TRIGGER IF EXISTS prevent_items_delete;")
            database.clearAllTables()
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS prevent_transaction_update
                BEFORE UPDATE ON transactions
                BEGIN
                    SELECT RAISE(FAIL, 'SÉCURITÉ : Un crédit enregistré est immuable et ne peut pas être modifié !');
                END;
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS prevent_transaction_delete
                BEFORE DELETE ON transactions
                BEGIN
                    SELECT RAISE(FAIL, 'SÉCURITÉ : Un crédit enregistré ne peut pas être supprimé !');
                END;
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS prevent_items_update
                BEFORE UPDATE ON transaction_items
                BEGIN
                    SELECT RAISE(FAIL, 'SÉCURITÉ : Les lignes de facture sont immuables !');
                END;
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS prevent_items_delete
                BEFORE DELETE ON transaction_items
                BEGIN
                    SELECT RAISE(FAIL, 'SÉCURITÉ : Les lignes de facture ne peuvent pas être supprimées !');
                END;
                """.trimIndent()
            )
            db.execSQL("PRAGMA foreign_keys = ON;")

            // Supprime les fichiers images, signatures et exports créés localement
            filesDir?.listFiles()?.forEach { entry ->
                if (entry.isFile && (entry.name.endsWith(".png") || entry.name.endsWith(".jpg") || entry.name.endsWith(".jpeg") || entry.name.endsWith(".json"))) {
                    entry.delete()
                }
            }
            java.io.File(filesDir, "signatures").takeIf { it.exists() && it.isDirectory }?.deleteRecursively()
            val clientsDir = java.io.File(filesDir, "clients")
            if (clientsDir.exists() && clientsDir.isDirectory) {
                if (deleteShopLogo) {
                    clientsDir.deleteRecursively()
                } else {
                    clientsDir.listFiles()?.forEach { file ->
                        if (file.isFile && !file.name.startsWith("shop_logo_")) {
                            file.delete()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.crypto.CryptoSecurity
import com.example.data.db.AppDatabase
import com.example.data.location.CreditLocationData
import com.example.data.model.Client
import com.example.data.model.ClientWithBalance
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionItemEntity
import com.example.data.model.TransactionWithItems
import com.example.data.repository.LedgerRepository
import com.example.data.repository.SecurityPreferences
import com.example.data.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Screen {
    HOME,
    CLIENT_DETAIL,
    NEW_CREDIT,
    NEW_PAYMENT,
    SETTINGS
}

enum class ClientFilter {
    ALL,
    DEBTORS_ONLY,
    OVERDUE_ONLY,
    OVER_LIMIT_ONLY
}

data class PostTransactionResult(
    val client: Client,
    val transaction: TransactionEntity,
    val receiptText: String
)

class CarnetViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LedgerRepository(AppDatabase.getInstance(application))
    private val preferencesRepository = UserPreferencesRepository(application)

    // Security & App Lock State
    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    val securityPreferences: StateFlow<SecurityPreferences?> = preferencesRepository.securityPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val isSecurityPinEnabled: StateFlow<Boolean> = preferencesRepository.securityPreferences
        .map { it.isPinEnabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isPinConfigured: StateFlow<Boolean> = preferencesRepository.securityPreferences
        .map { it.isPinConfigured }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val pinLength: StateFlow<Int> = preferencesRepository.securityPreferences
        .map { it.pinLength }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 4
        )

    val isFingerprintEnabled: StateFlow<Boolean> = preferencesRepository.securityPreferences
        .map { it.isFingerprintEnabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isFaceAuthEnabled: StateFlow<Boolean> = preferencesRepository.securityPreferences
        .map { it.isFaceAuthEnabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isFaceConfigured: StateFlow<Boolean> = preferencesRepository.securityPreferences
        .map { it.isFaceConfigured }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    // Navigation state
    private val _currentScreen = MutableStateFlow(Screen.HOME)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _selectedClientId = MutableStateFlow<String?>(null)
    val selectedClientId: StateFlow<String?> = _selectedClientId.asStateFlow()

    // Shop settings (Persistent via DataStore)
    val shopName: StateFlow<String> = preferencesRepository.shopName
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferencesRepository.DEFAULT_SHOP_NAME
        )

    val currency: StateFlow<String> = preferencesRepository.currency
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferencesRepository.DEFAULT_CURRENCY
        )

    val shopPhone: StateFlow<String> = preferencesRepository.shopPhone
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val shopFacebook: StateFlow<String> = preferencesRepository.shopFacebook
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val shopLogoUri: StateFlow<String?> = preferencesRepository.shopLogoUri
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val isDarkMode: StateFlow<Boolean?> = preferencesRepository.isDarkMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val isCinRequired: StateFlow<Boolean> = preferencesRepository.isCinRequired
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    // Filtering, Search & Pull-to-Refresh
    val searchQuery = MutableStateFlow("")
    val activeFilter = MutableStateFlow(ClientFilter.ALL)

    private val _refreshTrigger = MutableStateFlow(0L)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    // Clients with balances (chargement immédiat dès le démarrage)
    @OptIn(ExperimentalCoroutinesApi::class)
    val allClientsWithBalances: StateFlow<List<ClientWithBalance>> = _refreshTrigger
        .flatMapLatest { repository.clientsWithBalances }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    // Filtered clients list
    val filteredClients: StateFlow<List<ClientWithBalance>> = combine(
        allClientsWithBalances,
        searchQuery,
        activeFilter
    ) { clients, query, filter ->
        val trimmed = query.trim().lowercase()
        clients.filter { item ->
            val client = item.client
            val matchesQuery = trimmed.isEmpty() ||
                    client.nom.lowercase().contains(trimmed) ||
                    (!client.prenom.isNullOrEmpty() && client.prenom.lowercase().contains(trimmed)) ||
                    client.nomComplet.lowercase().contains(trimmed) ||
                    (!client.matricule.isNullOrEmpty() && client.matricule.lowercase().contains(trimmed)) ||
                    (!client.cin.isNullOrEmpty() && client.cin.lowercase().contains(trimmed))

            val matchesFilter = when (filter) {
                ClientFilter.ALL -> true
                ClientFilter.DEBTORS_ONLY -> item.soldeDu > 0L
                ClientFilter.OVERDUE_ONLY -> item.isOverdue
                ClientFilter.OVER_LIMIT_ONLY -> item.isOverLimit
            }

            matchesQuery && matchesFilter
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    // Global Statistics
    val globalCreances: StateFlow<Long> = allClientsWithBalances
        .map { clients -> clients.sumOf { it.soldeDu } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0L
        )

    // Selected client data
    val selectedClientWithBalance: StateFlow<ClientWithBalance?> = combine(
        allClientsWithBalances,
        _selectedClientId
    ) { clients, selectedId ->
        if (selectedId == null) null else clients.find { it.client.id == selectedId }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    // Transactions for selected client (lifecycle-safe single active collector)
    @OptIn(ExperimentalCoroutinesApi::class)
    val clientTransactions: StateFlow<List<TransactionWithItems>> = _selectedClientId
        .flatMapLatest { clientId ->
            if (clientId == null) flowOf(emptyList())
            else repository.getTransactionsForClient(clientId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Cryptographic audit state
    private val _auditReport = MutableStateFlow<CryptoSecurity.AuditReport?>(null)
    val auditReport: StateFlow<CryptoSecurity.AuditReport?> = _auditReport.asStateFlow()

    private val _isAuditing = MutableStateFlow(false)
    val isAuditing: StateFlow<Boolean> = _isAuditing.asStateFlow()

    // Post-transaction receipt popup
    private val _lastTransactionResult = MutableStateFlow<PostTransactionResult?>(null)
    val lastTransactionResult: StateFlow<PostTransactionResult?> = _lastTransactionResult.asStateFlow()

    init {
        viewModelScope.launch {
            if (!preferencesRepository.isInitialCleanDone.first()) {
                repository.clearAllData(getApplication<Application>().filesDir)
                preferencesRepository.markInitialCleanDone()
            }
            refreshAudit()
        }
    }

    fun unlockApp() {
        _isAppUnlocked.value = true
    }

    fun lockApp() {
        _isAppUnlocked.value = false
    }

    fun verifySecurityPin(inputPin: String): Boolean {
        val storedValue = securityPreferences.value?.pinStoredValue.orEmpty()
        val isValid = CryptoSecurity.verifyPin(inputPin, storedValue)
        if (isValid && storedValue.length in 4..6) {
            // Upgrade transparent d'un ancien PIN en clair vers un hash SHA-256
            viewModelScope.launch {
                preferencesRepository.setSecurityPin(inputPin)
            }
        }
        return isValid
    }

    fun setSecurityPin(newPin: String) {
        viewModelScope.launch {
            preferencesRepository.setSecurityPin(newPin)
        }
    }

    fun toggleSecurityPinEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSecurityPinEnabled(enabled)
        }
    }

    fun enrollFaceProfile(templateSerialized: String) {
        viewModelScope.launch {
            preferencesRepository.enrollFaceTemplate(templateSerialized)
        }
    }

    fun toggleFaceAuthEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setFaceAuthEnabled(enabled)
        }
    }

    fun toggleFingerprintEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setFingerprintEnabled(enabled)
        }
    }

    fun clearFaceProfile() {
        viewModelScope.launch {
            preferencesRepository.clearFaceTemplate()
        }
    }

    fun navigateTo(screen: Screen, clientId: String? = null) {
        if (clientId != null) {
            _selectedClientId.value = clientId
        }
        _currentScreen.value = screen
    }

    fun selectClient(clientId: String) {
        _selectedClientId.value = clientId
    }

    fun updateSettings(name: String, phone: String, facebook: String = "") {
        viewModelScope.launch {
            preferencesRepository.updateShopSettings(name, phone, facebook)
        }
    }

    fun updateShopLogo(logoUri: String?) {
        viewModelScope.launch {
            preferencesRepository.updateShopLogo(logoUri)
        }
    }

    fun setDarkMode(dark: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDarkMode(dark)
        }
    }

    fun setCinRequired(required: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCinRequired(required)
        }
    }

    fun clearAllData(onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            repository.clearAllData(
                filesDir = getApplication<Application>().filesDir,
                deleteShopLogo = true
            )
            preferencesRepository.clearAllPreferences()
            searchQuery.value = ""
            activeFilter.value = ClientFilter.ALL
            _selectedClientId.value = null
            _lastTransactionResult.value = null
            _isAppUnlocked.value = false
            refreshAudit()
            onSuccess()
        }
    }

    fun createClient(
        nom: String,
        prenom: String? = null,
        telephone: String,
        residence: String,
        cin: String? = null,
        matricule: String? = null,
        plafondCredit: Long = 0L,
        note: String? = null,
        photoUri: String? = null,
        photoCinUri: String? = null,
        photoCinVersoUri: String? = null,
        empreinteUri: String? = null,
        onSuccess: (Client) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val newClient = Client(
                    nom = nom.trim(),
                    prenom = prenom?.trim()?.ifBlank { null },
                    telephone = telephone.trim(),
                    residence = residence.trim(),
                    cin = cin?.trim()?.ifBlank { null },
                    matricule = matricule?.trim()?.ifBlank { null },
                    plafondCredit = maxOf(0L, plafondCredit),
                    note = note?.trim()?.ifBlank { null },
                    photoUri = photoUri,
                    photoCinUri = photoCinUri,
                    photoCinVersoUri = photoCinVersoUri,
                    empreinteUri = empreinteUri
                )
                repository.insertClient(newClient)
                onSuccess(newClient)
            } catch (e: Exception) {
                onError(e.message ?: "Impossible d'enregistrer le client")
            }
        }
    }

    fun recordCredit(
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
        locationData: CreditLocationData? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val tx = repository.recordCreditTransaction(
                    clientId = clientId,
                    dateCredit = dateCredit,
                    dateRemboursementPrevue = dateRemboursementPrevue,
                    grandTotal = grandTotal,
                    acompteVerse = acompteVerse,
                    raison = raison,
                    signatureUri = signatureUri,
                    items = items,
                    isEmissaire = isEmissaire,
                    emissaireNom = emissaireNom,
                    emissaireLien = emissaireLien,
                    emissaireTelephone = emissaireTelephone,
                    emissaireConfirmation = emissaireConfirmation,
                    emissairePhotoUri = emissairePhotoUri,
                    locationData = locationData
                )

                val client = repository.getClientById(clientId)
                if (client != null) {
                    val itemEntities = items.map { (name, priceQty) ->
                        val (pu, qty) = priceQty
                        TransactionItemEntity(
                            id = "",
                            transactionId = tx.id,
                            designation = name,
                            prixUnitaire = pu,
                            quantite = qty,
                            totalLigne = (pu * qty).toLong()
                        )
                    }
                    val receipt = repository.buildWhatsAppReceipt(
                        shopName = shopName.value,
                        client = client,
                        transaction = tx,
                        items = itemEntities,
                        currency = currency.value,
                        shopFacebook = shopFacebook.value
                    )
                    _lastTransactionResult.value = PostTransactionResult(client, tx, receipt)
                }

                refreshAudit()
                onSuccess()
            } catch (e: Exception) {
                onError(e.message ?: "Erreur lors de l'enregistrement du crédit")
            }
        }
    }

    fun recordPayment(
        clientId: String,
        montant: Long,
        note: String?,
        locationData: CreditLocationData? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val tx = repository.recordPaymentTransaction(
                    clientId = clientId,
                    montantPaye = montant,
                    note = note,
                    locationData = locationData
                )

                val client = repository.getClientById(clientId)
                if (client != null) {
                    val receipt = repository.buildWhatsAppReceipt(
                        shopName = shopName.value,
                        client = client,
                        transaction = tx,
                        items = emptyList(),
                        currency = currency.value,
                        shopFacebook = shopFacebook.value
                    )
                    _lastTransactionResult.value = PostTransactionResult(client, tx, receipt)
                }

                refreshAudit()
                onSuccess()
            } catch (e: Exception) {
                onError(e.message ?: "Erreur lors de l'enregistrement du règlement")
            }
        }
    }

    fun clearLastTransactionResult() {
        _lastTransactionResult.value = null
    }

    fun refreshData() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                _refreshTrigger.value += 1L
                repository.clientsWithBalances.first()
                _auditReport.value = repository.runIntegrityAudit()
                delay(120L)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun refreshAudit() {
        viewModelScope.launch {
            _isAuditing.value = true
            _auditReport.value = repository.runIntegrityAudit()
            _isAuditing.value = false
        }
    }

    fun getClientStatementText(client: Client, soldeDu: Long, transactions: List<TransactionWithItems>): String {
        return repository.buildWhatsAppStatement(
            shopName = shopName.value,
            client = client,
            soldeDu = soldeDu,
            transactions = transactions,
            currency = currency.value,
            shopFacebook = shopFacebook.value
        )
    }

    fun getTransactionReceiptText(client: Client, txWithItems: TransactionWithItems): String {
        return repository.buildWhatsAppReceipt(
            shopName = shopName.value,
            client = client,
            transaction = txWithItems.transaction,
            items = txWithItems.items,
            currency = currency.value,
            shopFacebook = shopFacebook.value
        )
    }

    /**
     * Génère un JSON exportable complet du registre pour sauvegarde
     */
    suspend fun exportLedgerJson(): String = withContext(Dispatchers.IO) {
        val audit = repository.runIntegrityAudit()
        val clients = repository.clientsWithBalances.first()
        val root = JSONObject()
        root.put("shop_name", shopName.value)
        root.put("currency", currency.value)
        root.put("exported_at", System.currentTimeMillis())
        root.put("chain_valid", audit.isChainValid)
        root.put("total_blocks", audit.totalBlocks)

        val clientsArray = JSONArray()
        clients.forEach { cwb ->
            val c = cwb.client
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("nom", c.nom)
            obj.put("prenom", c.prenom)
            obj.put("nom_complet", c.nomComplet)
            obj.put("telephone", c.telephone)
            obj.put("residence", c.residence)
            obj.put("cin", c.cin)
            obj.put("matricule", c.matricule)
            obj.put("plafond_credit", c.plafondCredit)
            obj.put("solde_du", cwb.soldeDu)
            clientsArray.put(obj)
        }
        root.put("clients", clientsArray)

        val blocksArray = JSONArray()
        audit.blocks.forEach { b ->
            val obj = JSONObject()
            obj.put("index", b.index)
            obj.put("transaction_id", b.transaction.id)
            obj.put("client_id", b.transaction.clientId)
            obj.put("type", b.transaction.type)
            obj.put("grand_total", b.transaction.grandTotal)
            obj.put("reste_a_payer", b.transaction.resteAPayer)
            obj.put("is_emissaire", b.transaction.isEmissaire)
            obj.put("emissaire_nom", b.transaction.emissaireNom)
            obj.put("emissaire_lien", b.transaction.emissaireLien)
            obj.put("previous_hash", b.transaction.previousHash)
            obj.put("current_hash", b.transaction.currentHash)
            obj.put("is_valid", b.isValid)
            b.transaction.locationStatus?.let { obj.put("location_status", it) }
            b.transaction.locationLatitude?.let { obj.put("location_latitude", it) }
            b.transaction.locationLongitude?.let { obj.put("location_longitude", it) }
            b.transaction.locationAccuracy?.let { obj.put("location_accuracy", it.toDouble()) }
            b.transaction.locationCapturedAt?.let { obj.put("location_captured_at", it) }
            b.transaction.locationLabel?.let { obj.put("location_label", it) }
            blocksArray.put(obj)
        }
        root.put("blockchain_ledger", blocksArray)

        root.toString(2)
    }
}

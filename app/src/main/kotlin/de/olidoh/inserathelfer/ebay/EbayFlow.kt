package de.olidoh.inserathelfer.ebay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.olidoh.inserathelfer.core.AiProvenance
import de.olidoh.inserathelfer.core.ListingDraft
import de.olidoh.inserathelfer.core.PriceType
import de.olidoh.inserathelfer.core.ebay.EbayAspect
import de.olidoh.inserathelfer.core.ebay.EbayAuction
import de.olidoh.inserathelfer.core.ebay.EbayAuth
import de.olidoh.inserathelfer.core.ebay.EbayCategory
import de.olidoh.inserathelfer.core.ebay.EbayClient
import de.olidoh.inserathelfer.core.ebay.EbayCondition
import de.olidoh.inserathelfer.core.ebay.EbayException
import de.olidoh.inserathelfer.core.ebay.EbayMapping
import de.olidoh.inserathelfer.core.ebay.EbayOffer
import de.olidoh.inserathelfer.core.ebay.EbayPolicies
import de.olidoh.inserathelfer.core.ebay.EbayPolicyIds
import de.olidoh.inserathelfer.core.ebay.EbayShippingService
import de.olidoh.inserathelfer.core.ebay.EbayPublishResult
import de.olidoh.inserathelfer.core.ebay.EbayRedirect
import de.olidoh.inserathelfer.data.EbaySettings
import de.olidoh.inserathelfer.image.ImagePreparer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Ablauf „Bei eBay einstellen“: Anmeldung, Vorschläge für Kategorie, Merkmale, Zustand und Grundsätze
 * laden, dann Fotos hochladen und das Angebot veröffentlichen. Hält den Zustand für die Bildschirme.
 */
class EbayFlow(val settings: EbaySettings, private val scope: CoroutineScope) {

    var loggedIn by mutableStateOf(settings.tokens?.refreshValid(System.currentTimeMillis()) == true)
        private set

    /** Ob App ID, RuName und Token-Dienst bekannt sind (eingebaut oder in den Einstellungen nachgetragen). */
    var isConfigured by mutableStateOf(settings.config().isComplete)
        private set

    /** eBay-Benutzername des angemeldeten Kontos, leer wenn unbekannt. */
    var accountName by mutableStateOf(settings.accountName)
        private set

    /** Nach dem Ändern der eBay-Daten in den Einstellungen aufrufen. */
    fun reloadConfig() {
        isConfigured = settings.config().isComplete
        client = null
    }

    // --- Anmeldung -------------------------------------------------------------------------------

    private var loginState = ""
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set

    /** Neue Anmeldung beginnen; liefert die Adresse für den WebView. */
    fun startLogin(): String {
        loginState = UUID.randomUUID().toString()
        loginError = null
        return EbayAuth(settings.config()).authorizeUrl(loginState)
    }

    /**
     * Für jede Adresse, die der WebView öffnen will. True, wenn es die Rückleitung nach der Anmeldung
     * war; dann soll der WebView sie nicht mehr laden. [onDone] meldet nur den Erfolg; schlägt die
     * Anmeldung fehl, steht der Grund in [loginError] und der Anmeldebildschirm bleibt offen.
     */
    fun handleRedirect(url: String, onDone: (Boolean) -> Unit): Boolean {
        val auth = EbayAuth(settings.config())
        when (val result = auth.parseRedirect(url, loginState)) {
            null -> return false
            is EbayRedirect.Denied -> {
                loginError = "Anmeldung abgebrochen: ${result.reason}"
            }
            is EbayRedirect.Code -> {
                loginBusy = true
                scope.launch {
                    try {
                        val tokens = withContext(Dispatchers.IO) { auth.exchangeCode(result.code) }
                        settings.tokens = tokens
                        loggedIn = true
                        client = null
                        val name = withContext(Dispatchers.IO) { runCatching { client().userName() }.getOrDefault("") }
                        settings.accountName = name
                        accountName = name
                        onDone(true)
                    } catch (e: EbayException) {
                        loginError = e.message ?: "Die Anmeldung bei eBay hat nicht geklappt."
                    } catch (e: Exception) {
                        loginError = "Die Anmeldung bei eBay hat nicht geklappt: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        loginBusy = false
                    }
                }
            }
        }
        loginState = ""
        return true
    }

    /** Abmelden; die eBay-Cookies im WebView werden mit gelöscht, damit ein anderes Konto möglich ist. */
    fun logout() {
        settings.tokens = null
        settings.accountName = ""
        accountName = ""
        loggedIn = false
        client = null
        preparedFor = null
        settings.syncedPolicyState = ""
        EbayCookies.clear()
    }

    /** Gültiger Zugang; erneuert ihn bei Bedarf. Nur außerhalb des Hauptthreads aufrufen. */
    @Synchronized
    private fun accessToken(): String {
        val now = System.currentTimeMillis()
        val tokens = settings.tokens ?: throw EbayException("Bitte zuerst bei eBay anmelden.")
        if (tokens.accessValid(now)) return tokens.accessToken
        return try {
            EbayAuth(settings.config()).refresh(tokens).also { settings.tokens = it }.accessToken
        } catch (e: EbayException) {
            if (!tokens.refreshValid(now)) {
                settings.tokens = null
                loggedIn = false
            }
            throw e
        }
    }

    private var client: EbayClient? = null
    private fun client(): EbayClient = client ?: EbayClient(settings.config(), ::accessToken).also { client = it }

    // --- Angaben zum Angebot ---------------------------------------------------------------------

    var busy by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var result by mutableStateOf<EbayPublishResult?>(null)
        private set

    var title by mutableStateOf("")
    var priceEur by mutableStateOf(0)
    var bestOffer by mutableStateOf(false)

    /** Auktion statt Festpreis; [priceEur] ist dann der freiwillige Sofort-Kaufen-Preis (0 = ohne). */
    var auction by mutableStateOf(false)
    var startPriceEur by mutableStateOf(1)
    var auctionDays by mutableStateOf(7)

    var categoryQuery by mutableStateOf("")
    var categories by mutableStateOf<List<EbayCategory>>(emptyList())
        private set
    var category by mutableStateOf<EbayCategory?>(null)
        private set
    var aspects by mutableStateOf<List<EbayAspect>>(emptyList())
        private set
    val aspectValues = mutableStateMapOf<String, String>()
    var conditions by mutableStateOf<List<EbayCondition>>(emptyList())
        private set
    var condition by mutableStateOf<EbayCondition?>(null)
    var policies by mutableStateOf<EbayPolicies?>(null)
        private set
    var fulfillmentId by mutableStateOf("")
    var paymentId by mutableStateOf("")
    var returnId by mutableStateOf("")
    var postalCode by mutableStateOf(settings.postalCode)
    var city by mutableStateOf(settings.city)

    private var draftCondition = ""
    private var preparedFor: String? = null

    /** Herkunftsvermerk des KI-Texts; landet als HTML-Kommentar in der eBay-Beschreibung. */
    private var provenance: AiProvenance? = null

    /** Füllt die Angaben aus dem Entwurf vor und lädt Vorschläge von eBay. */
    fun prepare(
        listingKey: String,
        draft: ListingDraft,
        previous: EbayPublishResult? = null,
        aiProvenance: AiProvenance? = null,
    ) {
        provenance = aiProvenance
        if (preparedFor == listingKey && error == null) {
            // Preisart in der Prüfansicht geändert: Festpreis/Auktion hier nachziehen.
            if (preparedPriceType != draft.priceType) applyPrice(draft)
            // Häkchen in den Einstellungen geändert: Grundsätze nachziehen.
            if (policiesOutdated()) reloadPolicies()
            return
        }
        preparedFor = listingKey
        client = null
        result = previous
        error = null
        title = EbayMapping.title(draft)
        auctionDays = 7
        applyPrice(draft)
        draftCondition = draft.condition
        categoryQuery = draft.title
        category = null
        categories = emptyList()
        aspects = emptyList()
        aspectValues.clear()
        conditions = emptyList()
        condition = null
        launchTask("Vorschläge von eBay werden geladen …") {
            loadPolicies()
            searchNow(draft.title)
        }
    }

    /** Hinweis, wenn die App ihre Grundsätze nicht anlegen konnte; dann gilt die Auswahl aus dem Konto. */
    var appPolicyError by mutableStateOf<String?>(null)
        private set

    /** true, wenn gerade die von der App angelegten Grundsätze gewählt sind. */
    var usingAppPolicies by mutableStateOf(false)
        private set

    private suspend fun loadPolicies() {
        var loaded = client().policies()
        var chosen: Triple<String, String, String>? = null
        var problem: String? = null
        if (settings.useAppPolicies) {
            try {
                val ids = syncAppPolicies(loaded)
                chosen = Triple(ids.fulfillment, ids.payment, ids.returns)
                loaded = client().policies()
            } catch (e: EbayException) {
                problem = e.message
            }
        }
        withContext(Dispatchers.Main) {
            policies = loaded
            appPolicyError = problem
            usingAppPolicies = chosen != null
            if (chosen != null) {
                fulfillmentId = chosen.first
                paymentId = chosen.second
                returnId = chosen.third
            } else {
                fulfillmentId = pick(loaded.fulfillment.map { it.id }, settings.policyId("fulfillment"))
                paymentId = pick(loaded.payment.map { it.id }, settings.policyId("payment"))
                returnId = pick(loaded.returns.map { it.id }, settings.policyId("return"))
            }
        }
    }

    /** Legt die App-Grundsätze an bzw. bringt sie auf den Stand der Einstellungen. Nur im Hintergrund. */
    private fun syncAppPolicies(loaded: EbayPolicies): EbayPolicyIds {
        var spec = settings.policySpec
        if (spec.shipping && spec.shippingService.isBlank()) {
            val service = EbayMapping.defaultShippingService(client().shippingServices())
                ?: throw EbayException("eBay hat keine Versandservices geliefert.")
            spec = spec.copy(shippingService = service.code)
            settings.policySpec = spec
            settings.shippingServiceLabel = service.label
        }
        val state = "${settings.accountName}|$spec"
        val ids = client().ensureAppPolicies(spec, loaded, update = settings.syncedPolicyState != state)
        settings.syncedPolicyState = state
        return ids
    }

    // --- Versandservices für die Einstellungen ---------------------------------------------------

    var shippingServices by mutableStateOf<List<EbayShippingService>>(emptyList())
        private set
    var shippingServicesError by mutableStateOf<String?>(null)
        private set

    /** Lädt die Versandservices von eBay (für die Auswahl in den Einstellungen). */
    fun loadShippingServices() {
        if (shippingServices.isNotEmpty() || !loggedIn) return
        shippingServicesError = null
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) { client().shippingServices() }
                shippingServices = list.sortedBy { it.label.lowercase() }
            } catch (e: EbayException) {
                shippingServicesError = e.message
            } catch (e: Exception) {
                shippingServicesError = e.message ?: e.javaClass.simpleName
            }
        }
    }

    private fun policiesOutdated(): Boolean =
        settings.useAppPolicies != usingAppPolicies ||
            (usingAppPolicies && settings.syncedPolicyState != "${settings.accountName}|${settings.policySpec}")

    /** Lädt die Grundsätze neu, z. B. nach geänderten Einstellungen. */
    fun reloadPolicies() = launchTask("Grundsätze werden aktualisiert …") { loadPolicies() }

    private var preparedPriceType: PriceType? = null

    private fun applyPrice(draft: ListingDraft) {
        preparedPriceType = draft.priceType
        auction = EbayMapping.auction(draft)
        bestOffer = EbayMapping.bestOffer(draft)
        startPriceEur = if (auction) EbayMapping.price(draft) else 1
        priceEur = if (auction) 0 else EbayMapping.price(draft)
    }

    private fun pick(ids: List<String>, remembered: String) = if (remembered in ids) remembered else ids.firstOrNull().orEmpty()

    fun searchCategories() = launchTask("Kategorien werden gesucht …") { searchNow(categoryQuery) }

    private suspend fun searchNow(query: String) {
        val found = client().suggestCategories(query.ifBlank { title })
        withContext(Dispatchers.Main) { categories = found }
        found.firstOrNull()?.let { loadCategory(it) }
    }

    fun selectCategory(c: EbayCategory) = launchTask("Merkmale der Kategorie werden geladen …") { loadCategory(c) }

    private suspend fun loadCategory(c: EbayCategory) {
        val loadedAspects = client().aspects(c.id)
        val loadedConditions = runCatching { client().conditions(c.id) }.getOrDefault(emptyList())
        withContext(Dispatchers.Main) {
            category = c
            aspects = loadedAspects.sortedByDescending { it.required }
            aspectValues.keys.retainAll(loadedAspects.map { it.name }.toSet())
            conditions = loadedConditions
            condition = EbayMapping.pickCondition(draftCondition, loadedConditions)
        }
    }

    val missingRequired: List<String>
        get() = aspects.filter { it.required && aspectValues[it.name].isNullOrBlank() }.map { it.name }

    /** Preisangaben vollständig: Festpreis ab 1 €, bzw. Startpreis ab 1 € und Sofort-Kaufen passend dazu. */
    val priceOk: Boolean
        get() = if (auction) startPriceEur >= 1 && EbayMapping.buyNowOk(startPriceEur, priceEur) else priceEur >= 1

    val canPublish: Boolean
        get() = loggedIn && busy == null && category != null && title.isNotBlank() && priceOk &&
            fulfillmentId.isNotBlank() && paymentId.isNotBlank() && returnId.isNotBlank() &&
            postalCode.filter(Char::isDigit).length == 5 && missingRequired.isEmpty()

    /** Lädt die Fotos hoch und veröffentlicht. [onPublished] speichert das Ergebnis bei der Anzeige. */
    fun publish(sku: String, draft: ListingDraft, photos: List<File>, onPublished: (EbayPublishResult) -> Unit) {
        val chosen = category ?: return
        settings.postalCode = postalCode
        settings.city = city
        settings.savePolicyId("fulfillment", fulfillmentId)
        settings.savePolicyId("payment", paymentId)
        settings.savePolicyId("return", returnId)
        launchTask("Fotos werden zu eBay hochgeladen …") {
            val c = client()
            val images = photos.take(MAX_PHOTOS).mapIndexed { i, file ->
                withContext(Dispatchers.Main) { busy = "Foto ${i + 1} von ${minOf(photos.size, MAX_PHOTOS)} wird hochgeladen …" }
                c.uploadImage(ImagePreparer.jpeg(file, PHOTO_EDGE), "foto_${i + 1}.jpg")
            }
            if (images.isEmpty()) throw EbayException("eBay verlangt mindestens ein Foto.")
            withContext(Dispatchers.Main) { busy = "Angebot wird bei eBay eingestellt …" }
            val location = c.ensureLocation(postalCode, city)
            val conditionEnum = condition?.enumName ?: EbayMapping.fallbackConditionEnum(draftCondition)
            val offer = EbayOffer(
                sku = sku,
                title = title.trim(),
                description = EbayMapping.descriptionHtml(draft.description, provenance),
                priceEur = priceEur,
                bestOffer = bestOffer,
                categoryId = chosen.id,
                conditionEnum = conditionEnum,
                conditionNote = if (draftCondition.isNotBlank()) "Zustand: $draftCondition" else "",
                aspects = aspectValues.toMap(),
                imageUrls = images,
                fulfillmentPolicyId = fulfillmentId,
                paymentPolicyId = paymentId,
                returnPolicyId = returnId,
                locationKey = location,
                auction = if (auction) EbayAuction(startPriceEur, auctionDays) else null,
            )
            val published = c.publish(offer)
            withContext(Dispatchers.Main) {
                result = published
                onPublished(published)
            }
        }
    }

    private fun launchTask(message: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = message
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: EbayException) {
                error = e.message
            } catch (e: Exception) {
                error = "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = null
            }
        }
    }

    private companion object {
        /** eBay erlaubt in den meisten Kategorien 24 Fotos. */
        const val MAX_PHOTOS = 24
        const val PHOTO_EDGE = 1600
    }
}

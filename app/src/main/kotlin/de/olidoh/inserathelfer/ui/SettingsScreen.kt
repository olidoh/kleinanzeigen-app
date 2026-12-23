package de.olidoh.inserathelfer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import de.olidoh.inserathelfer.core.AiProvenance
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.olidoh.inserathelfer.core.ebay.EbayPolicySpec
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.olidoh.inserathelfer.BuildConfig
import de.olidoh.inserathelfer.KeyTest
import de.olidoh.inserathelfer.ListingViewModel
import de.olidoh.inserathelfer.Screen
import de.olidoh.inserathelfer.core.AiProvider

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: ListingViewModel) {
    val context = LocalContext.current
    var provider by remember { mutableStateOf(vm.settings.selected) }
    // Pro Anbieter neu laden, wenn die Auswahl wechselt.
    var keyInput by remember(provider) { mutableStateOf("") }
    var model by remember(provider) { mutableStateOf(vm.settings.model(provider)) }
    var baseUrl by remember(provider) { mutableStateOf(vm.settings.baseUrl(provider)) }
    var storedKey by remember(provider) { mutableStateOf(vm.settings.apiKey(provider)) }
    var styleInput by remember { mutableStateOf(vm.styleGuide) }

    val isCustom = provider == AiProvider.CUSTOM
    val canSave = (storedKey != null || keyInput.isNotBlank()) &&
        model.isNotBlank() &&
        (!provider.hasEditableBaseUrl || baseUrl.trim().startsWith("https://"))

    // Ein Testergebnis gilt nur für genau die getesteten Eingaben.
    LaunchedEffect(provider, storedKey, keyInput, model, baseUrl) { vm.clearKeyTest() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("KI-Anbieter") },
                navigationIcon = {
                    if (vm.aiConfig != null) {
                        IconButton(onClick = { vm.screen = Screen.CAPTURE }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Wähle, welche KI Titel, Beschreibung und Preis schreibt. Du brauchst dafür einen eigenen " +
                    "API-Schlüssel des Anbieters, die Kosten laufen über dein Konto dort. Schlüssel werden " +
                    "verschlüsselt im Android Keystore dieses Geräts gespeichert und nur an den jeweiligen " +
                    "Anbieter gesendet.",
                style = MaterialTheme.typography.bodyMedium,
            )

            Column {
                AiProvider.entries.forEach { p ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = provider == p, role = Role.RadioButton, onClick = { provider = p }),
                    ) {
                        RadioButton(selected = provider == p, onClick = null)
                        val suffix = if (vm.settings.apiKey(p) != null) " · Schlüssel gespeichert" else ""
                        Text(p.label + suffix, modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 12.dp))
                    }
                }
            }

            HorizontalDivider()
            Text(provider.label, style = MaterialTheme.typography.titleMedium)
            Text(provider.hint, style = MaterialTheme.typography.bodySmall)
            if (provider.keyUrl.isNotEmpty()) {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyUrl)))
                }) { Text("Schlüssel beim Anbieter erstellen") }
            }

            storedKey?.let { key ->
                Text("Ein Schlüssel ist gespeichert (…${key.takeLast(4)}).")
                OutlinedButton(onClick = {
                    vm.removeKey(provider)
                    storedKey = null
                }) { Text("Schlüssel entfernen") }
            }

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(if (storedKey != null) "Neuen Schlüssel eingeben (optional)" else "API-Schlüssel") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Modell") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (provider.hasEditableBaseUrl) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Basis-URL") },
                    placeholder = { if (isCustom) Text("https://…/v1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val test = vm.keyTest
            OutlinedButton(
                onClick = { vm.testProvider(provider, keyInput, model, baseUrl) },
                enabled = canSave && test != KeyTest.Running,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (test == KeyTest.Running) "Teste …" else "Schlüssel testen") }
            if (test is KeyTest.Done) {
                Text(
                    (if (test.ok) "✓ " else "✗ ") + test.message,
                    color = if (test.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(
                onClick = { vm.saveProvider(provider, keyInput, model, baseUrl) },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Speichern und verwenden") }

            HorizontalDivider()
            Text("Stil und Tonalität", style = MaterialTheme.typography.titleMedium)
            Text(
                "Diese Vorgabe geht bei jeder Anzeige an die KI mit, egal welcher Anbieter gewählt ist.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = styleInput,
                onValueChange = { styleInput = it.take(MAX_STYLE_LENGTH) },
                label = { Text("Eigene Vorgabe (optional)") },
                placeholder = { Text("z. B. Schreibe immer in der Du-Form, locker und freundlich. Keine Emojis.") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    vm.saveStyleGuide(styleInput)
                    styleInput = vm.styleGuide
                    Toast.makeText(context, if (vm.styleGuide.isEmpty()) "Vorgabe entfernt" else "Vorgabe gespeichert", Toast.LENGTH_SHORT).show()
                },
                enabled = styleInput.trim() != vm.styleGuide,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Vorgabe speichern") }

            HorizontalDivider()
            Text("Transparenz", style = MaterialTheme.typography.titleMedium)
            Text(
                "Texte aus Verkora sind KI-generiert und werden nach der EU-KI-Verordnung (Art. 50) maschinenlesbar " +
                    "gekennzeichnet: im gespeicherten Entwurf, in der Zwischenablage und als unsichtbarer Vermerk in " +
                    "der eBay-Beschreibung. Zusätzlich kannst du einen sichtbaren Hinweis anhängen.",
                style = MaterialTheme.typography.bodySmall,
            )
            var discloseDefault by remember { mutableStateOf(vm.settings.discloseAiByDefault) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("KI-Hinweis standardmäßig anhängen", style = MaterialTheme.typography.titleSmall)
                    Text("„${AiProvenance.DISCLOSURE_TEXT}“ – je Anzeige in der Prüfansicht änderbar.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = discloseDefault, onCheckedChange = {
                    discloseDefault = it
                    vm.changeDiscloseAiDefault(it)
                })
            }

            EbaySection(vm)

            Text(
                "Deine Kleinanzeigen-Zugangsdaten speichert diese App nicht. Du meldest dich beim Einstellen " +
                    "direkt bei Kleinanzeigen an.",
                style = MaterialTheme.typography.bodySmall,
            )

            HorizontalDivider()
            Text("Über die App", style = MaterialTheme.typography.titleMedium)
            Text(appVersionText(context), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private const val MAX_STYLE_LENGTH = 1000

/** Version der installierten App, z. B. „Version 1.1.4 (105)“. Liest die echten Werte vom Gerät,
 *  damit auch CI-Test-APKs ihre hochgezählte Nummer zeigen. */
private fun appVersionText(context: Context): String {
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val name = info?.versionName ?: BuildConfig.VERSION_NAME
    val code = info?.longVersionCode ?: BuildConfig.VERSION_CODE.toLong()
    val variante = if (BuildConfig.FLAVOR == "intern") "" else " · Test-Version"
    return "Version $name ($code)$variante"
}

@Composable
private fun EbaySection(vm: ListingViewModel) {
    val context = LocalContext.current
    val flow = vm.ebay
    val settings = flow.settings
    var advanced by remember { mutableStateOf(!settings.hasBuiltInConfig) }
    var clientId by remember { mutableStateOf(settings.customClientId) }
    var ruName by remember { mutableStateOf(settings.customRuName) }
    var serviceUrl by remember { mutableStateOf(settings.customServiceUrl) }
    var sandbox by remember { mutableStateOf(settings.customSandbox) }

    HorizontalDivider()
    Text("eBay", style = MaterialTheme.typography.titleMedium)
    Text(
        "Zum Einstellen bei eBay meldest du dich einmal mit deinem eBay-Konto an. Dein Passwort geht nur an eBay; " +
            "die App speichert nur den Zugang, verschlüsselt auf diesem Gerät.",
        style = MaterialTheme.typography.bodySmall,
    )
    when {
        !flow.isConfigured -> Text(
            "eBay ist noch nicht eingerichtet. Das ist optional: Kleinanzeigen funktioniert auch ohne. " +
                "Zum Einrichten unten die Daten der eBay-Anwendung eintragen (Anleitung: docs/eBay-Einrichtung.md im Repo).",
            style = MaterialTheme.typography.bodySmall,
        )
        flow.loggedIn -> {
            Text(
                if (flow.accountName.isNotBlank()) "Angemeldet als ${flow.accountName}." else "Bei eBay angemeldet.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    flow.logout()
                    vm.openEbayLogin(Screen.SETTINGS)
                }) { Text("Anderes Konto") }
                OutlinedButton(onClick = flow::logout) { Text("Abmelden") }
            }
        }
        else -> Button(onClick = { vm.openEbayLogin(Screen.SETTINGS) }) { Text("Bei eBay anmelden") }
    }
    if (flow.isConfigured) EbayPolicySection(vm)
    TextButton(onClick = { advanced = !advanced }) {
        Text(if (advanced) "Erweiterte eBay-Einstellungen ausblenden" else "Erweiterte eBay-Einstellungen")
    }
    if (advanced) {
        Text(
            "Nur nötig, wenn diese App-Version ohne eBay-Daten gebaut wurde oder du eine eigene eBay-Anwendung " +
                "nutzt. Leere Felder nehmen die eingebauten Werte.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(clientId, { clientId = it }, label = { Text("App ID (Client ID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(ruName, { ruName = it }, label = { Text("RuName") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            serviceUrl, { serviceUrl = it },
            label = { Text("Adresse des Token-Dienstes") },
            placeholder = { Text("https://…workers.dev") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("eBay-Sandbox (Testumgebung)", modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = sandbox, onCheckedChange = { sandbox = it })
        }
        OutlinedButton(onClick = {
            val changed = settings.customSandbox != sandbox || settings.customClientId != clientId.trim()
            settings.customClientId = clientId
            settings.customRuName = ruName
            settings.customServiceUrl = serviceUrl
            settings.customSandbox = sandbox
            // Ein Zugang gilt nur für die eBay-Anwendung und Umgebung, mit der er erstellt wurde.
            if (changed) flow.logout()
            flow.reloadConfig()
            Toast.makeText(
                context,
                if (flow.isConfigured) "eBay-Einstellungen gespeichert" else "Gespeichert, aber noch unvollständig",
                Toast.LENGTH_SHORT,
            ).show()
        }) { Text("eBay-Einstellungen speichern") }
    }
}

/** Häkchen für Versand, Zahlung und Rücknahme; daraus legt die App ihre eBay-Grundsätze an. */
@Composable
private fun EbayPolicySection(vm: ListingViewModel) {
    val flow = vm.ebay
    val settings = flow.settings
    var useApp by remember { mutableStateOf(settings.useAppPolicies) }
    var spec by remember { mutableStateOf(settings.policySpec) }
    var serviceLabel by remember { mutableStateOf(settings.shippingServiceLabel) }
    var costText by remember { mutableStateOf(EbayPolicySpec.euro(spec.shippingCostCents).removeSuffix(" €")) }
    var serviceMenu by remember { mutableStateOf(false) }

    fun update(new: EbayPolicySpec) {
        spec = new
        settings.policySpec = new
    }

    Text("Versand, Zahlung, Rücknahme", style = MaterialTheme.typography.titleSmall)
    CheckRow("Von der App verwalten lassen", useApp) {
        useApp = it
        settings.useAppPolicies = it
    }
    Text(
        if (useApp) {
            "Die App legt dafür in deinem eBay-Konto eigene Grundsätze („Verkora Versand“ usw.) an und hält sie " +
                "auf dem Stand dieser Häkchen."
        } else {
            "Beim Einstellen wählst du aus den Grundsätzen, die in deinem eBay-Konto angelegt sind."
        },
        style = MaterialTheme.typography.bodySmall,
    )
    if (!useApp) return

    Text("Rücknahme", style = MaterialTheme.typography.labelLarge)
    CheckRow("Rücknahmen akzeptieren", spec.returnsAccepted) { update(spec.copy(returnsAccepted = it)) }
    if (spec.returnsAccepted) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Frist:")
            listOf(14, 30).forEach { days ->
                RadioButton(selected = spec.returnDays == days, onClick = { update(spec.copy(returnDays = days)) })
                Text("$days Tage")
            }
        }
        CheckRow("Käufer zahlt die Rücksendung", spec.buyerPaysReturn) { update(spec.copy(buyerPaysReturn = it)) }
    } else {
        Text(
            "Ohne Haken gilt „Keine Rücknahme“. Das ist nur mit einem privaten eBay-Konto erlaubt; der eBay-Käuferschutz " +
                "(z. B. Artikel entspricht nicht der Beschreibung) gilt trotzdem.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    Text("Versand", style = MaterialTheme.typography.labelLarge)
    CheckRow("Versand anbieten", spec.shipping) { update(spec.copy(shipping = it)) }
    if (spec.shipping) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                flow.loadShippingServices()
                serviceMenu = true
            }, enabled = flow.loggedIn) {
                Text(serviceLabel.ifBlank { spec.shippingService.ifBlank { "Versandservice: automatisch (DHL Paket)" } })
            }
            DropdownMenu(expanded = serviceMenu, onDismissRequest = { serviceMenu = false }) {
                if (flow.shippingServices.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(flow.shippingServicesError ?: "Wird von eBay geladen …") },
                        onClick = { serviceMenu = false },
                    )
                }
                flow.shippingServices.forEach { service ->
                    DropdownMenuItem(
                        text = { Text(service.label) },
                        onClick = {
                            serviceLabel = service.label
                            settings.shippingServiceLabel = service.label
                            update(spec.copy(shippingService = service.code))
                            serviceMenu = false
                        },
                    )
                }
            }
        }
        if (!flow.loggedIn) {
            Text("Zur Auswahl des Versandservices zuerst bei eBay anmelden.", style = MaterialTheme.typography.bodySmall)
        }
        val costCents = EbayPolicySpec.parseCents(costText)
        OutlinedTextField(
            value = costText,
            onValueChange = {
                costText = it
                EbayPolicySpec.parseCents(it)?.let { c -> update(spec.copy(shippingCostCents = c)) }
            },
            label = { Text("Versandkosten in € (0 = kostenlos)") },
            isError = costCents == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Versand innerhalb:")
            listOf(1, 2, 3).forEach { days ->
                RadioButton(selected = spec.handlingDays == days, onClick = { update(spec.copy(handlingDays = days)) })
                Text(if (days == 1) "1 Tag" else "$days Tagen")
            }
        }
    }
    CheckRow("Abholung möglich", spec.pickup) { update(spec.copy(pickup = it)) }
    if (!spec.isValid) {
        Text(
            "Bitte Versand oder Abholung anhaken.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    Text("Zahlung", style = MaterialTheme.typography.labelLarge)
    CheckRow("Sofortige Zahlung verlangen (nur bei Sofort-Kaufen)", spec.immediatePay) {
        update(spec.copy(immediatePay = it))
    }
    Text(
        "Die Zahlungsarten (PayPal, Karte, Google/Apple Pay, Lastschrift …) legt eBay selbst fest; " +
            "dafür gibt es keine Auswahl.",
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = checked, role = Role.Checkbox, onClick = { onChange(!checked) }),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label)
    }
}

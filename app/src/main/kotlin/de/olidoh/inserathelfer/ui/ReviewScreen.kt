package de.olidoh.inserathelfer.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.olidoh.inserathelfer.ListingViewModel
import de.olidoh.inserathelfer.Screen
import de.olidoh.inserathelfer.core.AiProvenance
import de.olidoh.inserathelfer.core.CONDITIONS
import de.olidoh.inserathelfer.core.ListingDraft
import de.olidoh.inserathelfer.core.PriceType
import de.olidoh.inserathelfer.data.Platform
import de.olidoh.inserathelfer.share.KleinanzeigenHandoff

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(vm: ListingViewModel) {
    val draft = vm.draft ?: return
    val context = LocalContext.current

    // Kopierte Texte tragen die Kennung „KI-generiert“ (Art. 50 Abs. 2 KI-VO).
    fun copy(label: String, text: String) {
        KleinanzeigenHandoff.copyToClipboard(context, label, text, vm.provenanceForExport)
        Toast.makeText(context, "$label kopiert", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Anzeige prüfen") },
                navigationIcon = {
                    IconButton(onClick = vm::leaveReview) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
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
            PhotoRow(vm, removable = false, thumbSize = 88)

            AiDraftNotice(vm.provenance)

            CopyableField(
                label = "Titel (${draft.title.length}/${ListingDraft.MAX_TITLE_LENGTH})",
                value = draft.title,
                onChange = { v -> vm.updateDraft { it.copy(title = v.take(ListingDraft.MAX_TITLE_LENGTH)) } },
                onCopy = { copy("Titel", draft.title) },
            )
            CopyableField(
                label = "Beschreibung",
                value = draft.description,
                onChange = { v -> vm.updateDraft { it.copy(description = v.take(ListingDraft.MAX_DESCRIPTION_LENGTH)) } },
                onCopy = { copy("Beschreibung", vm.publishDraft?.description ?: draft.description) },
                singleLine = false,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("KI-Hinweis anhängen", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Fügt am Ende der Beschreibung hinzu: „${AiProvenance.DISCLOSURE_TEXT}“",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = vm.discloseAi, onCheckedChange = vm::changeDiscloseAi)
            }

            Text("Preis", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PriceType.entries.forEach { type ->
                    FilterChip(
                        selected = draft.priceType == type,
                        onClick = {
                            vm.updateDraft { it.copy(priceType = type) }
                            // Auktionen gibt es nur bei eBay.
                            if (type == PriceType.AUCTION) vm.choosePlatform(Platform.EBAY)
                        },
                        label = { Text(type.label) },
                    )
                }
            }
            if (draft.priceType != PriceType.FREE) {
                CopyableField(
                    label = if (draft.priceType == PriceType.AUCTION) "Startpreis in €" else "Preis in €",
                    value = draft.priceEur.toString(),
                    onChange = { v -> vm.updateDraft { it.copy(priceEur = v.filter(Char::isDigit).take(7).toIntOrNull() ?: 0) } },
                    onCopy = { copy("Preis", draft.priceEur.toString()) },
                    keyboardType = KeyboardType.Number,
                )
            }
            if (draft.priceType == PriceType.AUCTION) {
                Text(
                    if (vm.platform == Platform.EBAY) {
                        "Laufzeit und Sofort-Kaufen-Preis stellst du auf der nächsten Seite ein."
                    } else {
                        "Kleinanzeigen kennt keine Auktionen; dort wird die Anzeige mit VB eingestellt."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (draft.priceReasoning.isNotBlank()) {
                Text("Warum dieser Preis: ${draft.priceReasoning}", style = MaterialTheme.typography.bodySmall)
            }

            CopyableField(
                label = "Kategorie",
                value = draft.category,
                onChange = { v -> vm.updateDraft { it.copy(category = v) } },
                onCopy = { copy("Kategorie", draft.category) },
            )

            Text("Zustand", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CONDITIONS.forEach { c ->
                    FilterChip(
                        selected = draft.condition == c,
                        onClick = { vm.updateDraft { it.copy(condition = c) } },
                        label = { Text(c) },
                    )
                }
            }

            vm.current?.let { saved ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Bei Kleinanzeigen veröffentlicht", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Gespeichert unter „Meine Anzeigen“. Du kannst sie auch später einstellen.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = saved.isPublished, onCheckedChange = vm::setPublished)
                }
            }

            HorizontalDivider()
            Text("Wo einstellen?", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Platform.entries.forEach { p ->
                    FilterChip(
                        selected = vm.platform == p,
                        onClick = { vm.choosePlatform(p); vm.error = null },
                        label = { Text(p.label) },
                    )
                }
            }
            vm.current?.ebay?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Bei eBay online", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.url)))
                    }) { Text("Angebot öffnen") }
                }
            }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            val ebayMissing = vm.platform == Platform.EBAY && !vm.ebay.isConfigured
            if (ebayMissing) {
                Text(
                    "eBay ist noch nicht eingerichtet. Das geht jederzeit später in den Einstellungen; " +
                        "die Anzeige bleibt bis dahin unter „Meine Anzeigen“ gespeichert.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { vm.screen = Screen.SETTINGS }, modifier = Modifier.fillMaxWidth()) {
                    Text("eBay in den Einstellungen einrichten")
                }
            } else if (vm.platform == Platform.EBAY) {
                Text(
                    if (vm.ebay.loggedIn) {
                        "Angemeldet bei eBay" + vm.ebay.accountName.takeIf { it.isNotBlank() }?.let { " als $it" }.orEmpty() +
                            ". Konto wechseln: Einstellungen > eBay."
                    } else {
                        "Du meldest dich gleich einmal mit deinem eBay-Konto an."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = vm::startPosting,
                enabled = !ebayMissing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when (vm.platform) {
                        Platform.KLEINANZEIGEN -> "Direkt bei Kleinanzeigen einstellen"
                        Platform.EBAY -> if (vm.current?.ebay != null) "eBay-Angebot aktualisieren" else "Bei eBay einstellen"
                    },
                )
            }

            if (vm.platform == Platform.KLEINANZEIGEN) OutlinedButton(
                onClick = {
                    val toPublish = vm.publishDraft ?: draft
                    val result = KleinanzeigenHandoff.handOff(
                        context, vm.photos.toList(), toPublish.title, toPublish.asShareText(), vm.provenanceForExport,
                    )
                    val hint = when (result) {
                        KleinanzeigenHandoff.Result.SHARED_TO_APP ->
                            "Text ist in der Zwischenablage. In Kleinanzeigen einfügen und veröffentlichen."
                        KleinanzeigenHandoff.Result.OPENED_APP_PHOTOS_IN_GALLERY ->
                            "Fotos liegen in der Galerie (Verkora), der Text in der Zwischenablage."
                        KleinanzeigenHandoff.Result.APP_NOT_INSTALLED ->
                            "Bitte zuerst die Kleinanzeigen-App installieren. Der Text ist kopiert."
                    }
                    Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("An die Kleinanzeigen-App übergeben") }

            OutlinedButton(onClick = vm::startOver, modifier = Modifier.fillMaxWidth()) {
                Text("Neue Anzeige beginnen")
            }
        }
    }
}

@Composable
private fun CopyableField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    onCopy: () -> Unit,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 6,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = {
            IconButton(onClick = onCopy) { Icon(Icons.Filled.ContentCopy, contentDescription = "$label kopieren") }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Sichtbare Kennzeichnung: Der Entwurf stammt von einer KI und sollte geprüft werden. */
@Composable
private fun AiDraftNotice(provenance: AiProvenance?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AssistChip(
            onClick = {},
            label = { Text("KI-Entwurf") },
            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, Modifier.padding(0.dp)) },
            colors = AssistChipDefaults.assistChipColors(),
        )
        Text(
            buildString {
                append("Titel, Beschreibung, Preis, Kategorie und Zustand hat eine KI vorgeschlagen")
                provenance?.let { append(" (${it.provider}, ${it.model})") }
                append(". Bitte prüfen und bei Bedarf anpassen, bevor du die Anzeige veröffentlichst.")
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

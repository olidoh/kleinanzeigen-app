package de.olidoh.inserathelfer.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Anleitung auf der Projektseite */
private const val MANUAL_URL = "https://olidoh.github.io/kleinanzeigen-app/"

/** Fragezeichen oben rechts: öffnet die Anleitung im Browser. */
@Composable
fun ManualButton() {
    val ctx = LocalContext.current
    IconButton(onClick = {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MANUAL_URL))) }
    }) {
        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "Anleitung")
    }
}

package com.extensionbox.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.extensionbox.app.ui.viewmodel.InstallState
import com.extensionbox.app.ui.viewmodel.InstallerViewModel
import rikka.shizuku.Shizuku

@Composable
fun InstallerScreen(viewModel: InstallerViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val usingShizuku by viewModel.usingShizuku.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.install(uris)
    }

    DisposableEffect(viewModel) {
        val listener = object : Shizuku.OnBinderReceivedListener {
            override fun onBinderReceived() = viewModel.refreshShizuku()
        }
        Shizuku.addBinderReceivedListener(listener)
        onDispose { Shizuku.removeBinderReceivedListener(listener) }
    }

    LaunchedEffect(Unit) { viewModel.refreshShizuku() }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("APK installer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Install a normal APK, select the base APK first with its split APKs, or choose an APKS, APKM, XAPK, or ZIP archive containing APK files.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (usingShizuku) "Shizuku connected — split/archive installs use shell privileges; single APKs use Android's installer."
                    else "Standard mode — Android will show its normal install confirmation.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "AAB files are development bundles and must first be converted to an .apks archive with bundletool.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = {
                viewModel.clearMessage()
                // Many file providers label APKM/APKS/XAPK as a vendor-specific or
                // unknown MIME type.  Let the picker show all files, then validate
                // the filename and ZIP contents in the view-model.
                picker.launch(arrayOf("*/*"))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            androidx.compose.material3.Icon(Icons.Default.FileOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Select package file(s)")
        }

        when (val current = state) {
            InstallState.Idle -> Unit
            is InstallState.Preparing -> Text(current.message, color = MaterialTheme.colorScheme.primary)
            InstallState.AwaitingConfirmation -> Text("Confirm the installation in Android's installer.", color = MaterialTheme.colorScheme.primary)
            is InstallState.Success -> Text(current.message, color = MaterialTheme.colorScheme.primary)
            is InstallState.Failure -> Text(current.message, color = MaterialTheme.colorScheme.error)
        }
    }
}

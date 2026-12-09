package com.example.manhunt

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun PlayerSetup(initialName: String, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    Column(
        modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ManhuntLogo(Modifier.size(76.dp))
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.displayMedium)
        Text(stringResource(R.string.setup_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(20).filterNot(Char::isISOControl) },
            label = { Text(stringResource(R.string.nickname)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        SetupPermissions()
        Button(
            onClick = { onDone(name.trim()) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) { Text(stringResource(R.string.open_map)) }
    }
}

@Composable
internal fun SetupPermissions() {
    val context = LocalContext.current
    var precise by rememberSaveable { mutableStateOf(context.hasPreciseGameLocation()) }
    var notices by rememberSaveable { mutableStateOf(GameNotifications.canShowSharing(context)) }
    val gps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        precise = context.hasPreciseGameLocation()
    }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notices = GameNotifications.canShowSharing(context)
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        precise = context.hasPreciseGameLocation()
        notices = GameNotifications.canShowSharing(context)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.setup_location), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.setup_gps_info))
        OutlinedButton(
            onClick = {
                gps.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            enabled = !precise,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(if (precise) R.string.permission_granted else R.string.allow_gps)) }
        Text(stringResource(R.string.setup_notices), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.setup_notice_info))
        OutlinedButton(
            onClick = {
                if (Build.VERSION.SDK_INT >= 33) notification.launch(Manifest.permission.POST_NOTIFICATIONS)
                else settings.launch(notificationSettings(context))
            },
            enabled = !notices,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(if (notices) R.string.permission_granted else R.string.allow_notifications)) }
    }
}

internal fun notificationSettings(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        applicationSettings(context)
    }

internal fun applicationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))

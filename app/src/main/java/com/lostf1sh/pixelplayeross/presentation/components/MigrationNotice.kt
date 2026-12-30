package com.lostf1sh.pixelplayeross.presentation.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.lostf1sh.pixelplayeross.R
import timber.log.Timber

private const val PIXELPLAYER_RELEASES_URL = "https://github.com/PixelPlayerHQ/PixelPlayer/releases"

@Composable
fun MigrationDialog(
    onBackup: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.migration_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.migration_body))
                Text(stringResource(R.string.updates_switch_step_backup))
                FilledTonalButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.updates_switch_action_backup))
                }
                Text(stringResource(R.string.migration_step_install))
                FilledTonalButton(onClick = context::openPixelPlayerReleases, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.migration_action_releases))
                }
                Text(stringResource(R.string.migration_step_restore))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.updates_switch_action_close)) }
        }
    )
}

@Composable
fun MigrationCard(onShowSteps: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.migration_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(text = stringResource(R.string.migration_body), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onShowSteps, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.migration_action_steps))
            }
        }
    }
}

private fun Context.openPixelPlayerReleases() {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, PIXELPLAYER_RELEASES_URL.toUri()))
    } catch (error: ActivityNotFoundException) {
        Timber.w(error, "No activity to open PixelPlayer releases")
    }
}

package io.github.tomasmendes94.everything.core.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import androidx.core.net.toUri

/**
 * Returns a function that asks for [permission]. After the user has denied it twice Android no
 * longer shows the dialog at all, so in that case we open the app's system settings page instead.
 */
@Composable
fun rememberPermissionRequest(permission: String, onResult: (granted: Boolean) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
    return remember(permission, activity) {
        {
            val asked = wasAsked(context, permission)
            val dialogAvailable = activity == null || !asked ||
                ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
            if (dialogAvailable) {
                markAsked(context, permission)
                launcher.launch(permission)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                )
            }
        }
    }
}

private fun prefs(context: Context) = context.getSharedPreferences("permission_requests", Context.MODE_PRIVATE)
private fun wasAsked(context: Context, permission: String) = prefs(context).getBoolean(permission, false)
private fun markAsked(context: Context, permission: String) = prefs(context).edit { putBoolean(permission, true) }

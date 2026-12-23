package io.github.tomasmendes94.everything.core.data

import android.annotation.SuppressLint
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Firebase connects by itself, with the values the build took from google-services.json. */
@Suppress("UNUSED_PARAMETER")
internal fun connect(context: Context) = Unit

/** Google's own account picker. */
internal suspend fun googleIdToken(activity: Context): String {
    val option = GetSignInWithGoogleOption.Builder(serverClientId(activity)).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(activity).getCredential(activity, request).credential
    return GoogleIdTokenCredential.createFrom(credential.data).idToken
}

// Also generated from google-services.json, in the app module, where this module cannot name it.
@SuppressLint("DiscouragedApi")
private fun serverClientId(context: Context): String =
    context.getString(context.resources.getIdentifier("default_web_client_id", "string", context.packageName))

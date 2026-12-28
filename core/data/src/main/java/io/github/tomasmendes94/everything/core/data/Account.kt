package io.github.tomasmendes94.everything.core.data

import android.content.Context
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.io.IOException

/** [at] in epoch seconds, as `auth_time` in the security rules, and how many seconds [ago]. Both by the server's clock. */
class SignedIn(val at: Long, val ago: Long)

/** The Google account whose data T shows. You sign in once per device; after that it works offline too. */
class Account internal constructor(private val auth: FirebaseAuth) {
    private val _email = MutableStateFlow(auth.currentUser?.email)

    /** Null while signed out. */
    val email: StateFlow<String?> = _email.asStateFlow()

    private val _refused = MutableStateFlow(false)

    /** The security rules turned the last account away. */
    val refused: StateFlow<Boolean> = _refused.asStateFlow()

    init {
        auth.addAuthStateListener { _email.value = it.currentUser?.email }
    }

    /** [activity] shows Google's account picker. Throws when you cancel or it fails. */
    suspend fun signIn(activity: Context) {
        _refused.value = false
        auth.signInWithCredential(GoogleAuthProvider.getCredential(googleIdToken(activity), null)).await()
    }

    fun signOut() = auth.signOut()

    /** Proves to T's cloud function who is asking. Null while signed out. Needs a connection about once an hour. */
    suspend fun idToken(): String? = try {
        auth.currentUser?.getIdToken(false)?.await()?.token
    } catch (e: FirebaseException) {
        throw IOException("Could not renew the sign-in", e)
    }

    /** When this device last signed in, asked from Google and not from this device. Null while signed out. */
    suspend fun signedIn(): SignedIn? = try {
        auth.currentUser?.getIdToken(true)?.await()?.let { SignedIn(it.authTimestamp, it.issuedAtTimestamp - it.authTimestamp) }
    } catch (e: FirebaseException) {
        throw IOException("Could not renew the sign-in", e)
    }

    internal fun onRefused() {
        _refused.value = true
        signOut()
    }
}

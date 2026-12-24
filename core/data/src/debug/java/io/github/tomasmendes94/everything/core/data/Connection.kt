package io.github.tomasmendes94.everything.core.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

// Debug builds never touch the real data: they use the Firebase emulators on the PC (see firebase/)
// and a made-up account. The release version of this file is in src/release.

internal fun connect(context: Context) {
    val pc = "10.0.2.2" // the PC, as seen from an Android emulator
    val options = FirebaseOptions.Builder().setProjectId("demo-t").setApplicationId("1:1:android:1").setApiKey("demo")
        .setStorageBucket("demo-t.firebasestorage.app").build()
    FirebaseApp.initializeApp(context, options)
    FirebaseAuth.getInstance().useEmulator(pc, 9099)
    FirebaseFirestore.getInstance().useEmulator(pc, 8080)
}

/** The Auth emulator accepts unsigned tokens. This account is the owner in the rules as they are in the repo. */
@Suppress("UNUSED_PARAMETER")
internal suspend fun googleIdToken(activity: Context): String =
    """{"sub": "owner", "email": "owner@example.com", "email_verified": true}"""

package io.github.tomasmendes94.everything.core.push

import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/** Google's address for T on this device. */
internal suspend fun pushToken(): String = FirebaseMessaging.getInstance().token.await()

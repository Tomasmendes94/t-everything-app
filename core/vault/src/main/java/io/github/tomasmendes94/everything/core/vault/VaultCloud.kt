package io.github.tomasmendes94.everything.core.vault

import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.Expected
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.data.SettingsAnswer
import io.github.tomasmendes94.everything.core.data.SignedIn
import kotlinx.coroutines.flow.Flow

/** The part of the cloud that the vault uses, so that the tests can put one in its place that misbehaves. See `ModuleStore`. */
internal interface VaultCloud {
    val keys: Flow<SettingsAnswer?>
    val refused: Flow<Boolean>
    fun answers(collection: String): Flow<Answer?>
    suspend fun keysNow(): Fields?
    suspend fun documentNow(collection: String, id: String): Fields?
    suspend fun changeNow(keys: Fields, changes: List<Change> = emptyList(), expected: Expected? = null, onlyIf: (Fields?) -> Boolean): Boolean
    fun change(changes: List<Change>)
    suspend fun signedIn(): SignedIn?
}

internal class FirestoreVaultCloud(private val cloud: Cloud) : VaultCloud {
    private val store = cloud.module("passwords")
    override val keys = store.settingsAnswers
    override val refused = cloud.account.refused
    override fun answers(collection: String) = store.answers(collection)
    override suspend fun keysNow() = store.settingsNow()
    override suspend fun documentNow(collection: String, id: String) = store.documentNow(collection, id)
    override suspend fun changeNow(keys: Fields, changes: List<Change>, expected: Expected?, onlyIf: (Fields?) -> Boolean) = store.changeNow(keys, changes, expected, onlyIf)
    override fun change(changes: List<Change>) = store.change(changes)
    override suspend fun signedIn() = cloud.account.signedIn()
}

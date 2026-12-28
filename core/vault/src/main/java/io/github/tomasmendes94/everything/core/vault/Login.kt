package io.github.tomasmendes94.everything.core.vault

/** One login, as you see it. Its toString never shows what is in it, so that it cannot end up in a log. */
data class Login(
    val title: String = "",
    val username: String = "",
    val password: String = "",
    /** Where it may be filled in: addresses such as "https://accounts.example.com". */
    val sites: List<String> = emptyList(),
    /** The apps it may be filled in. */
    val apps: List<AppSignature> = emptyList(),
    val note: String = "",
    /** For the bank and the main Google account: T never gives it to a PC. */
    val neverToPc: Boolean = false,
    /** Newest first. For when a site did not take a change. */
    val oldPasswords: List<OldPassword> = emptyList(),
    val passkeys: List<Passkey> = emptyList(),
    /** When the password was set, in epoch milliseconds; 0 = not known. */
    val passwordAt: Long = 0,
    /** Fields from another password manager that T has no place for. T only keeps them. */
    val extra: Map<String, String> = emptyMap(),
) {
    override fun toString() = "Login"
}

/** An app by its ID and the SHA-256 of the certificate it is signed with (lower-case hex): anyone can copy the ID alone. */
data class AppSignature(val packageName: String, val certificate: String)

data class OldPassword(val password: String, /** Until when it was used, in epoch milliseconds. */ val until: Long) {
    override fun toString() = "OldPassword"
}

/** All binary values are base64url without padding, as in WebAuthn. */
data class Passkey(
    val credentialId: String,
    val rpId: String,
    val userHandle: String,
    val userName: String,
    val userDisplayName: String,
    /** PKCS #8, an EC key on P-256 (ES256). */
    val privateKey: String,
    val createdAt: Long,
) {
    override fun toString() = "Passkey"
}

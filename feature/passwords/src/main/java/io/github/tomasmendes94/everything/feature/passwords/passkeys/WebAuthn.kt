package io.github.tomasmendes94.everything.feature.passwords.passkeys

import io.github.tomasmendes94.everything.core.vault.Passkey
import io.github.tomasmendes94.everything.feature.passwords.autofill.hash
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// What a site asks for and gets, by WebAuthn (https://www.w3.org/TR/webauthn-3/). Without anything of Android, so that tests can check it.

internal fun ByteArray.base64(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

/** Throws an IllegalArgumentException for anything else. */
internal fun String.unbase64(): ByteArray = Base64.getUrlDecoder().decode(trimEnd('='))

/** The one way to write an ID: files of other apps can have it with "=" at the end. */
private fun String.sameId() = trimEnd('=')

/** What a site wants for a new passkey. */
internal class CreateOptions(
    val rpId: String?,
    val challenge: ByteArray,
    val userHandle: ByteArray,
    val userName: String,
    val displayName: String,
    /** The site takes the only kind of key that T makes. */
    val es256: Boolean,
    /** The site knows these passkeys of this account already. */
    val exclude: Set<String>,
    /** The site asks whether the passkey can be found without its ID. T's always can. */
    private val credProps: Boolean,
) {
    fun make(rpId: String, client: ClientData, now: Long): New {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val public = pair.public as ECPublicKey
        val id = ByteArray(32).also(SecureRandom()::nextBytes)
        val x = public.w.affineX.to32()
        val y = public.w.affineY.to32()
        // 1: kty = 2 (EC2), 3: alg = -7 (ES256), -1: crv = 1 (P-256)
        val key = cbor(linkedMapOf(1 to 2, 3 to ES256, -1 to 1, -2 to x, -3 to y))
        // An authenticator of no known make: all zeros.
        val data = authenticatorData(rpId, FLAGS or HAS_KEY) + ByteArray(16) + byteArrayOf((id.size shr 8).toByte(), id.size.toByte()) + id + key
        val answer = answer(
            id.base64(),
            JSONObject().put("clientDataJSON", client.json.base64()).put("attestationObject", cbor(linkedMapOf("fmt" to "none", "attStmt" to emptyMap<Any, Any>(), "authData" to data)).base64())
                .put("transports", JSONArray(listOf("internal", "hybrid"))).put("authenticatorData", data.base64()).put("publicKeyAlgorithm", ES256).put("publicKey", public.encoded.base64()),
            if (credProps) JSONObject().put("credProps", JSONObject().put("rk", true)) else JSONObject(),
        )
        return New(Passkey(id.base64(), rpId, userHandle.base64(), userName, displayName, pair.private.encoded.base64(), now), answer)
    }

    class New(val passkey: Passkey, /** For the site. There is nothing secret in it. */ val answer: String)

    companion object {
        /** Null when it is not what WebAuthn says. */
        fun read(text: String): CreateOptions? = reading {
            val json = JSONObject(text)
            val user = json.getJSONObject("user")
            val kinds = json.optJSONArray("pubKeyCredParams").objects()
            CreateOptions(
                json.optJSONObject("rp")?.name("id"), json.challenge(),
                user.text("id").unbase64().also { require(it.size in 1..64) }, user.text("name"), user.text("displayName"),
                // None at all means the usual ones, and ES256 is one of them.
                kinds.isEmpty() || kinds.any { it.optString("type") == PUBLIC_KEY && it.optInt("alg") == ES256 },
                json.ids("excludeCredentials"), json.optJSONObject("extensions")?.optBoolean("credProps") == true,
            )
        }
    }
}

/** What a site wants to sign you in. */
internal class GetOptions(val rpId: String?, val challenge: ByteArray, /** Null: any passkey of the site will do. */ private val allow: Set<String>?) {
    fun allows(passkey: Passkey) = allow == null || passkey.credentialId.sameId() in allow

    companion object {
        fun read(text: String): GetOptions? = reading {
            val json = JSONObject(text)
            GetOptions(json.name("rpId"), json.challenge(), json.ids("allowCredentials").takeIf { json.optJSONArray("allowCredentials").objects().isNotEmpty() })
        }
    }
}

internal fun CreateOptions.excludes(passkey: Passkey) = passkey.credentialId.sameId() in exclude

/** What the site gets to see of the browser or app that asks. */
internal class ClientData private constructor(val json: ByteArray, val hash: ByteArray) {
    companion object {
        /**
         * [given] is the hash of what the browser made itself: it puts that in the place of [json] afterwards. Never take it from another app than a
         * browser: it could say that it is any site.
         */
        fun of(type: String, challenge: ByteArray, caller: Verdict.Good, given: ByteArray?): ClientData {
            if (given != null && caller.app == null) return ClientData("{}".toByteArray(), given)
            // In this order and without any spaces, as WebAuthn writes it. Nothing in here can have a quote in it.
            val json = """{"type":"$type","challenge":"${challenge.base64()}","origin":"${caller.origin}","crossOrigin":false}""".toByteArray()
            return ClientData(json, json.hash("SHA-256"))
        }

        const val CREATE = "webauthn.create"
        const val GET = "webauthn.get"
    }
}

/** The answer for the site. Throws a GeneralSecurityException or an IllegalArgumentException when the key is damaged. */
internal fun Passkey.signIn(client: ClientData): String {
    val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateKey.unbase64()))
    val data = authenticatorData(rpId, FLAGS)
    val signature = Signature.getInstance("SHA256withECDSA").run {
        initSign(key)
        update(data)
        update(client.hash)
        sign()
    }
    val response = JSONObject().put("clientDataJSON", client.json.base64()).put("authenticatorData", data.base64()).put("signature", signature.base64())
    if (userHandle.isNotEmpty()) response.put("userHandle", userHandle.sameId())
    return answer(credentialId.sameId(), response, JSONObject())
}

private const val PUBLIC_KEY = "public-key"
private const val ES256 = -7

/** The owner was there (0x01) and proved who they are (0x04); the passkey may be on more devices (0x08), and it is (0x10). */
private const val FLAGS = 0x1D
private const val HAS_KEY = 0x40

/** The counter at the end is always 0: it cannot count over several devices. */
private fun authenticatorData(rpId: String, flags: Int) = rpId.toByteArray().hash("SHA-256") + flags.toByte() + ByteArray(4)

private fun answer(id: String, response: JSONObject, extensions: JSONObject) = JSONObject().put("id", id).put("rawId", id).put("type", PUBLIC_KEY)
    .put("authenticatorAttachment", "platform").put("response", response).put("clientExtensionResults", extensions).toString()

private inline fun <T> reading(read: () -> T): T? = try {
    read()
} catch (_: JSONException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Android makes the word "null" of a null. */
private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONObject.name(key: String) = text(key).ifEmpty { null }
private fun JSONObject.challenge() = text("challenge").unbase64().also { require(it.isNotEmpty()) }
private fun JSONObject.ids(key: String) = optJSONArray(key).objects().filter { it.optString("type") == PUBLIC_KEY }.map { it.text("id").sameId() }.toSet()
private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

private fun BigInteger.to32(): ByteArray = toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }

/** The little of CBOR (RFC 8949) that is needed. */
internal fun cbor(value: Any): ByteArray = when (value) {
    is Int -> if (value >= 0) head(0, value) else head(1, -1 - value)
    is ByteArray -> head(2, value.size) + value
    is String -> value.toByteArray().let { head(3, it.size) + it }
    is Map<*, *> -> value.entries.fold(head(5, value.size)) { all, (key, one) -> all + cbor(key!!) + cbor(one!!) }
    else -> throw IllegalArgumentException("Not in CBOR here")
}

private fun head(kind: Int, number: Int): ByteArray {
    val first = kind shl 5
    return when {
        number < 24 -> byteArrayOf((first or number).toByte())
        number < 0x100 -> byteArrayOf((first or 24).toByte(), number.toByte())
        number < 0x10000 -> byteArrayOf((first or 25).toByte(), (number shr 8).toByte(), number.toByte())
        else -> byteArrayOf((first or 26).toByte(), (number shr 24).toByte(), (number shr 16).toByte(), (number shr 8).toByte(), number.toByte())
    }
}

package io.github.tomasmendes94.everything.update

import io.github.tomasmendes94.everything.BuildConfig
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private val RELEASES = BuildConfig.RELEASES

/** The small file the release workflow publishes next to T.apk. */
data class Release(
    val versionCode: Int,
    val versionName: String,
    val sha256: String,
    /** Null for a release without a watch app. */
    val watchSha256: String? = null,
) {
    /** The APK of exactly this version, so a release published meanwhile cannot mix the two files. */
    val apkUrl get() = "$RELEASES/download/v$versionName/T.apk"

    val watchApkUrl get() = "$RELEASES/download/v$versionName/T-watch.apk"

    companion object {
        val LATEST_URL = "$RELEASES/latest/download/version.json"

        fun url(versionName: String) = "$RELEASES/download/v$versionName/version.json"

        fun parse(json: String): Release = JSONObject(json).run {
            Release(getInt("versionCode"), getString("versionName"), getString("sha256"), optString("watchSha256").ifEmpty { null })
        }
    }
}

/**
 * The only way T reads a version.json. With [keys] (app/second-key.txt), the file must carry a signature of a key that
 * GitHub never has, so that whoever takes over the account cannot ship a T. Nothing is parsed before that is checked.
 */
internal fun fetchRelease(
    url: String,
    keys: String = BuildConfig.SECOND_KEYS,
    get: (String) -> ByteArray = { address -> httpGet(address, ::readSmall) },
): Release {
    val json = get(url)
    if (keys.isNotEmpty()) {
        val signature = try {
            get("$url.sig")
        } catch (e: FileNotFoundException) {
            throw IOException("This update has no second signature, so T will not install it")
        }
        if (keys.split(",").none { signedBy(it, json, signature) }) {
            throw IOException("The second signature of this update is wrong, so T will not install it")
        }
    }
    return Release.parse(json.decodeToString())
}

/** Both files are far below 1 KB. A huge one would fill the memory and close T every time it starts. */
internal fun readSmall(input: InputStream): ByteArray {
    val most = 64 * 1024
    val bytes = ByteArray(most + 1)
    var size = 0
    while (size < bytes.size) {
        val n = input.read(bytes, size, bytes.size - size)
        if (n < 0) return bytes.copyOf(size)
        size += n
    }
    throw IOException("GitHub gave a file that is too large")
}

/** ECDSA P-256 over the exact bytes. [key] is base64 X.509, [signature] base64 DER, as scripts/sign-release.mjs writes them. */
private fun signedBy(key: String, data: ByteArray, signature: ByteArray): Boolean = runCatching {
    val public = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key)))
    Signature.getInstance("SHA256withECDSA").run {
        initVerify(public)
        update(data)
        verify(Base64.getMimeDecoder().decode(signature))
    }
}.getOrDefault(false)

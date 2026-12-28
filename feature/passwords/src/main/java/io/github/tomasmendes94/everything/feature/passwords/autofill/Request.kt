package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.app.assist.AssistStructure
import android.app.assist.AssistStructure.ViewNode
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.view.autofill.AutofillId
import io.github.tomasmendes94.everything.core.vault.AppSignature
import java.security.MessageDigest

/** What is on the screen of an app. */
internal class Screen(val fields: List<Field>, private val ids: List<AutofillId>) {
    fun id(field: Field) = ids[field.index]
}

/** On the web, a field without an address of its own is on the site of what it is in. With only a scheme, such as "data", it is on no site at all. */
internal fun originOf(scheme: String?, domain: String?, outer: String?): String? = when {
    !domain.isNullOrEmpty() -> "${scheme ?: "unknown"}://$domain"
    !scheme.isNullOrEmpty() -> "$scheme://"
    else -> outer
}

internal fun AssistStructure.read(): Screen {
    val fields = mutableListOf<Field>()
    val ids = mutableListOf<AutofillId>()

    fun read(node: ViewNode, outer: String?, hidden: Boolean) {
        val origin = originOf(node.webScheme, node.webDomain, outer)
        val html = node.htmlInfo?.attributes?.associate { it.first.lowercase() to it.second.orEmpty() }.orEmpty()
        val unseen = hidden || node.visibility != View.VISIBLE || html["visibility"] == "invisible"
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
            fields += Field(
                fields.size, origin,
                hints = node.autofillHints.orEmpty().flatMap { it.split(' ') } + html["autocomplete"].orEmpty().split(' '),
                type = html["type"]?.lowercase(),
                words = listOfNotNull(node.idEntry, node.hint, node.contentDescription?.toString(), html["name"], html["id"], html["label"], html["placeholder"], html["aria-label"]),
                inputType = node.inputType,
                focused = node.isFocused,
                visible = !unseen,
                value = node.autofillValue?.takeIf { it.isText }?.textValue?.toString().orEmpty(),
            )
            ids += id
        }
        for (i in 0 until node.childCount) read(node.getChildAt(i), origin, unseen)
    }
    for (i in 0 until windowNodeCount) read(getWindowNodeAt(i).rootViewNode, null, false)
    return Screen(fields, ids)
}

/**
 * The app that [AssistStructure] is of. Android itself puts the ID in, so an app cannot pass for another one. Null when T cannot see how it is signed.
 */
private fun Context.app(packageName: String): AppAsker? = try {
    val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    app(packageName, checkNotNull(info.signingInfo), info.applicationInfo)
} catch (_: PackageManager.NameNotFoundException) {
    null
} catch (_: RuntimeException) { // nothing that says who signed it
    null
}

/** [packageName] and [signing] have to come from Android. Throws a RuntimeException when nothing says who signed it. */
internal fun Context.app(packageName: String, signing: SigningInfo, info: ApplicationInfo?): AppAsker {
    // The history goes from the first certificate to the present one: Android checked that each owner signed for the next one. An app that is signed by
    // several at once has no history, and each of them did sign it.
    val all = (if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory).map { it.toByteArray() }
    return AppAsker(
        info?.loadLabel(packageManager)?.toString()?.trim()?.take(60)?.ifEmpty { null } ?: packageName,
        AppSignature(packageName, all.last().hash("SHA-256").hex()),
        all.map { it.hash("SHA-256").hex() }.toSet(),
        all.map { Base64.encodeToString(it.hash("SHA-512"), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) }.toSet(),
    )
}

internal fun ByteArray.hash(kind: String) = MessageDigest.getInstance(kind).digest(this)
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/** Who asks for something in [origin]. */
internal fun Context.asker(packageName: String, origin: String?): Asker? = if (packageName == this.packageName) null else app(packageName)?.let { askerOf(it, it.certificates, origin) }

/** The fields that an answer may fill in, and nothing else. All of them are on the same site. */
internal class Target(val asker: Asker, val username: AutofillId?, val password: AutofillId?, val new: List<AutofillId>) {
    val forLogin get() = listOfNotNull(username, password)

    /** For the intent of T's own activity. It never says anything about a login in the vault. */
    fun bundle() = Bundle().apply {
        when (asker) {
            is SiteAsker -> {
                putString("host", asker.host)
                putBoolean("local", asker.local)
            }
            is AppAsker -> {
                putString("name", asker.name)
                putString("package", asker.app.packageName)
                putString("certificate", asker.app.certificate)
                putStringArray("certificates", asker.certificates.toTypedArray())
                putStringArray("sha512", asker.sha512.toTypedArray())
                asker.page?.let {
                    putString("page host", it.host)
                    putString("page", it.shown)
                }
            }
        }
        putParcelable("username", username)
        putParcelable("password", password)
        putParcelableArrayList("new", ArrayList(new))
    }

    companion object {
        @Suppress("DEPRECATION") // the new ones are from API 33
        fun of(bundle: Bundle): Target = with(bundle) {
            classLoader = AutofillId::class.java.classLoader
            val asker = getString("host")?.let { SiteAsker(it, getBoolean("local")) } ?: AppAsker(
                getString("name")!!, AppSignature(getString("package")!!, getString("certificate")!!), getStringArray("certificates")!!.toSet(), getStringArray("sha512")!!.toSet(),
                getString("page")?.let { AppAsker.Page(getString("page host"), it) },
            )
            Target(asker, getParcelable("username"), getParcelable("password"), getParcelableArrayList<AutofillId>("new")!!)
        }
    }
}

package io.github.tomasmendes94.everything.core.vault

import org.json.JSONArray
import org.json.JSONObject

// A login as JSON. A newer T can have written fields that this one does not know: they stay in it when this one changes the login.

/** [before] is what the login was, with everything in it. */
internal fun Login.toJson(before: JSONObject?): JSONObject = copyOf(before).apply {
    put("title", title)
    put("username", username)
    put("password", password)
    put("sites", JSONArray(sites))
    put("apps", items(before, "apps", apps.map { JSONObject().put("package", it.packageName).put("certificate", it.certificate) }, "package", "certificate"))
    put("note", note)
    put("neverToPc", neverToPc)
    put("old", items(before, "old", oldPasswords.map { JSONObject().put("password", it.password).put("until", it.until) }, "password", "until"))
    put(
        "passkeys",
        items(
            before, "passkeys",
            passkeys.map {
                JSONObject().put("id", it.credentialId).put("rp", it.rpId).put("user", it.userHandle).put("name", it.userName)
                    .put("displayName", it.userDisplayName).put("key", it.privateKey).put("createdAt", it.createdAt)
            },
            "id",
        ),
    )
    put("passwordAt", passwordAt)
    put("extra", JSONObject(extra))
}

/** Throws JSONException when something is not what it should be. Its message can quote a password, so it must not go any further. */
internal fun JSONObject.toLogin() = Login(
    title = text("title"),
    username = text("username"),
    password = text("password"),
    sites = getJSONArray("sites").let { list -> List(list.length()) { list.getString(it) } },
    apps = objects("apps").map { AppSignature(it.text("package"), it.text("certificate")) },
    note = text("note"),
    neverToPc = getBoolean("neverToPc"),
    oldPasswords = objects("old").map { OldPassword(it.text("password"), it.getLong("until")) },
    passkeys = objects("passkeys").map {
        Passkey(it.text("id"), it.text("rp"), it.text("user"), it.text("name"), it.text("displayName"), it.text("key"), it.getLong("createdAt"))
    },
    passwordAt = getLong("passwordAt"),
    extra = getJSONObject("extra").let { extra -> extra.keys().asSequence().associateWith { extra.getString(it) } },
)

/** Only what this T does not know, to compare. */
internal fun JSONObject.unknown(): String = JSONObject(toString()).also { copy -> Login().toJson(null).keys().forEach(copy::remove) }.toString()

private fun JSONObject.text(name: String): String = getString(name)

private fun JSONObject.objects(name: String): List<JSONObject> = getJSONArray(name).let { list -> List(list.length()) { list.getJSONObject(it) } }

private fun copyOf(json: JSONObject?) = if (json == null) JSONObject() else JSONObject(json.toString())

/** [items], each on top of the one in [before] that has the same [keys]. */
private fun items(before: JSONObject?, name: String, items: List<JSONObject>, vararg keys: String): JSONArray {
    val old = before?.objects(name).orEmpty()
    return JSONArray(
        items.map { item ->
            val same = old.firstOrNull { known -> keys.all { "${known.get(it)}" == "${item.get(it)}" } }
            copyOf(same).apply { item.keys().forEach { put(it, item.get(it)) } }
        },
    )
}

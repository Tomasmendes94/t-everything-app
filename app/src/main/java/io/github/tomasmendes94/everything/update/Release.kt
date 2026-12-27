package io.github.tomasmendes94.everything.update

import org.json.JSONObject

private const val RELEASES = "https://github.com/Tomasmendes94/t-everything-app/releases"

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
        const val LATEST_URL = "$RELEASES/latest/download/version.json"

        fun url(versionName: String) = "$RELEASES/download/v$versionName/version.json"

        fun parse(json: String): Release = JSONObject(json).run {
            Release(getInt("versionCode"), getString("versionName"), getString("sha256"), optString("watchSha256").ifEmpty { null })
        }
    }
}

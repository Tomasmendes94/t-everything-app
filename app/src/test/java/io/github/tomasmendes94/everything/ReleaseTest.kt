package io.github.tomasmendes94.everything

import io.github.tomasmendes94.everything.update.Release
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseTest {
    @Test
    fun `reads the file the workflow publishes`() {
        val release = Release.parse("""{"versionCode":200,"versionName":"0.2","sha256":"abc123"}""")
        assertEquals(Release(200, "0.2", "abc123"), release)
        assertEquals(
            "https://github.com/Tomasmendes94/t-everything-app/releases/download/v0.2/T.apk",
            release.apkUrl,
        )
    }

    @Test
    fun `knows the app for the watch`() {
        val release = Release.parse("""{"versionCode":2000,"versionName":"0.20","sha256":"abc123","watchSha256":"def456"}""")
        assertEquals("def456", release.watchSha256)
        assertEquals("https://github.com/Tomasmendes94/t-everything-app/releases/download/v0.20/T-watch.apk", release.watchApkUrl)
    }

    @Test(expected = org.json.JSONException::class)
    fun `rejects a file without a checksum`() {
        Release.parse("""{"versionCode":200,"versionName":"0.2"}""")
    }
}

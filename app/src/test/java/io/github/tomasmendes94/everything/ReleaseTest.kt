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

    @Test(expected = org.json.JSONException::class)
    fun `rejects a file without a checksum`() {
        Release.parse("""{"versionCode":200,"versionName":"0.2"}""")
    }
}

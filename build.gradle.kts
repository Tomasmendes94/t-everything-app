// Top-level build file: only declares plugin versions; each module applies what it needs.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
}

// The release workflow passes the version from the git tag: "v0.2" becomes -Pt.version=0.2.
// 0.2 -> 200, 0.2.1 -> 201, 1.0 -> 10000, so a later version always has a higher code.
// The phone and the watch app always have the same version.
val tVersion by extra(providers.gradleProperty("t.version").getOrElse("0.0.1"))
val tVersionCode by extra(
    run {
        val parts = tVersion.split(".").map { it.toIntOrNull() ?: error("Bad version: $tVersion") }
        require(parts.size in 2..3 && parts.drop(1).all { it in 0..99 }) { "Bad version: $tVersion" }
        parts[0] * 10_000 + parts[1] * 100 + (parts.getOrNull(2) ?: 0)
    },
)

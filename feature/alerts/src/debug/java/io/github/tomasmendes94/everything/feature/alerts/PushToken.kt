package io.github.tomasmendes94.everything.feature.alerts

/** The name of this emulator for adb, which backend/agent/dev.mjs pushes with. Set by scripts/sync-test.sh; the first one by default. */
internal suspend fun pushToken(): String =
    ProcessBuilder("getprop", "debug.t.device").start().inputStream.bufferedReader().readText().trim().ifEmpty { "emulator-5554" }

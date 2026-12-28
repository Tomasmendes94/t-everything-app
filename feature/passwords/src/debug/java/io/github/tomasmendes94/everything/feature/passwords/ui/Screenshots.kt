package io.github.tomasmendes94.everything.feature.passwords.ui

/** Only for looking at the screens on an emulator: `adb shell setprop debug.t.screenshots 1`. */
internal fun screenshotsAllowed(): Boolean =
    ProcessBuilder("getprop", "debug.t.screenshots").start().inputStream.bufferedReader().readText().trim() == "1"

package io.github.tomasmendes94.everything.core.files

import com.google.firebase.storage.FirebaseStorage

/** Debug builds use the Storage emulator on the PC, as core/data does for the rest. */
internal fun connect(storage: FirebaseStorage) = storage.useEmulator("10.0.2.2", 9199)

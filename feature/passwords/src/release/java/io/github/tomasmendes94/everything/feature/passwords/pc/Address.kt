package io.github.tomasmendes94.everything.feature.passwords.pc

import io.github.tomasmendes94.everything.core.data.Cloud

/** Cloud Run gives a service this address. backend/share/README.md has the name and the region. */
internal fun address(cloud: Cloud) = "https://t-share-${cloud.projectNumber}.europe-southwest1.run.app"

package io.github.tomasmendes94.everything.feature.codes

import io.github.tomasmendes94.everything.core.data.Cloud

/** Cloud Run gives a service this address. backend/agent/README.md has the name and the region. */
internal fun address(cloud: Cloud) = "https://t-agent-${cloud.projectNumber}.europe-southwest1.run.app"

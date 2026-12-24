package io.github.tomasmendes94.everything.core.ai

import io.github.tomasmendes94.everything.core.data.Cloud

/** Cloud Run gives a service this address. backend/ai/README.md has the name and the region. */
internal fun address(cloud: Cloud) = "https://t-ai-${cloud.projectNumber}.europe-southwest1.run.app"

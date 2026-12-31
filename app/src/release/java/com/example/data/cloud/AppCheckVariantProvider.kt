package com.example.data.cloud

import android.content.Context
import android.content.Intent
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val PROVIDER_NAME = "PlayIntegrity"

internal fun installVariantAppCheckOnApplicationStart(context: Context): String? {
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        PlayIntegrityAppCheckProviderFactory.getInstance()
    )
    return PROVIDER_NAME
}

internal fun persistVariantDebugTokenIfPresent(context: Context, intent: Intent?): Boolean = false

internal fun isUnregisteredDebugAttestationHintEnabled(): Boolean = false

internal fun installVariantAppCheckProvider(context: Context, intent: Intent?): String {
    return installVariantAppCheckOnApplicationStart(context) ?: PROVIDER_NAME
}

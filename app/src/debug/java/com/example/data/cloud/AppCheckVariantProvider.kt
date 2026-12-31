package com.example.data.cloud

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val TAG = "AppCheckHelper"
private const val PROVIDER_NAME = "Debug"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

internal fun installVariantAppCheckOnApplicationStart(context: Context): String? {
    // Debug provider harus menunggu MainActivity agar dapat membaca extra token dari launch Intent.
    return null
}

internal fun persistVariantDebugTokenIfPresent(context: Context, intent: Intent?): Boolean {
    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
    if (debugToken.isNullOrEmpty()) return false
    val persistenceKey = FirebaseApp.getInstance().persistenceKey
    val prefs = context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
    // Gunakan commit() secara sinkron agar token tersedia sebelum DebugAppCheckProviderFactory membacanya.
    prefs.edit()
        .putString(DEBUG_SECRET_KEY, debugToken)
        .commit()
    Log.d(TAG, "App Check debug secret configured from launch intent.")
    return true
}

internal fun isUnregisteredDebugAttestationHintEnabled(): Boolean = true

internal fun installVariantAppCheckProvider(context: Context, intent: Intent?): String {
    val hasIntentToken = persistVariantDebugTokenIfPresent(context, intent)
    if (!hasIntentToken) {
        Log.w(TAG, "No debug token found in launch intent; SDK will use/generate local debug secret.")
    }

    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    return PROVIDER_NAME
}

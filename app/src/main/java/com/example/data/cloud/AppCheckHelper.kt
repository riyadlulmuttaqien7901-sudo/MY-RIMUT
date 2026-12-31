package com.example.data.cloud

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck

private const val TAG = "AppCheckHelper"

@Volatile
private var isProviderInstalled = false

@Volatile
private var isDiagnosticCheckStarted = false

@Volatile
private var installedProviderName = "Unknown"

private val initLock = Any()

/**
 * Menginisialisasi Firebase App Check lebih awal pada `Application.onCreate()` hanya untuk
 * varian yang tidak membutuhkan `Intent` peluncuran (Release: Play Integrity).
 * Pada varian Debug, fungsi ini tidak melakukan apa pun agar `MainActivity.onCreate()`
 * tetap dapat membaca `FIREBASE_APPCHECK_DEBUG_TOKEN` dari `Intent`.
 */
fun configureAppCheckForApplication(context: Context) {
    try {
        synchronized(initLock) {
            if (isProviderInstalled) return
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val provider = installVariantAppCheckOnApplicationStart(context.applicationContext)
            if (provider != null) {
                isProviderInstalled = true
                installedProviderName = provider
                Log.i(TAG, "App Check provider installed in Application.onCreate() [provider=$provider].")
                probeAppCheckTokenSafely(provider)
            } else {
                Log.d(TAG, "App Check initialization deferred to MainActivity.onCreate() for this build variant.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check in Application.onCreate(): ${formatAppCheckError(e)}")
    }
}

/**
 * Mengonfigurasi Firebase App Check sebelum UI Compose, ViewModel, atau panggilan jaringan
 * Firestore/Auth dijalankan. Idempoten: jika provider Release sudah terpasang di
 * `Application.onCreate()`, tidak akan memasang ulang provider maupun membuat `FirebaseApp` ganda.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        synchronized(initLock) {
            if (isProviderInstalled) {
                persistVariantDebugTokenIfPresent(context, intent)
                Log.d(TAG, "App Check already installed [provider=$installedProviderName]; skipping reinstall.")
                probeAppCheckTokenSafely(installedProviderName)
                return
            }
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val provider = installVariantAppCheckProvider(context, intent)
            isProviderInstalled = true
            installedProviderName = provider
            Log.i(TAG, "App Check provider installed in MainActivity.onCreate() [provider=$provider].")
            probeAppCheckTokenSafely(provider)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check in MainActivity.onCreate(): ${formatAppCheckError(e)}")
    }
}

/**
 * Mengambil status token App Check (`getAppCheckToken(false)`) satu kali per proses untuk
 * diagnostik tanpa pernah mencetak isi token.
 */
private fun probeAppCheckTokenSafely(providerName: String) {
    if (isDiagnosticCheckStarted) return
    isDiagnosticCheckStarted = true

    runCatching {
        FirebaseAppCheck.getInstance()
            .getAppCheckToken(false)
            .addOnSuccessListener { result ->
                val nowMs = System.currentTimeMillis()
                val remainingSec = ((result.expireTimeMillis - nowMs) / 1000L).coerceAtLeast(0L)
                Log.i(
                    TAG,
                    "App Check token acquired successfully [provider=$providerName, " +
                        "expireTimeMillis=${result.expireTimeMillis}, remainingSec=$remainingSec]."
                )
            }
            .addOnFailureListener { error ->
                val detail = formatAppCheckError(error)
                val isUnregisteredDebug403 = isUnregisteredDebugAttestationHintEnabled() &&
                    detail.contains("403") &&
                    detail.contains("App attestation failed", ignoreCase = true)
                if (isUnregisteredDebug403) {
                    Log.w(
                        TAG,
                        "App Check debug token is not yet registered in Firebase Console " +
                            "[provider=$providerName]: $detail. " +
                            "Register the local UUID printed under tag DebugAppCheckProvider in " +
                            "Firebase Console -> App Check -> Apps -> id.riyadlulmuttaqien.myrimut.idwozv -> Manage debug tokens. " +
                            "Auth and Firestore continue normally while Enforcement is OFF."
                    )
                } else {
                    Log.e(
                        TAG,
                        "App Check token request FAILED [provider=$providerName]: $detail"
                    )
                }
            }
    }.onFailure { error ->
        Log.e(
            TAG,
            "Unable to start App Check token diagnostic [provider=$providerName]: ${formatAppCheckError(error)}"
        )
    }
}

private fun formatAppCheckError(error: Throwable): String {
    val parts = mutableListOf<String>()
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < 5) {
        val type = current.javaClass.name
        val statusCode = if (current is ApiException) "statusCode=${current.statusCode}, " else ""
        val message = current.message?.trim().takeUnless { it.isNullOrEmpty() } ?: "(no message)"
        parts.add("[$depth] $type (${statusCode}message=$message)")
        current = current.cause?.takeIf { it !== current }
        depth++
    }
    return parts.joinToString(" <- ")
}

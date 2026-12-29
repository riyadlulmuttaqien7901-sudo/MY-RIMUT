package com.example.data.cloud

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp

private const val TAG = "AppCheckHelper"

/**
 * Mengonfigurasi Firebase App Check sebelum UI Compose, ViewModel, atau panggilan jaringan
 * Firestore/Auth dijalankan. Pemilihan provider didelegasikan ke varian build (`debug`/`release`)
 * agar dependensi Debug Provider tidak ikut masuk ke APK rilis produksi.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        installVariantAppCheckProvider(context, intent)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

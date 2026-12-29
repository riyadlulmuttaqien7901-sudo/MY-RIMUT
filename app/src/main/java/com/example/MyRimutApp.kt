package com.example

import android.app.Application
import android.util.Log
import com.example.data.cloud.CloudRepository
import com.example.data.cloud.configureAppCheckForApplication
import com.example.data.local.MyRimutDatabase
import com.example.data.local.PrayerPrefsManager
import com.example.data.repository.MyRimutRepository
import com.example.receiver.AdzanAlarmReceiver
import com.google.firebase.FirebaseApp

class MyRimutApp : Application() {
    lateinit var database: MyRimutDatabase
        private set
    lateinit var repository: MyRimutRepository
        private set
    val cloudRepository: CloudRepository by lazy {
        CloudRepository(this)
    }
    lateinit var prefsManager: PrayerPrefsManager
        private set

    @Volatile
    var isFirebaseReady: Boolean = false
        private set

    @Volatile
    var firebaseInitError: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        database = MyRimutDatabase.getInstance(this)
        repository = MyRimutRepository(database)
        prefsManager = PrayerPrefsManager(this)

        runCatching {
            val initialized = FirebaseApp.getApps(this).isNotEmpty() ||
                FirebaseApp.initializeApp(this) != null
            val dbId = runCatching { getString(R.string.firestore_database_id) }.getOrNull()
            if (!initialized) {
                isFirebaseReady = false
                firebaseInitError = "File app/google-services.json belum terpasang di APK ini."
                Log.e("MyRimutApp", "FirebaseApp gagal diinisialisasi: google-services.json tidak tersedia.")
            } else if (dbId.isNullOrBlank()) {
                isFirebaseReady = false
                firebaseInitError = "Resource firestore_database_id belum tersedia di APK ini."
                Log.e("MyRimutApp", "firestore_database_id kosong atau tidak ditemukan.")
            } else {
                // CloudRepository (Firestore/Auth) dibuat secara lazy agar App Check
                // selalu terpasang terlebih dahulu. Khusus Release, Play Integrity
                // dipasang di sini; pada Debug, inisialisasi menunggu MainActivity.onCreate().
                configureAppCheckForApplication(this)
                isFirebaseReady = true
                firebaseInitError = null
            }
        }.onFailure { err ->
            isFirebaseReady = false
            firebaseInitError = err.message ?: err.javaClass.simpleName
            Log.e("MyRimutApp", "Inisialisasi Firebase gagal", err)
        }

        runCatching {
            AdzanAlarmReceiver.ensureChannel(this)
        }.onFailure { err ->
            Log.w("MyRimutApp", "Gagal membuat channel notifikasi adzan saat startup", err)
        }
    }
}

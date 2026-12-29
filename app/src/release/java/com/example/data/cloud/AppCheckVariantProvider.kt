package com.example.data.cloud

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckHelper"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PLACEHOLDER_SITE_KEY = "recaptcha-site-key-pending-publish"

internal fun installVariantAppCheckProvider(context: Context, intent: Intent?) {
    val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
    if (resId == 0) {
        Log.w(TAG, "recaptcha_site_key string resource not found; skipping release App Check provider installation.")
        return
    }

    val siteKey = context.getString(resId).trim()
    if (siteKey.isBlank() || siteKey.equals(PLACEHOLDER_SITE_KEY, ignoreCase = true)) {
        Log.w(TAG, "recaptcha_site_key is empty or placeholder; skipping release App Check provider installation.")
        return
    }

    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
}

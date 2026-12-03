package com.example.ui.auth

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists whether the first-launch sign-up/welcome screen has already been
 * completed or dismissed, ensuring it is only shown automatically once.
 */
object OnboardingPrefs {
    private const val PREFS_NAME = "novacut_onboarding_prefs"
    private const val KEY_HAS_SEEN_SIGN_UP = "has_seen_signup_screen"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasSeenSignUp(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HAS_SEEN_SIGN_UP, false)

    fun markSignUpSeen(context: Context) {
        prefs(context).edit().putBoolean(KEY_HAS_SEEN_SIGN_UP, true).commit()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_HAS_SEEN_SIGN_UP).commit()
    }
}

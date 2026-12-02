package com.androidvrhost.runtime

import android.content.Context
import java.security.SecureRandom

/** Creates a stable, app-private pairing token for the phone-local runtime bridge. */
object RuntimeIpcCredentials {
    private const val PREFS = "androidvr_runtime_ipc"
    private const val TOKEN_KEY = "pairing_token"

    fun getOrCreate(context: Context): String {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        preferences.getString(TOKEN_KEY, null)?.takeIf { it.length == 64 }?.let { return it }

        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val token = bytes.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
        check(preferences.edit().putString(TOKEN_KEY, token).commit()) {
            "Unable to persist runtime IPC pairing token"
        }
        return token
    }
}

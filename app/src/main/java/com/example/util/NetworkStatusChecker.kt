package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Abstraction for checking active internet connectivity so cloud AI/TTS calls
 * can fail fast when offline (e.g., inside tunnels) and be easily mocked in unit tests.
 */
interface NetworkChecker {
    fun isOnline(): Boolean
}

class AndroidNetworkChecker(context: Context) : NetworkChecker {
    private val appContext = context.applicationContext

    override fun isOnline(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
    }
}

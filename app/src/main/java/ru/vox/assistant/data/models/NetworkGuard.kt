package ru.vox.assistant.data.models

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Wi-Fi / metered-network guard for model downloads.
 */
interface NetworkGuard {
    /** True when the active network is considered metered (typically mobile data). */
    fun isActiveNetworkMetered(): Boolean
}

class ConnectivityNetworkGuard(
    context: Context,
) : NetworkGuard {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    override fun isActiveNetworkMetered(): Boolean {
        if (connectivityManager.isActiveNetworkMetered) return true
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        val cellularOnly = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return cellularOnly
    }
}

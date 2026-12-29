package com.codeframe78.twentyfourseven.player.playback

import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal fun ConnectivityManager.hasValidatedDefaultNetwork(): Boolean = activeNetwork
    ?.let(::getNetworkCapabilities)
    ?.hasValidatedInternet()
    ?: false

internal fun NetworkCapabilities.hasValidatedInternet(): Boolean =
    hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

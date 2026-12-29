package com.codeframe78.twentyfourseven.player.ui

import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus

/** Shown in place of a sign-in prompt while a saved sign-in is still being checked with the station. */
internal const val CHECKING_SIGN_IN = "Checking sign-in…"

internal val AuthState?.isCheckingSignIn: Boolean get() = this?.status == AuthStatus.Restoring

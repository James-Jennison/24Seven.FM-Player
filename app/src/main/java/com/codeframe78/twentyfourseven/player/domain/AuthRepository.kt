package com.codeframe78.twentyfourseven.player.domain

import kotlinx.coroutines.flow.Flow

enum class AuthStatus { Unavailable, Restoring, LoadingChallenge, SignedOut, SigningIn, SignedIn, Expired, Error }

data class AuthState(
    val stationId: StationId,
    val status: AuthStatus = AuthStatus.Unavailable,
    val displayName: String? = null,
    val challengeImageUrl: String? = null,
    val antiSpamPrompt: String? = null,
    val errorMessage: String? = null,
)

interface AuthRepository {
    fun observeAuth(stationId: StationId): Flow<AuthState>

    suspend fun restoreSession(stationId: StationId)

    /** Asks the station whether it still honours a signed-in session; the state becomes Expired when it does not. */
    suspend fun verifySession(stationId: StationId) = Unit

    suspend fun refreshChallenge(stationId: StationId)

    /** Credentials are transient inputs and must never be persisted or logged. */
    suspend fun signIn(stationId: StationId, username: String, password: String, securityCode: String)

    suspend fun signOut(stationId: StationId)
}

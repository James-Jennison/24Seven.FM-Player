package com.codeframe78.twentyfourseven.player.data

import android.content.Context
import com.codeframe78.twentyfourseven.player.domain.AuthRepository
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.canonicalized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

class NetworkAuthRepository internal constructor(
    private val remote: AuthRemoteDataSource,
    private val resultParser: AuthLoginResultParser = AuthLoginResultParser(),
) : AuthRepository {
    private val states = ConcurrentHashMap<StationId, MutableStateFlow<AuthState>>()
    private val challenges = ConcurrentHashMap<StationId, LoginChallenge>()
    private val locks = ConcurrentHashMap<StationId, Mutex>()

    constructor() : this(StationAuthRemoteDataSource())
    constructor(context: Context) : this(
        StationAuthRemoteDataSource(sessionStore = AndroidKeystoreAuthSessionStore(context)),
    )

    override fun observeAuth(stationId: StationId): Flow<AuthState> {
        val canonical = stationId.canonicalized()
        return combine(
            state(canonical).asStateFlow(),
            remote.observeSessionValidity(canonical),
        ) { state, validity ->
            if (
                validity == ProtectedSessionValidity.Expired &&
                state.status in setOf(AuthStatus.Unavailable, AuthStatus.Restoring, AuthStatus.SignedIn)
            ) {
                AuthState(
                    stationId = canonical,
                    status = AuthStatus.Expired,
                    errorMessage = "Your saved station session expired. Sign in again.",
                )
            } else {
                state
            }
        }
    }

    override suspend fun restoreSession(stationId: StationId) {
        val canonical = stationId.canonicalized()
        lock(canonical).withLock {
            if (state(canonical).value.status != AuthStatus.Unavailable) return@withLock
            // Checking a saved session reads the station's home page, so the account must not look signed out.
            state(canonical).value = AuthState(canonical, AuthStatus.Restoring)
            try {
                state(canonical).value = when (val restored = remote.restoredSession(canonical)) {
                    RestoredAuthSession.None -> AuthState(canonical)
                    RestoredAuthSession.Expired -> AuthState(
                        stationId = canonical,
                        status = AuthStatus.Expired,
                        errorMessage = "Your saved station session expired. Sign in again.",
                    )
                    is RestoredAuthSession.SignedIn -> AuthState(
                        canonical,
                        AuthStatus.SignedIn,
                        displayName = restored.displayName,
                    )
                }
            } finally {
                // A check that failed or was cancelled can be tried again.
                if (state(canonical).value.status == AuthStatus.Restoring) state(canonical).value = AuthState(canonical)
            }
        }
    }

    override suspend fun verifySession(stationId: StationId) {
        val canonical = stationId.canonicalized()
        lock(canonical).withLock {
            if (state(canonical).value.status != AuthStatus.SignedIn) return@withLock
            // The check itself ends a session the station refuses; a station that cannot be reached says nothing.
            try {
                remote.restoredSession(canonical)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                Unit
            }
        }
    }

    override suspend fun refreshChallenge(stationId: StationId) {
        val canonical = stationId.canonicalized()
        lock(canonical).withLock {
            // A tap that waited behind a restore or sign-in must not replace a working session with the form.
            if (hasWorkingSession(canonical)) return@withLock
            loadChallenge(canonical, errorMessage = null)
        }
    }

    override suspend fun signIn(
        stationId: StationId,
        username: String,
        password: String,
        securityCode: String,
    ) {
        val canonical = stationId.canonicalized()
        // A repeated tap while the first sign-in is running carries cleared fields and is dropped.
        if (state(canonical).value.status == AuthStatus.SigningIn) return
        lock(canonical).withLock {
            if (hasWorkingSession(canonical)) return@withLock
            val challenge = challenges[canonical]
            val accountName = username.trim()
            if (accountName.isEmpty() || password.isBlank() || securityCode.isBlank() || challenge == null) {
                loadChallenge(canonical, "Enter your username, password, and anti-spam answer.")
                return@withLock
            }
            state(canonical).value = AuthState(canonical, AuthStatus.SigningIn)
            runCatching {
                val page = remote.signIn(canonical, challenge, accountName, password, securityCode)
                val action = URI(challenge.actionUrl)
                val origin = "${action.scheme}://${action.authority}/"
                resultParser.parseSignedInDisplayName(page.html, origin, accountName)
            }.onSuccess { displayName ->
                remote.persistSession(canonical, displayName)
                challenges.remove(canonical)
                state(canonical).value = AuthState(canonical, AuthStatus.SignedIn, displayName = displayName)
            }.onFailure {
                // The station may have accepted a sign-in the Player did not confirm. Its cookies would hide the
                // login form from the next challenge request, so they are dropped first.
                remote.discardUnconfirmedSession(canonical)
                loadChallenge(canonical, "Sign in failed. Check your details and the new anti-spam check.")
            }
        }
    }

    override suspend fun signOut(stationId: StationId) {
        val canonical = stationId.canonicalized()
        lock(canonical).withLock {
            runCatching { remote.signOut(canonical) }
            challenges.remove(canonical)
            loadChallenge(canonical, errorMessage = null)
        }
    }

    private suspend fun hasWorkingSession(stationId: StationId): Boolean =
        state(stationId).value.status == AuthStatus.SignedIn &&
            remote.observeSessionValidity(stationId).first() != ProtectedSessionValidity.Expired

    private suspend fun loadChallenge(stationId: StationId, errorMessage: String?) {
        state(stationId).value = AuthState(stationId, AuthStatus.LoadingChallenge)
        runCatching { remote.fetchChallenge(stationId) }
            .onSuccess { challenge ->
                challenges[stationId] = challenge
                state(stationId).value = AuthState(
                    stationId,
                    if (errorMessage == null) AuthStatus.SignedOut else AuthStatus.Error,
                    challengeImageUrl = (challenge as? LoginChallenge.Image)?.imageUrl,
                    antiSpamPrompt = (challenge as? LoginChallenge.Text)?.prompt,
                    errorMessage = errorMessage,
                )
            }
            .onFailure {
                challenges.remove(stationId)
                state(stationId).value = AuthState(
                    stationId,
                    AuthStatus.Error,
                    errorMessage = "The station login could not be loaded.",
                )
            }
    }

    private fun state(stationId: StationId) = states.getOrPut(stationId) {
        MutableStateFlow(AuthState(stationId))
    }

    private fun lock(stationId: StationId) = locks.getOrPut(stationId, ::Mutex)
}

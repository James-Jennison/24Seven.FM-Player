package com.codeframe78.twentyfourseven.player.playback

import android.os.Bundle

/** Tells the Player's own controller what the service is doing about a dropped stream. */
internal object RecoverySessionContract {
    private const val KEY_PHASE = "com.codeframe78.twentyfourseven.player.recovery.PHASE"

    fun write(extras: Bundle, phase: RecoveryPhase) = extras.putString(KEY_PHASE, phase.name)

    fun phase(extras: Bundle): RecoveryPhase = extras.getString(KEY_PHASE)
        ?.let { name -> RecoveryPhase.entries.firstOrNull { it.name == name } }
        ?: RecoveryPhase.None
}

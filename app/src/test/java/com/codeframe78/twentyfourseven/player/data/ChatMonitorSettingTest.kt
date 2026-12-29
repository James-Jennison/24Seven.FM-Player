package com.codeframe78.twentyfourseven.player.data

import android.content.SharedPreferences
import com.codeframe78.twentyfourseven.player.domain.StationId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatMonitorSettingTest {
    private val stored = mutableMapOf<String, Any?>(
        "chat_mention_stations" to setOf("sst"),
        "foreground_monitor_station" to "sst",
    )

    @Test
    fun `the monitor setting turns off when no monitor is running`() = runTest {
        val controller = FakeController(running = false)
        val repository = repository(controller)

        repository.reconcileForegroundChatMonitor()

        assertNull(repository.observeSettings().first().foregroundMonitorStationId)
        assertNull(stored["foreground_monitor_station"])
        assertEquals(setOf(StationId("sst")), repository.observeSettings().first().chatMentionStationIds)
        assertEquals(0, controller.starts)
    }

    @Test
    fun `the monitor setting is kept while the monitor runs, and by reading it alone`() = runTest {
        val running = repository(FakeController(running = true))
        running.reconcileForegroundChatMonitor()
        assertEquals(StationId("sst"), running.observeSettings().first().foregroundMonitorStationId)

        // A restart by the system reads the stored station before it is running.
        val restarting = repository(FakeController(running = false))
        assertEquals(StationId("sst"), restarting.observeSettings().first().foregroundMonitorStationId)
    }

    private fun repository(controller: ForegroundChatMonitorController) =
        AndroidCommunityNotificationRepository(FakePreferences(stored), ChatMentionNotifier { }, controller)

    private class FakeController(private val running: Boolean) : ForegroundChatMonitorController {
        var starts = 0

        override fun start(stationId: StationId): Boolean {
            starts++
            return true
        }

        override fun stop(stationId: StationId) = Unit

        override fun isRunning(): Boolean = running
    }

    private class FakePreferences(private val values: MutableMap<String, Any?>) : SharedPreferences {
        override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as Set<String>?)?.toMutableSet() ?: defValues

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = apply { values[key] = value }
            override fun putStringSet(key: String, set: MutableSet<String>?) = apply { values[key] = set }
            override fun remove(key: String) = apply { values.remove(key) }
            override fun apply() = Unit
            override fun commit() = true
            override fun clear() = apply { values.clear() }
            override fun putInt(key: String, value: Int) = apply { values[key] = value }
            override fun putLong(key: String, value: Long) = apply { values[key] = value }
            override fun putFloat(key: String, value: Float) = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
        }

        override fun getAll(): MutableMap<String, *> = values
        override fun getInt(key: String, defValue: Int) = defValue
        override fun getLong(key: String, defValue: Long) = defValue
        override fun getFloat(key: String, defValue: Float) = defValue
        override fun getBoolean(key: String, defValue: Boolean) = defValue
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener,
        ) = Unit
    }
}

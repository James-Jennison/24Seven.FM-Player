package com.codeframe78.twentyfourseven.player.data

import android.content.SharedPreferences
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStop
import com.codeframe78.twentyfourseven.player.domain.ForegroundMonitorStopReason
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
    fun `a monitor ended by a restart is started again and the setting stays on`() = runTest {
        val controller = FakeController(running = false)
        val repository = repository(controller)

        repository.reconcileForegroundChatMonitor()

        assertEquals(StationId("sst"), repository.observeSettings().first().foregroundMonitorStationId)
        assertEquals(1, controller.starts)
    }

    @Test
    fun `a refused start keeps the setting for the next chance`() = runTest {
        val repository = repository(FakeController(running = false, startSucceeds = false))

        repository.reconcileForegroundChatMonitor()

        assertEquals(StationId("sst"), repository.observeSettings().first().foregroundMonitorStationId)
    }

    @Test
    fun `blocked notifications turn the monitor off and say why`() = runTest {
        val controller = FakeController(running = false)
        val repository = repository(controller, blocked = true)

        repository.reconcileForegroundChatMonitor()

        val settings = repository.observeSettings().first()
        assertNull(settings.foregroundMonitorStationId)
        assertEquals(
            ForegroundMonitorStop(ForegroundMonitorStopReason.NotificationsBlocked, StationId("sst")),
            settings.monitorStop,
        )
        assertEquals(0, controller.starts)
        // The reason survives a restart and goes when the monitor is turned on again.
        val restored = repository(FakeController(running = false))
        assertEquals(settings.monitorStop, restored.observeSettings().first().monitorStop)
        restored.setForegroundChatMonitorEnabled(StationId("sst"), true)
        assertNull(restored.observeSettings().first().monitorStop)
    }

    @Test
    fun `a monitored station that left the app turns the monitor off and says why`() = runTest {
        stored["foreground_monitor_station"] = "gone"

        val settings = repository(FakeController(running = false)).observeSettings().first()

        assertNull(settings.foregroundMonitorStationId)
        assertEquals(ForegroundMonitorStopReason.StationUnavailable, settings.monitorStop?.reason)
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

    private fun repository(controller: ForegroundChatMonitorController, blocked: Boolean = false) =
        AndroidCommunityNotificationRepository(FakePreferences(stored), ChatMentionNotifier { }, controller) { blocked }

    private class FakeController(private val running: Boolean, private val startSucceeds: Boolean = true) : ForegroundChatMonitorController {
        var starts = 0

        override fun start(stationId: StationId): Boolean {
            starts++
            return startSucceeds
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

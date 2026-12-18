package com.bodytempgauge.app

import android.app.Application
import android.content.Context
import com.bodytempgauge.common.ble.BleEngine
import com.bodytempgauge.common.data.HistoryStore
import com.bodytempgauge.common.data.ReadingRepository
import com.bodytempgauge.common.data.SettingsRepository
import com.bodytempgauge.common.sync.SettingsSync
import com.bodytempgauge.app.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(context)
    val readings = ReadingRepository(HistoryStore(context), scope)
    val bleEngine = BleEngine(context, readings)

    /** Mirrors settings changes to/from the paired Wear OS watch over the Data Layer. */
    val settingsSync = SettingsSync(context, settings)

    init {
        scope.launch {
            settings.flow.collect { readings.selectedMac = it.selectedMac }
        }
        settingsSync.start()
    }
}

class BodyTempGaugeApp : Application(), com.bodytempgauge.common.sync.SettingsSyncProvider {

    lateinit var container: AppContainer
        private set

    override val settingsSync: SettingsSync
        get() = container.settingsSync

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
    }

    companion object {
        fun container(context: Context): AppContainer =
            (context.applicationContext as BodyTempGaugeApp).container
    }
}

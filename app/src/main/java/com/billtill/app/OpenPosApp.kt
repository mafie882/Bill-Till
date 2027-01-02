package com.billtill.app

import android.app.Application
import android.content.res.Configuration
import com.billtill.app.data.AppDatabase
import com.billtill.app.data.BackupManager
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.i18n.Lang
import com.billtill.app.util.Money
import com.billtill.app.util.ShareCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Simple hand-rolled DI container — no account/session state of any kind.
 */
class BillTillApp : Application() {
    lateinit var repository: PosRepository
        private set
    lateinit var backupManager: BackupManager
        private set

    /** For work that must finish even if the screen that started it is left or turned (printing, taking a catalog). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        Lang.init(this) // first: anything below may need text
        val db = AppDatabase.getInstance(this)
        repository = PosRepository(db)
        repository.invoicePrefix = { ShopIdentity.invoicePrefix(this) }
        backupManager = BackupManager(repository)
        // Products saved before codes were automatic get theirs. Not on an outlet:
        // its numbers come with the main shop's catalog, and a code made up here
        // would stop a blank product being matched to it by name.
        if (ShopIdentity.mode(this) != ShopMode.OUTLET) {
            appScope.launch { runCatching { repository.fillMissingCodes() } }
        }
        // Files shared out of the app earlier hold customers and staff PINs: don't keep them.
        Thread { runCatching { ShareCache.sweep(cacheDir, System.currentTimeMillis()) } }.start()
        // Currency symbol is a persisted setting, not just an in-memory
        // default — load it once here so it doesn't reset to "$" every launch.
        Money.symbol = SettingsPrefs.currencySymbol(this)
        // Same idea for the chosen theme — in-memory by default, loaded
        // from the persisted setting here so it survives app restarts.
        SettingsPrefs.loadTheme(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Lang.refresh() // the phone's language may have changed
    }
}

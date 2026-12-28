package com.billtill.app.ui.outlets

import androidx.annotation.StringRes
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.outlets.StockSync
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.OutletDue
import com.billtill.app.data.outlets.OutletStockLine
import com.billtill.app.data.outlets.OutletStore
import com.billtill.app.data.outlets.ShopFigures
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.util.DateFmt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The periods the Outlets screen can show. Days are counted back from today. */
enum class OutletPeriod(@StringRes private val labelRes: Int, val fromDaysAgo: Int, val toDaysAgo: Int) {
    TODAY(R.string.range_today, 0, 0),
    YESTERDAY(R.string.yesterday_chip, 1, 1),
    WEEK(R.string.range_7, 6, 0),
    MONTH(R.string.range_30, 29, 0);

    val label: String get() = str(labelRes)
}

/** One outlet as the screen shows it. */
class OutletView(
    val code: String,
    val name: String,
    val figures: ShopFigures,
    /** Days in the period this outlet sent a file for, and how many days the period has. */
    val daysReceived: Int,
    val periodDays: Int,
    /** Days in the period with no file (yyyy-MM-dd), oldest first. */
    val missingDays: List<String>,
    /** When the newest file was made (its stock and dues are as of then), or null if none. */
    val latestExportedAt: Long?,
    val dues: List<OutletDue>,
    val stock: List<OutletStockLine>
)

class OutletsViewModel(
    private val repository: PosRepository,
    private val appContext: Context
) : ViewModel() {

    var period by mutableStateOf(OutletPeriod.TODAY)
        private set
    var thisShop by mutableStateOf<ShopFigures?>(null)
        private set
    var allShops by mutableStateOf<ShopFigures?>(null)
        private set
    var outlets by mutableStateOf<List<OutletView>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var importing by mutableStateOf(false)
        private set
    /** Why the figures could not be worked out, or null. */
    var loadError by mutableStateOf<String?>(null)
        private set
    /** One line per file from the last import: what happened to it. */
    var importLines by mutableStateOf<List<String>>(emptyList())
        private set

    init {
        load()
    }

    fun selectPeriod(newPeriod: OutletPeriod) {
        period = newPeriod
        load()
    }

    /**
     * Stores the day files, then (on the main shop, once stock is shared) adds
     * what they say to the stock counts. [canAdjustStock] follows the signed-in
     * account: changing counts needs the same permission as correcting one.
     */
    fun importFiles(uris: List<Uri>, canAdjustStock: Boolean) {
        viewModelScope.launch {
            importing = true
            val ownCode = ShopIdentity.code(appContext)
            val lines = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    val label = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: str(R.string.a_file)
                    try {
                        val input = appContext.contentResolver.openInputStream(uri)
                        if (input == null) {
                            str(R.string.couldnt_open, label)
                        } else {
                            input.use { OutletStore.importFrom(appContext, label, it, ownCode).message }
                        }
                    } catch (e: Exception) {
                        str(R.string.couldnt_read, label)
                    }
                }
            }
            importLines = lines + stockLines(canAdjustStock)
            importing = false
            load()
        }
    }

    /** The extra line about the shared stock after an import, if stock is shared with the outlets. */
    private suspend fun stockLines(canAdjustStock: Boolean): List<String> {
        if (ShopIdentity.mode(appContext) != ShopMode.MAIN) return emptyList()
        val from = SettingsPrefs.stockShareFrom(appContext) ?: return emptyList()
        if (!canAdjustStock) return listOf(str(R.string.stock_not_applied))
        return try {
            val result = StockSync.applyStored(appContext, repository, from)
            if (result.changed == 0 && result.unlinked == 0) {
                emptyList()
            } else {
                listOf(str(R.string.stock_applied, result.changed, result.unlinked))
            }
        } catch (e: Exception) {
            listOf(str(R.string.stock_apply_failed, e.message ?: e.javaClass.simpleName))
        } catch (e: OutOfMemoryError) {
            listOf(str(R.string.stock_apply_failed, e.javaClass.simpleName))
        }
    }

    /** Counts loads, so a slow one that was overtaken by a newer choice can't overwrite it. */
    private var latestLoad = 0

    private fun load() {
        val thisLoad = ++latestLoad
        viewModelScope.launch {
            loading = true
            val chosen = period
            val from = DateFmt.daysAgo(chosen.fromDaysAgo)
            val to = DateFmt.daysAgo(chosen.toDaysAgo) + DAY_MILLIS - 1
            try {
                val own = ShopFigures.forThisShop(repository, from, to)
                val others = withContext(Dispatchers.IO) { loadOutlets(chosen) }
                if (thisLoad != latestLoad) return@launch
                thisShop = own
                outlets = others
                allShops = ShopFigures.sum(listOf(own) + others.map { it.figures })
                loadError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (thisLoad != latestLoad) return@launch
                // Old figures under a newly chosen period would mislead.
                thisShop = null
                outlets = emptyList()
                allShops = null
                loadError = str(R.string.outlets_load_failed, e.message ?: e.javaClass.simpleName)
            } catch (e: OutOfMemoryError) {
                if (thisLoad != latestLoad) return@launch
                thisShop = null
                outlets = emptyList()
                allShops = null
                loadError = str(R.string.outlets_load_failed, e.javaClass.simpleName)
            }
            loading = false
        }
    }

    private fun loadOutlets(chosen: OutletPeriod): List<OutletView> {
        // Noon of each day, so the day string can't slip over midnight.
        val periodDays = (chosen.fromDaysAgo downTo chosen.toDaysAgo)
            .map { OutletDays.dayString(DateFmt.daysAgo(it) + DAY_MILLIS / 2) }
        return OutletStore.shops(appContext).map { code ->
            val have = OutletStore.days(appContext, code).toSet()
            val inPeriod = periodDays.filter { it in have }
            // Dues and stock are "as of now", so they come from the newest file, whatever day it covers.
            val latest = have.maxOrNull()?.let { OutletStore.load(appContext, code, it) }
            val dues = latest?.dues.orEmpty()
            OutletView(
                code = code,
                name = latest?.shopName.orEmpty().ifBlank { code },
                figures = ShopFigures.fromDayFilesOneByOne(
                    inPeriod.asSequence().mapNotNull { OutletStore.load(appContext, code, it) },
                    dues.sumOf { it.dueAmount ?: 0.0 }, dues.size
                ),
                daysReceived = inPeriod.size,
                periodDays = periodDays.size,
                missingDays = periodDays.filter { it !in have },
                latestExportedAt = latest?.exportedAt,
                dues = dues,
                stock = latest?.stock.orEmpty()
            )
        }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

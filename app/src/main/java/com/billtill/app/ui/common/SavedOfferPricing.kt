package com.billtill.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.billtill.app.data.HeldLineDto
import com.billtill.app.data.SavedOffers
import com.billtill.app.data.SettingsPrefs

/** Prices saved lines and their manual discount with the offers running now. */
@Composable
fun rememberSavedOfferPricing(): (List<HeldLineDto>, Double) -> SavedOffers.Priced {
    val repository = billTillApp().repository
    val enabled = SettingsPrefs.offersEnabled(LocalContext.current)
    val offers by remember { repository.observeOffers() }.collectAsState(initial = emptyList())
    val products by remember { repository.observeAllProducts() }.collectAsState(initial = emptyList())
    return remember(enabled, offers, products) {
        val byId = products.associateBy { it.id }
        val running = if (enabled) offers else emptyList()
        val now = System.currentTimeMillis()
        val pricing: (List<HeldLineDto>, Double) -> SavedOffers.Priced = { lines, discount ->
            SavedOffers.price(lines, discount, byId, running, now)
        }
        pricing
    }
}

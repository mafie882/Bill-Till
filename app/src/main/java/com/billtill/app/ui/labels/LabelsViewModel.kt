package com.billtill.app.ui.labels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.LabelCode
import com.billtill.app.data.LabelRules
import com.billtill.app.data.entity.Product
import com.billtill.app.data.repository.PosRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where the labels are going. */
enum class LabelTarget { THERMAL, PAGES }

/** Holds what has been picked, so turning the phone doesn't lose it. */
class LabelsViewModel(private val repository: PosRepository) : ViewModel() {

    val products: StateFlow<List<Product>> = repository.observeAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var type by mutableStateOf(LabelCode.BARCODE)
    var showName by mutableStateOf(true)
    var showPrice by mutableStateOf(true)
    var searchQuery by mutableStateOf("")

    /** Labels wanted, by product id; a product not in here gets none. */
    val copies = mutableStateMapOf<Long, Int>()

    /** Set once the print can go ahead; the screen carries it out and clears it. */
    var ready by mutableStateOf<LabelTarget?>(null)

    fun setCopies(productId: Long, count: Int) {
        if (count <= 0) copies.remove(productId)
        else copies[productId] = count.coerceAtMost(LabelRules.MAX_LABELS)
    }

    /** One label for each of [productIds] that has none. False if the limit left some out. */
    fun selectAll(productIds: List<Long>): Boolean {
        val wanted = productIds.count { (copies[it] ?: 0) == 0 }
        val added = LabelRules.toSelect(productIds, copies)
        added.forEach { copies[it] = 1 }
        return added.size == wanted
    }

    /** Saves a barcode to each of [productIds] that lacks one, then lets the print go ahead. */
    fun assignThenPrint(productIds: List<Long>, target: LabelTarget) {
        viewModelScope.launch {
            repository.assignBarcodes(productIds)
            ready = target
        }
    }
}

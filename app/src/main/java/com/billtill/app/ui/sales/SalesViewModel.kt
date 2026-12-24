package com.billtill.app.ui.sales

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.entity.Customer
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.repository.PosRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SalesViewModel(private val repository: PosRepository) : ViewModel() {
    val sales: StateFlow<List<Sale>> = repository.observeSales()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Saved customers, so bills can be searched by the customer's phone number too. */
    val customers: StateFlow<List<Customer>> = repository.observeCustomers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun getSale(id: Long): Sale? = repository.getSale(id)
    suspend fun getItems(saleId: Long): List<SaleItem> = repository.getSaleItems(saleId)

    /** Payments received later against this (due) sale, oldest first. */
    suspend fun getDuePayments(saleId: Long): List<DuePayment> = repository.duePaymentsForSale(saleId)

    /** Returns made on this bill, oldest first, each with what came back. */
    suspend fun getReturns(saleId: Long): List<Pair<Refund, List<RefundItem>>> =
        repository.refundsForSale(saleId).sortedBy { it.createdAt }.map { it to repository.refundItems(it.id) }

    suspend fun getReturnedQuantities(items: List<SaleItem>): Map<Long, Double> =
        repository.returnedQuantities(items)

    /** The extra charges earlier returns on this bill recorded as given back. */
    suspend fun getChargesRecorded(saleId: Long): Double = repository.chargesRecorded(saleId)

    /** True for a product whose stock is counted, so a return can put it back. */
    suspend fun tracksStock(productId: Long): Boolean = repository.getProduct(productId)?.trackStock == true

    suspend fun voidBlocker(sale: Sale): PosRepository.VoidResult? = repository.voidBlocker(sale)

    fun voidSale(saleId: Long, reason: String, voidedBy: String?, onDone: (PosRepository.VoidResult) -> Unit) {
        viewModelScope.launch {
            onDone(repository.voidSale(saleId, reason, voidedBy))
        }
    }

    fun markLeftInShop(saleId: Long, onDone: () -> Unit) {
        viewModelScope.launch { repository.markLeftInShop(saleId); onDone() }
    }

    fun unmarkLeftInShop(saleId: Long, onDone: () -> Unit) {
        viewModelScope.launch { repository.unmarkLeftInShop(saleId); onDone() }
    }

    fun confirmPickup(saleId: Long, by: String?, note: String, onDone: () -> Unit) {
        viewModelScope.launch { repository.confirmPickup(saleId, by, note); onDone() }
    }

    fun undoPickup(saleId: Long, onDone: () -> Unit) {
        viewModelScope.launch { repository.undoPickup(saleId); onDone() }
    }

    /** Saves a return with no new purchase. [onDone] gets false if it no longer fitted the bill. */
    fun processReturn(
        request: ReturnRequest,
        refundMethod: String?,
        bankName: String?,
        staffName: String?,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            onDone(repository.processReturn(request, refundMethod, bankName, staffName))
        }
    }
}

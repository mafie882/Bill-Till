package com.billtill.app.ui.offers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.entity.Category
import com.billtill.app.data.entity.Offer
import com.billtill.app.data.entity.Product
import com.billtill.app.data.repository.PosRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OffersViewModel(private val repository: PosRepository) : ViewModel() {
    val offers: StateFlow<List<Offer>> = repository.observeOffers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val products: StateFlow<List<Product>> = repository.observeAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val categories: StateFlow<List<Category>> = repository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(offer: Offer) {
        viewModelScope.launch { repository.saveOffer(offer) }
    }

    fun delete(offer: Offer) {
        viewModelScope.launch { repository.deleteOffer(offer) }
    }
}

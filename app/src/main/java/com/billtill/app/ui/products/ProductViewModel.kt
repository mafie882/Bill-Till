package com.billtill.app.ui.products

import com.billtill.app.util.latinDigits
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.entity.Category
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.StockMovement
import com.billtill.app.data.repository.PosRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProductViewModel(private val repository: PosRepository) : ViewModel() {

    val products: StateFlow<List<Product>> = repository.observeAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<Category>> = repository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStock: StateFlow<List<Product>> = repository.observeLowStock()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var searchQuery by mutableStateOf("")
    var selectedCategoryId by mutableStateOf<Long?>(null)

    fun filtered(products: List<Product>): List<Product> {
        val query = searchQuery.latinDigits()
        return products.filter { p ->
            p.isActive &&
                (selectedCategoryId == null || p.categoryId == selectedCategoryId) &&
                (query.isBlank() ||
                    p.name.latinDigits().contains(query, ignoreCase = true) ||
                    (p.sku?.latinDigits()?.contains(query, ignoreCase = true) == true) ||
                    (p.barcode?.latinDigits()?.contains(query, ignoreCase = true) == true))
        }
    }

    suspend fun getProduct(id: Long): Product? = repository.getProduct(id)
    suspend fun getProductByBarcode(barcode: String): Product? = repository.getProductByBarcode(barcode)

    /**
     * Saves [product], or tells [onProblem] why it wasn't saved. [checkBarcode]
     * is for a new or changed barcode: it must not belong to another product.
     */
    fun saveProduct(
        product: Product,
        newStock: Double?,
        checkBarcode: Boolean,
        onProblem: (String) -> Unit,
        onDone: (Long) -> Unit
    ) {
        viewModelScope.launch {
            val id = try {
                val barcode = product.barcode
                val other = if (checkBarcode && barcode != null) {
                    repository.otherProductWithBarcode(barcode, product.id)
                } else null
                if (other != null) {
                    onProblem(str(R.string.barcode_taken, other.name))
                    return@launch
                }
                repository.saveProduct(product, newStock)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onProblem(str(R.string.product_save_failed))
                return@launch
            }
            onDone(id)
        }
    }

    /** Stars or un-stars [product]; the Sell screen re-sorts by itself when the list updates. */
    fun setFavorite(product: Product, favorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(product.id, favorite) }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch { repository.deleteProduct(product) }
    }

    /** Makes [copies] copies of [source]; [onDone] receives the new products' ids. */
    fun duplicateProduct(
        source: Product,
        copies: Int,
        copyStock: Boolean,
        copyImage: (String?) -> String?,
        onDone: (List<Long>) -> Unit
    ) {
        viewModelScope.launch {
            onDone(repository.duplicateProduct(source, copies, copyStock, copyImage))
        }
    }

    fun restock(product: Product, qty: Double, note: String?) {
        viewModelScope.launch { repository.restock(product, qty, note) }
    }

    fun adjustStock(product: Product, newQty: Double, note: String?) {
        viewModelScope.launch { repository.adjustStock(product, newQty, note) }
    }

    /** The latest 200 stock movements (sales, returns, restocks, corrections), newest first. */
    val recentMovements: StateFlow<List<StockMovement>> = repository.observeRecentStockMovements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

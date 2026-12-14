package com.autoshop.ui.customer.viewmodel

import com.autoshop.model.Product
import com.autoshop.model.ProductCategory
import com.autoshop.repository.ProductError

data class ProductUiState(
    val products: List<Product> = emptyList(),
    val categories: List<ProductCategory> = emptyList(),
    val isLoadingProducts: Boolean = true,
    val isLoadingCategories: Boolean = true,
    val productError: ProductError? = null,
    val categoryError: ProductError? = null,
    val searchQuery: String = "",
    val selectedCategoryId: String? = null,
    val isMutating: Boolean = false,
    val isUploadingImage: Boolean = false,
    val uploadedImageUrl: String? = null,
    val actionError: ProductError? = null,
    val imageUploadError: ProductError? = null,
    val successMessage: String? = null,
    val saveCompleted: Boolean = false
)

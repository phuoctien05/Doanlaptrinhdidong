package com.autoshop.ui.customer.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autoshop.model.Product
import com.autoshop.model.ProductDraft
import com.autoshop.model.filterProducts
import com.autoshop.repository.CategoryFeedState
import com.autoshop.repository.ImageUploadResult
import com.autoshop.repository.ProductError
import com.autoshop.repository.ProductFeedState
import com.autoshop.repository.ProductImageRepository
import com.autoshop.repository.ProductOperationResult
import com.autoshop.repository.ProductRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ProductViewModel(
    private val productRepository: ProductRepository,
    private val imageRepository: ProductImageRepository,
    private val includeInactive: Boolean
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProductUiState())
    val uiState = _uiState.asStateFlow()

    private var productObservation: Job? = null
    private var categoryObservation: Job? = null

    init {
        observeData()
    }

    val visibleProducts: List<Product>
        get() = filterProducts(
            products = _uiState.value.products,
            searchQuery = _uiState.value.searchQuery,
            categoryId = _uiState.value.selectedCategoryId
        )

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(categoryId: String?) {
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
    }

    fun uploadImage(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUploadingImage = true,
                    actionError = null,
                    imageUploadError = null,
                    uploadedImageUrl = null
                )
            }
            when (val result = imageRepository.uploadImage(uri)) {
                is ImageUploadResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isUploadingImage = false,
                            imageUploadError = null,
                            uploadedImageUrl = result.imageUrl
                        )
                    }
                }
                is ImageUploadResult.Failure -> {
                    _uiState.update {
                        it.copy(isUploadingImage = false, imageUploadError = result.error)
                    }
                }
            }
        }
    }

    fun saveProduct(draft: ProductDraft) {
        val validationError = validateDraft(draft)
        if (validationError != null) {
            _uiState.update { it.copy(actionError = validationError) }
            return
        }
        if (_uiState.value.isMutating) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isMutating = true, actionError = null, successMessage = null)
            }
            when (val result = productRepository.saveProduct(draft)) {
                ProductOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isMutating = false,
                            saveCompleted = true,
                            successMessage = "Đã lưu sản phẩm."
                        )
                    }
                }
                is ProductOperationResult.Failure -> {
                    _uiState.update {
                        it.copy(isMutating = false, actionError = result.error)
                    }
                }
            }
        }
    }

    fun createCategory(name: String, description: String) {
        val normalizedName = name.trim()
        val categoryNames = _uiState.value.categories.map { it.name }
        val invalidName = normalizedName.isBlank() ||
            normalizedName.length > MAX_CATEGORY_NAME_LENGTH ||
            categoryNames.any { it.equals(normalizedName, ignoreCase = true) }
        if (invalidName) {
            _uiState.update { it.copy(actionError = ProductError.INVALID_CATEGORY_NAME) }
            return
        }
        if (_uiState.value.isMutating) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isMutating = true, actionError = null, successMessage = null)
            }
            when (val result = productRepository.createCategory(normalizedName, description)) {
                ProductOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isMutating = false,
                            successMessage = CATEGORY_CREATED_MESSAGE
                        )
                    }
                }
                is ProductOperationResult.Failure -> {
                    _uiState.update {
                        it.copy(isMutating = false, actionError = result.error)
                    }
                }
            }
        }
    }

    fun activateProduct(productId: String) {
        setProductActive(productId, isActive = true)
    }

    fun deactivateProduct(productId: String) {
        setProductActive(productId, isActive = false)
    }

    fun deleteProduct(productId: String) {
        if (_uiState.value.isMutating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isMutating = true, actionError = null, successMessage = null)
            }
            when (val result = productRepository.deleteProduct(productId)) {
                ProductOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isMutating = false,
                            successMessage = "Đã xóa sản phẩm."
                        )
                    }
                }
                is ProductOperationResult.Failure -> {
                    _uiState.update { it.copy(isMutating = false, actionError = result.error) }
                }
            }
        }
    }

    private fun setProductActive(productId: String, isActive: Boolean) {
        if (_uiState.value.isMutating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isMutating = true, actionError = null, successMessage = null)
            }
            val result = if (isActive) {
                productRepository.activateProduct(productId)
            } else {
                productRepository.deactivateProduct(productId)
            }
            when (result) {
                ProductOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isMutating = false,
                            successMessage = if (isActive) {
                                "Đã mở kinh doanh sản phẩm."
                            } else {
                                "Đã ngừng bán sản phẩm."
                            }
                        )
                    }
                }
                is ProductOperationResult.Failure -> {
                    _uiState.update {
                        it.copy(isMutating = false, actionError = result.error)
                    }
                }
            }
        }
    }

    fun retry() {
        observeData()
    }

    fun consumeSaveCompletion() {
        _uiState.update { it.copy(saveCompleted = false, uploadedImageUrl = null) }
    }

    fun clearFeedback() {
        _uiState.update {
            it.copy(
                actionError = null,
                imageUploadError = null,
                successMessage = null
            )
        }
    }

    fun clearImageUploadError() {
        _uiState.update { it.copy(imageUploadError = null) }
    }

    private fun observeData() {
        productObservation?.cancel()
        categoryObservation?.cancel()
        productObservation = viewModelScope.launch {
            productRepository.observeProducts(includeInactive).collect { state ->
                when (state) {
                    ProductFeedState.Loading ->
                        _uiState.update { it.copy(isLoadingProducts = true, productError = null) }
                    is ProductFeedState.Success ->
                        _uiState.update {
                            it.copy(
                                products = state.products,
                                isLoadingProducts = false,
                                productError = null
                            )
                        }
                    is ProductFeedState.Failure ->
                        _uiState.update {
                            it.copy(isLoadingProducts = false, productError = state.error)
                        }
                }
            }
        }
        categoryObservation = viewModelScope.launch {
            productRepository.observeCategories().collect { state ->
                when (state) {
                    CategoryFeedState.Loading ->
                        _uiState.update {
                            it.copy(isLoadingCategories = true, categoryError = null)
                        }
                    is CategoryFeedState.Success ->
                        _uiState.update {
                            it.copy(
                                categories = state.categories,
                                isLoadingCategories = false,
                                categoryError = null
                            )
                        }
                    is CategoryFeedState.Failure ->
                        _uiState.update {
                            it.copy(isLoadingCategories = false, categoryError = state.error)
                        }
                }
            }
        }
    }

    private fun validateDraft(draft: ProductDraft): ProductError? = when {
        draft.name.isBlank() -> ProductError.INVALID_NAME
        draft.price < 0 -> ProductError.INVALID_PRICE
        draft.originalPrice != null && draft.originalPrice <= draft.price ->
            ProductError.INVALID_PRICE
        draft.imageUrls.isEmpty() ||
            draft.imageUrls.size > MAX_PRODUCT_IMAGES ||
            draft.imageUrls.any { !it.startsWith("https://res.cloudinary.com/") } ->
            ProductError.IMAGE_REQUIRED
        draft.vehicleFitments.any {
            it.make.isBlank() ||
                it.model.isBlank() ||
                it.fromYear !in MIN_SUPPORTED_YEAR..MAX_SUPPORTED_YEAR ||
                it.toYear !in it.fromYear..MAX_SUPPORTED_YEAR
        } -> ProductError.INVALID_VEHICLE_FITMENT
        draft.stock < 0 -> ProductError.INVALID_STOCK
        _uiState.value.categories.isEmpty() -> ProductError.CATEGORIES_NOT_FOUND
        draft.categoryId.isBlank() -> ProductError.CATEGORY_REQUIRED
        draft.imageUrl.isBlank() -> ProductError.IMAGE_REQUIRED
        !draft.imageUrl.startsWith("https://res.cloudinary.com/") ->
            ProductError.INVALID_IMAGE_URL
        else -> null
    }

    private companion object {
        const val MAX_CATEGORY_NAME_LENGTH = 80
        const val CATEGORY_CREATED_MESSAGE = "Đã tạo danh mục."
        const val MAX_PRODUCT_IMAGES = 5
        const val MIN_SUPPORTED_YEAR = 1950
        const val MAX_SUPPORTED_YEAR = 2100
    }
}

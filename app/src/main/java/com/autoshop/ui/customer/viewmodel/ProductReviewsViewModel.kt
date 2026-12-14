package com.autoshop.ui.customer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autoshop.repository.ProductReviewFeedState
import com.autoshop.repository.ProductReviewMutationResult
import com.autoshop.repository.ProductReviewRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ProductReviewsViewModel(
    private val repository: ProductReviewRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProductReviewsUiState())
    val uiState = _uiState.asStateFlow()
    private var productObservation: Job? = null
    private var orderObservation: Job? = null
    private var observedProductId: String? = null
    private var observedOrderId: String? = null

    fun observeProductReviews(productId: String) {
        if (observedProductId == productId && productObservation?.isActive == true) return
        observedProductId = productId
        productObservation?.cancel()
        _uiState.update { it.copy(productReviews = ProductReviewFeedState.Loading) }
        productObservation = viewModelScope.launch {
            repository.observeProductReviews(productId).collect { feed ->
                _uiState.update { it.copy(productReviews = feed) }
            }
        }
    }

    fun observeOrderReviews(orderId: String) {
        if (observedOrderId == orderId && orderObservation?.isActive == true) return
        observedOrderId = orderId
        orderObservation?.cancel()
        _uiState.update { it.copy(orderReviews = ProductReviewFeedState.Loading) }
        orderObservation = viewModelScope.launch {
            repository.observeOrderReviews(orderId).collect { feed ->
                _uiState.update { it.copy(orderReviews = feed) }
            }
        }
    }

    fun retryProductReviews(productId: String) {
        productObservation?.cancel()
        observedProductId = null
        observeProductReviews(productId)
    }

    fun retryOrderReviews(orderId: String) {
        orderObservation?.cancel()
        observedOrderId = null
        observeOrderReviews(orderId)
    }

    fun saveReview(orderId: String, productId: String, rating: Int, comment: String) {
        val reviewKey = "$orderId:$productId"
        if (_uiState.value.savingReviewKey != null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    savingReviewKey = reviewKey,
                    savedReviewKey = null,
                    failedReviewKey = null,
                    mutationError = null
                )
            }
            when (val result = repository.saveReview(orderId, productId, rating, comment)) {
                ProductReviewMutationResult.Success -> _uiState.update {
                    it.copy(
                        savingReviewKey = null,
                        savedReviewKey = reviewKey,
                        failedReviewKey = null
                    )
                }
                is ProductReviewMutationResult.Failure -> _uiState.update {
                    it.copy(
                        savingReviewKey = null,
                        failedReviewKey = reviewKey,
                        mutationError = result.error
                    )
                }
            }
        }
    }
}

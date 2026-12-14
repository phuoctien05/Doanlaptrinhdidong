package com.autoshop.repository

import com.autoshop.model.ProductReview
import kotlinx.coroutines.flow.Flow

interface ProductReviewRepository {
    fun observeProductReviews(productId: String): Flow<ProductReviewFeedState>

    fun observeOrderReviews(orderId: String): Flow<ProductReviewFeedState>

    suspend fun saveReview(
        orderId: String,
        productId: String,
        rating: Int,
        comment: String
    ): ProductReviewMutationResult
}

sealed interface ProductReviewFeedState {
    data object Loading : ProductReviewFeedState
    data class Success(val reviews: List<ProductReview>) : ProductReviewFeedState
    data class Failure(val error: ProductReviewReadError) : ProductReviewFeedState
}

enum class ProductReviewReadError {
    PERMISSION_DENIED,
    NETWORK,
    INVALID_DATA,
    UNKNOWN
}

enum class ProductReviewError {
    AUTH_REQUIRED,
    PERMISSION_DENIED,
    INVALID_REVIEW,
    ORDER_NOT_ELIGIBLE,
    NETWORK,
    UNKNOWN
}

sealed interface ProductReviewMutationResult {
    data object Success : ProductReviewMutationResult
    data class Failure(val error: ProductReviewError) : ProductReviewMutationResult
}

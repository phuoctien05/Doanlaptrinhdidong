package com.autoshop.ui.customer.viewmodel

import com.autoshop.repository.ProductReviewError
import com.autoshop.repository.ProductReviewFeedState

data class ProductReviewsUiState(
    val productReviews: ProductReviewFeedState = ProductReviewFeedState.Loading,
    val orderReviews: ProductReviewFeedState = ProductReviewFeedState.Loading,
    val savingReviewKey: String? = null,
    val savedReviewKey: String? = null,
    val failedReviewKey: String? = null,
    val mutationError: ProductReviewError? = null
)

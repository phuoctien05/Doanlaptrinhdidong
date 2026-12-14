package com.autoshop.model

data class ProductReview(
    val id: String,
    val productId: String,
    val orderId: String,
    val userId: String,
    val customerName: String,
    val rating: Int,
    val comment: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

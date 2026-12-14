package com.autoshop.data.repository

import com.autoshop.model.ProductReview
import com.autoshop.repository.ProductReviewError
import com.autoshop.repository.ProductReviewFeedState
import com.autoshop.repository.ProductReviewMutationResult
import com.autoshop.repository.ProductReviewReadError
import com.autoshop.repository.ProductReviewRepository
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirebaseProductReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : ProductReviewRepository {
    override fun observeProductReviews(productId: String): Flow<ProductReviewFeedState> =
        observeReviews(
            firestore.collection(REVIEWS_COLLECTION).whereEqualTo("productId", productId)
        )

    override fun observeOrderReviews(orderId: String): Flow<ProductReviewFeedState> =
        observeReviews(
            firestore.collection(REVIEWS_COLLECTION).whereEqualTo("orderId", orderId)
        )

    override suspend fun saveReview(
        orderId: String,
        productId: String,
        rating: Int,
        comment: String
    ): ProductReviewMutationResult {
        val userId = auth.currentUser?.uid
            ?: return ProductReviewMutationResult.Failure(ProductReviewError.AUTH_REQUIRED)
        val normalizedComment = comment.trim()
        if (
            orderId.isBlank() ||
            productId.isBlank() ||
            rating !in MIN_RATING..MAX_RATING ||
            normalizedComment.isEmpty() ||
            normalizedComment.length > MAX_COMMENT_LENGTH
        ) {
            return ProductReviewMutationResult.Failure(ProductReviewError.INVALID_REVIEW)
        }

        val orderReference = firestore.collection(ORDERS_COLLECTION).document(orderId)
        val userReference = firestore.collection(USERS_COLLECTION).document(userId)
        val reviewReference = firestore.collection(REVIEWS_COLLECTION)
            .document(reviewDocumentId(orderId, productId))
        return try {
            when (
                val outcome = firestore.runTransaction<SaveReviewOutcome> { transaction ->
                    val order = transaction.get(orderReference)
                    val user = transaction.get(userReference)
                    val existingReview = transaction.get(reviewReference)
                    val stockUpdates = order.get("stockUpdates") as? Map<*, *>
                    val purchasedQuantity =
                        (stockUpdates?.get(productId) as? Number)?.toLong() ?: 0L
                    if (
                        !order.exists() ||
                        order.getString("userId") != userId ||
                        order.getString("status") != DELIVERED_STATUS ||
                        purchasedQuantity <= 0L
                    ) {
                        return@runTransaction SaveReviewOutcome.Failure(
                            ProductReviewError.ORDER_NOT_ELIGIBLE
                        )
                    }
                    if (!user.exists() || user.getString("role") != CUSTOMER_ROLE) {
                        return@runTransaction SaveReviewOutcome.Failure(
                            ProductReviewError.PERMISSION_DENIED
                        )
                    }
                    if (
                        existingReview.exists() &&
                        (
                            existingReview.getString("userId") != userId ||
                                existingReview.getString("orderId") != orderId ||
                                existingReview.getString("productId") != productId
                            )
                    ) {
                        return@runTransaction SaveReviewOutcome.Failure(
                            ProductReviewError.PERMISSION_DENIED
                        )
                    }

                    if (existingReview.exists()) {
                        transaction.update(
                            reviewReference,
                            mapOf(
                                "rating" to rating,
                                "comment" to normalizedComment,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        transaction.set(
                            reviewReference,
                            mapOf(
                                "productId" to productId,
                                "orderId" to orderId,
                                "userId" to userId,
                                "customerName" to user.getString("fullName").orEmpty(),
                                "rating" to rating,
                                "comment" to normalizedComment,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    SaveReviewOutcome.Success
                }.await()
            ) {
                SaveReviewOutcome.Success -> ProductReviewMutationResult.Success
                is SaveReviewOutcome.Failure ->
                    ProductReviewMutationResult.Failure(outcome.error)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseNetworkException) {
            ProductReviewMutationResult.Failure(ProductReviewError.NETWORK)
        } catch (exception: FirebaseFirestoreException) {
            ProductReviewMutationResult.Failure(mapReviewError(exception))
        } catch (exception: FirebaseException) {
            ProductReviewMutationResult.Failure(ProductReviewError.UNKNOWN)
        }
    }

    private fun observeReviews(
        query: com.google.firebase.firestore.Query
    ): Flow<ProductReviewFeedState> = callbackFlow {
        trySend(ProductReviewFeedState.Loading)
        val registration = query.addSnapshotListener { snapshot, exception ->
            when {
                exception != null ->
                    trySend(ProductReviewFeedState.Failure(mapReviewReadError(exception)))
                snapshot == null ->
                    trySend(ProductReviewFeedState.Failure(ProductReviewReadError.UNKNOWN))
                else -> {
                    val reviews = try {
                        snapshot.documents
                            .map { it.toProductReview() }
                            .sortedByDescending(ProductReview::createdAtMillis)
                    } catch (exception: InvalidProductReviewException) {
                        trySend(
                            ProductReviewFeedState.Failure(ProductReviewReadError.INVALID_DATA)
                        )
                        return@addSnapshotListener
                    }
                    trySend(ProductReviewFeedState.Success(reviews))
                }
            }
        }
        awaitClose { registration.remove() }
    }

    private fun DocumentSnapshot.toProductReview(): ProductReview {
        val productId = getString("productId") ?: throw InvalidProductReviewException()
        val orderId = getString("orderId") ?: throw InvalidProductReviewException()
        val userId = getString("userId") ?: throw InvalidProductReviewException()
        val customerName = getString("customerName") ?: throw InvalidProductReviewException()
        val rating = getLong("rating")
            ?.takeIf { it in MIN_RATING.toLong()..MAX_RATING.toLong() }
            ?.toInt()
            ?: throw InvalidProductReviewException()
        val comment = getString("comment")
            ?.takeIf { it.isNotBlank() && it.length <= MAX_COMMENT_LENGTH }
            ?: throw InvalidProductReviewException()
        val createdAt = get("createdAt") as? Timestamp
            ?: throw InvalidProductReviewException()
        val updatedAt = get("updatedAt") as? Timestamp
            ?: throw InvalidProductReviewException()
        return ProductReview(
            id = id,
            productId = productId,
            orderId = orderId,
            userId = userId,
            customerName = customerName,
            rating = rating,
            comment = comment,
            createdAtMillis = createdAt.toDate().time,
            updatedAtMillis = updatedAt.toDate().time
        )
    }

    private fun mapReviewError(exception: FirebaseFirestoreException): ProductReviewError =
        when (exception.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                ProductReviewError.PERMISSION_DENIED
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED -> ProductReviewError.NETWORK
            else -> ProductReviewError.UNKNOWN
        }

    private fun mapReviewReadError(exception: FirebaseException): ProductReviewReadError =
        when (exception) {
            is FirebaseFirestoreException -> when (exception.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    ProductReviewReadError.PERMISSION_DENIED
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    ProductReviewReadError.NETWORK
                else -> ProductReviewReadError.UNKNOWN
            }
            is FirebaseNetworkException -> ProductReviewReadError.NETWORK
            else -> ProductReviewReadError.UNKNOWN
        }

    private sealed interface SaveReviewOutcome {
        data object Success : SaveReviewOutcome
        data class Failure(val error: ProductReviewError) : SaveReviewOutcome
    }

    private class InvalidProductReviewException : Exception()

    private companion object {
        const val REVIEWS_COLLECTION = "productReviews"
        const val ORDERS_COLLECTION = "orders"
        const val USERS_COLLECTION = "users"
        const val CUSTOMER_ROLE = "customer"
        const val DELIVERED_STATUS = "completed"
        const val MIN_RATING = 1
        const val MAX_RATING = 5
        const val MAX_COMMENT_LENGTH = 1000

        fun reviewDocumentId(orderId: String, productId: String): String =
            "${orderId}_$productId"
    }
}

package com.autoshop.data.repository

import android.util.Log
import com.autoshop.BuildConfig
import com.autoshop.data.mapper.InvalidProductDocumentException
import com.autoshop.data.mapper.toProduct
import com.autoshop.data.mapper.toProductCategory
import com.autoshop.model.ProductDraft
import com.autoshop.repository.CategoryFeedState
import com.autoshop.repository.ProductError
import com.autoshop.repository.ProductFeedState
import com.autoshop.repository.ProductOperationResult
import com.autoshop.repository.ProductRepository
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.IOException

class FirestoreProductRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : ProductRepository {

    override fun observeProducts(includeInactive: Boolean): Flow<ProductFeedState> =
        callbackFlow {
            trySend(ProductFeedState.Loading)
            val products = firestore.collection(PRODUCTS_COLLECTION)
            val query = if (includeInactive) {
                products
            } else {
                products.whereEqualTo("isActive", true)
            }
            val registration = query.addSnapshotListener { snapshot, exception ->
                when {
                    exception != null -> {
                        logPermissionDenied(
                            "observeProducts(includeInactive=$includeInactive)",
                            exception
                        )
                        trySend(ProductFeedState.Failure(mapFirebaseError(exception)))
                    }
                    snapshot == null ->
                        trySend(ProductFeedState.Failure(ProductError.UNKNOWN))
                    else -> {
                        val result = try {
                            ProductFeedState.Success(snapshot.documents.map { it.toProduct() })
                        } catch (exception: InvalidProductDocumentException) {
                            ProductFeedState.Failure(ProductError.INVALID_PRODUCT_DATA)
                        }
                        trySend(result)
                    }
                }
            }
            awaitClose { registration.remove() }
        }

    override fun observeCategories(): Flow<CategoryFeedState> = callbackFlow {
        trySend(CategoryFeedState.Loading)
        val registration = firestore.collection(CATEGORIES_COLLECTION)
            .whereEqualTo("isActive", true)
            .addSnapshotListener { snapshot, exception ->
                when {
                    exception != null -> {
                        logPermissionDenied("observeCategories", exception)
                        trySend(CategoryFeedState.Failure(mapFirebaseError(exception)))
                    }
                    snapshot == null ->
                        trySend(CategoryFeedState.Failure(ProductError.UNKNOWN))
                    else -> {
                        val result = try {
                            CategoryFeedState.Success(
                                snapshot.documents.map { it.toProductCategory() }
                            )
                        } catch (exception: InvalidProductDocumentException) {
                            CategoryFeedState.Failure(ProductError.INVALID_CATEGORY_DATA)
                        }
                        trySend(result)
                    }
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun saveProduct(draft: ProductDraft): ProductOperationResult {
        val document = draft.id
            ?.let { firestore.collection(PRODUCTS_COLLECTION).document(it) }
            ?: firestore.collection(PRODUCTS_COLLECTION).document()
        val payload = draft.toFirestoreDocument(isNew = draft.id == null)

        return try {
            if (draft.id == null) {
                document.set(payload).await()
            } else {
                document.update(payload).await()
            }
            ProductOperationResult.Success
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            if (
                BuildConfig.DEBUG &&
                exception is FirebaseFirestoreException &&
                exception.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                val authUid = FirebaseAuth.getInstance().currentUser?.uid ?: "<signed-out>"
                val fieldSummary = payload.entries.joinToString { (key, value) ->
                    val shape = when (value) {
                        is List<*> -> "list(${value.size})"
                        is Map<*, *> -> "map(${value.size})"
                        else -> value.javaClass.simpleName
                    }
                    "$key:$shape"
                }
                Log.e(
                    TAG,
                    "saveProduct denied; projectId=${firestore.app.options.projectId}; " +
                        "authUid=$authUid; path=${document.path}; fields=[$fieldSummary]",
                    exception
                )
            }
            ProductOperationResult.Failure(mapFirebaseError(exception))
        } catch (exception: IOException) {
            ProductOperationResult.Failure(ProductError.NETWORK)
        }
    }

    override suspend fun createCategory(
        name: String,
        description: String
    ): ProductOperationResult =
        try {
            firestore.collection(CATEGORIES_COLLECTION)
                .add(
                    mapOf(
                        "name" to name.trim(),
                        "description" to description.trim(),
                        "imageUrl" to "",
                        "isActive" to true
                    )
                )
                .await()
            ProductOperationResult.Success
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            ProductOperationResult.Failure(mapFirebaseError(exception))
        } catch (exception: IOException) {
            ProductOperationResult.Failure(ProductError.NETWORK)
        }

    override suspend fun activateProduct(productId: String): ProductOperationResult =
        setProductActive(productId, isActive = true)

    override suspend fun deactivateProduct(productId: String): ProductOperationResult =
        setProductActive(productId, isActive = false)

    override suspend fun deleteProduct(productId: String): ProductOperationResult =
        try {
            firestore.collection(PRODUCTS_COLLECTION)
                .document(productId)
                .delete()
                .await()
            ProductOperationResult.Success
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            ProductOperationResult.Failure(mapFirebaseError(exception))
        } catch (exception: IOException) {
            ProductOperationResult.Failure(ProductError.NETWORK)
        }

    private suspend fun setProductActive(
        productId: String,
        isActive: Boolean
    ): ProductOperationResult =
        try {
            firestore.collection(PRODUCTS_COLLECTION)
                .document(productId)
                .update(
                    mapOf(
                        "isActive" to isActive,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            ProductOperationResult.Success
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            ProductOperationResult.Failure(mapFirebaseError(exception))
        } catch (exception: IOException) {
            ProductOperationResult.Failure(ProductError.NETWORK)
        }

    private fun logPermissionDenied(
        operation: String,
        exception: FirebaseException
    ) {
        if (
            BuildConfig.DEBUG &&
            exception is FirebaseFirestoreException &&
            exception.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        ) {
            val authUid = FirebaseAuth.getInstance().currentUser?.uid ?: "<signed-out>"
            Log.e(
                TAG,
                "$operation denied; projectId=${firestore.app.options.projectId}; " +
                    "authUid=$authUid",
                exception
            )
        }
    }

    private fun ProductDraft.toFirestoreDocument(isNew: Boolean): Map<String, Any> =
        buildMap {
            put("name", name)
            put("description", description)
            put("price", price)
            put("imageUrl", imageUrl)
            put("imageUrls", imageUrls.distinct().take(MAX_PRODUCT_IMAGES))
            if (originalPrice != null) {
                put("originalPrice", originalPrice)
            } else if (!isNew) {
                put("originalPrice", FieldValue.delete())
            }
            put("specifications", specifications)
            put(
                "vehicleFitments",
                vehicleFitments.map { fitment ->
                    mapOf(
                        "make" to fitment.make,
                        "model" to fitment.model,
                        "fromYear" to fitment.fromYear,
                        "toYear" to fitment.toYear
                    )
                }
            )
            put("categoryId", categoryId)
            put("stock", stock)
            put("brand", brand)
            put("isActive", isActive)
            if (isFeatured) {
                put("isFeatured", true)
            } else if (!isNew) {
                put("isFeatured", FieldValue.delete())
            }
            put("updatedAt", FieldValue.serverTimestamp())
            if (isNew) {
                put("createdAt", FieldValue.serverTimestamp())
            }
        }

    private fun mapFirebaseError(exception: FirebaseException): ProductError =
        when (exception) {
            is FirebaseNetworkException -> ProductError.NETWORK
            is FirebaseFirestoreException -> when (exception.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    ProductError.PERMISSION_DENIED
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> ProductError.NETWORK
                else -> ProductError.UNKNOWN
            }
            else -> ProductError.UNKNOWN
        }

    private companion object {
        const val TAG = "FirestoreProductRepository"
        const val PRODUCTS_COLLECTION = "products"
        const val CATEGORIES_COLLECTION = "categories"
        const val MAX_PRODUCT_IMAGES = 5
    }
}

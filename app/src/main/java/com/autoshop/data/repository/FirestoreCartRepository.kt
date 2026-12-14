package com.autoshop.data.repository

import android.util.Log
import com.autoshop.BuildConfig
import com.autoshop.data.mapper.InvalidProductDocumentException
import com.autoshop.data.mapper.toProduct
import com.autoshop.model.CartLine
import com.autoshop.repository.CartError
import com.autoshop.repository.CartFeedState
import com.autoshop.repository.CartOperationResult
import com.autoshop.repository.CartRepository
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.IOException

class FirestoreCartRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : CartRepository {

    override fun observeCart(userId: String): Flow<CartFeedState> = callbackFlow {
        trySend(CartFeedState.Loading)
        val lock = Any()
        var cartItems = emptyList<Pair<String, Long>>()
        var cartError: CartError? = null
        val products = mutableMapOf<String, com.autoshop.model.Product?>()
        val loadedProductIds = mutableSetOf<String>()
        val productListeners = mutableMapOf<String, ListenerRegistration>()
        val cartReference = firestore.collection(CARTS_COLLECTION)
            .document(userId)
            .collection(ITEMS_COLLECTION)

        fun emitCurrentState() {
            val state = synchronized(lock) {
                when {
                    cartError != null -> CartFeedState.Failure(cartError!!)
                    cartItems.any { it.first !in loadedProductIds } -> null
                    else -> CartFeedState.Success(
                        cartItems.map { (productId, quantity) ->
                            CartLine(productId, quantity, products[productId])
                        }
                    )
                }
            }
            if (state != null) trySend(state)
        }

        val cartListener = cartReference.addSnapshotListener { snapshot, exception ->
            if (exception != null) {
                logPermissionDenied("observeCart", userId, exception)
                synchronized(lock) { cartError = mapFirebaseError(exception) }
                emitCurrentState()
                return@addSnapshotListener
            }
            if (snapshot == null) {
                synchronized(lock) { cartError = CartError.UNKNOWN }
                emitCurrentState()
                return@addSnapshotListener
            }

            val parsedItems = snapshot.documents.map { document ->
                val quantity = document.getLong("quantity")
                if (quantity == null || quantity !in 1..MAX_QUANTITY) {
                    synchronized(lock) { cartError = CartError.INVALID_CART_DATA }
                    emitCurrentState()
                    return@addSnapshotListener
                }
                document.id to quantity
            }

            val currentIds = parsedItems.mapTo(mutableSetOf()) { it.first }
            val listenersToRemove: List<ListenerRegistration>
            val idsToObserve: List<String>
            synchronized(lock) {
                cartItems = parsedItems
                cartError = null

                val removedIds = productListeners.keys.filterNot { it in currentIds }
                listenersToRemove = removedIds.mapNotNull(productListeners::remove)
                removedIds.forEach {
                    products.remove(it)
                    loadedProductIds.remove(it)
                }
                idsToObserve = currentIds.filterNot(productListeners::containsKey)
            }
            listenersToRemove.forEach(ListenerRegistration::remove)
            emitCurrentState()

            idsToObserve.forEach { productId ->
                val listener = firestore.collection(PRODUCTS_COLLECTION)
                    .document(productId)
                    .addSnapshotListener { productSnapshot, productException ->
                        if (productException != null) {
                            val error = mapFirebaseError(productException)
                            if (error == CartError.PERMISSION_DENIED) {
                                logPermissionDenied(
                                    "readCartProduct:$productId",
                                    userId,
                                    productException
                                )
                                synchronized(lock) {
                                    products[productId] = null
                                    loadedProductIds += productId
                                }
                            } else {
                                synchronized(lock) { cartError = error }
                            }
                        } else {
                            val product = try {
                                productSnapshot
                                    ?.takeIf { it.exists() }
                                    ?.toProduct()
                            } catch (exception: InvalidProductDocumentException) {
                                synchronized(lock) {
                                    cartError = CartError.INVALID_CART_DATA
                                }
                                null
                            }
                            synchronized(lock) {
                                products[productId] = product
                                loadedProductIds += productId
                            }
                        }
                        emitCurrentState()
                    }
                synchronized(lock) { productListeners[productId] = listener }
            }
        }

        awaitClose {
            cartListener.remove()
            synchronized(lock) {
                productListeners.values.toList()
            }.forEach(ListenerRegistration::remove)
        }
    }

    override suspend fun addOne(
        userId: String,
        productId: String
    ): CartOperationResult = changeQuantity(
        userId = userId,
        productId = productId,
        requestedQuantity = null
    )

    override suspend fun setQuantity(
        userId: String,
        productId: String,
        quantity: Long
    ): CartOperationResult {
        if (quantity !in 1..MAX_QUANTITY) {
            return CartOperationResult.Failure(CartError.OUT_OF_STOCK)
        }
        return changeQuantity(userId, productId, quantity)
    }

    override suspend fun remove(
        userId: String,
        productId: String
    ): CartOperationResult =
        try {
            firestore.collection(CARTS_COLLECTION)
                .document(userId)
                .collection(ITEMS_COLLECTION)
                .document(productId)
                .delete()
                .await()
            CartOperationResult.Success
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            CartOperationResult.Failure(mapFirebaseError(exception))
        } catch (exception: IOException) {
            CartOperationResult.Failure(CartError.NETWORK)
        }

    private suspend fun changeQuantity(
        userId: String,
        productId: String,
        requestedQuantity: Long?
    ): CartOperationResult =
        try {
            val productReference = firestore.collection(PRODUCTS_COLLECTION)
                .document(productId)
            val cartReference = firestore.collection(CARTS_COLLECTION)
                .document(userId)
                .collection(ITEMS_COLLECTION)
                .document(productId)

            val error = firestore.runTransaction<CartError?> { transaction ->
                val productSnapshot = transaction.get(productReference)
                val cartSnapshot = transaction.get(cartReference)
                if (!productSnapshot.exists() || productSnapshot.getBoolean("isActive") != true) {
                    return@runTransaction CartError.PRODUCT_UNAVAILABLE
                }
                val stock = productSnapshot.getLong("stock")
                    ?: return@runTransaction CartError.PRODUCT_UNAVAILABLE
                val quantity = requestedQuantity
                    ?: ((cartSnapshot.getLong("quantity") ?: 0L) + 1L)
                if (quantity > MAX_QUANTITY || quantity > stock) {
                    return@runTransaction CartError.OUT_OF_STOCK
                }
                transaction.set(
                    cartReference,
                    mapOf(
                        "quantity" to quantity,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                null
            }.await()

            if (error == null) {
                CartOperationResult.Success
            } else {
                CartOperationResult.Failure(error)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseException) {
            logPermissionDenied("changeCartQuantity:$productId", userId, exception)
            val error = mapFirebaseError(exception)
            CartOperationResult.Failure(
                if (error == CartError.PERMISSION_DENIED) {
                    CartError.PRODUCT_UNAVAILABLE
                } else {
                    error
                }
            )
        } catch (exception: IOException) {
            CartOperationResult.Failure(CartError.NETWORK)
        }

    private fun logPermissionDenied(
        operation: String,
        requestedUserId: String,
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
                    "authUid=$authUid; requestedUid=$requestedUserId",
                exception
            )
        }
    }

    private fun mapFirebaseError(exception: FirebaseException): CartError =
        when (exception) {
            is FirebaseFirestoreException -> when (exception.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    CartError.PERMISSION_DENIED
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> CartError.NETWORK
                else -> CartError.UNKNOWN
            }
            else -> CartError.UNKNOWN
        }

    private companion object {
        const val TAG = "FirestoreCartRepository"
        const val CARTS_COLLECTION = "carts"
        const val ITEMS_COLLECTION = "items"
        const val PRODUCTS_COLLECTION = "products"
        const val MAX_QUANTITY = 99L
    }
}

package com.autoshop.data.repository

import android.util.Log
import com.autoshop.BuildConfig
import com.autoshop.model.CheckoutDetails
import com.autoshop.model.FREE_SHIPPING_THRESHOLD
import com.autoshop.model.MAX_CHECKOUT_PRODUCT_TYPES
import com.autoshop.model.OrderItemSnapshot
import com.autoshop.model.OrderStatus
import com.autoshop.model.OrderStatusHistoryEntry
import com.autoshop.model.PurchaseOrder
import com.autoshop.model.SHIPPING_FEE
import com.autoshop.repository.CheckoutError
import com.autoshop.repository.OrderDetailsState
import com.autoshop.repository.OrderFeedState
import com.autoshop.repository.OrderReadError
import com.autoshop.repository.OrderRepository
import com.autoshop.repository.OrderStatusHistoryFeedState
import com.autoshop.repository.OrderUpdateError
import com.autoshop.repository.OrderUpdateResult
import com.autoshop.repository.PlaceOrderResult
import com.autoshop.repository.PlacedOrder
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class FirebaseOrderRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) : OrderRepository {

    override suspend fun placeOrder(
        details: CheckoutDetails,
        requestId: String
    ): PlaceOrderResult {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: return PlaceOrderResult.Failure(CheckoutError.AUTH_REQUIRED)
        val normalizedDetails = details.normalizedOrNull()
            ?: return PlaceOrderResult.Failure(CheckoutError.INVALID_DETAILS)
        if (!requestId.matches(REQUEST_ID_PATTERN)) {
            return PlaceOrderResult.Failure(CheckoutError.INVALID_DETAILS)
        }

        return try {
            val orderId = deterministicOrderId(userId, requestId)
            val orderReference = firestore.collection(ORDERS_COLLECTION).document(orderId)
            val previousOrder = orderReference.get().await()
            if (previousOrder.exists()) {
                if (
                    previousOrder.getString("userId") != userId ||
                    previousOrder.getString("requestId") != requestId
                ) {
                    return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
                }
                return completeReservation(userId, previousOrder)
            }

            val cartQuery = firestore.collection(CARTS_COLLECTION)
                .document(userId)
                .collection(CART_ITEMS_COLLECTION)
                .limit((MAX_CHECKOUT_PRODUCT_TYPES + 1).toLong())
            val initialCart = cartQuery.get().await()
            if (initialCart.isEmpty) {
                return PlaceOrderResult.Failure(CheckoutError.EMPTY_CART)
            }
            if (initialCart.size() > MAX_CHECKOUT_PRODUCT_TYPES) {
                return PlaceOrderResult.Failure(CheckoutError.INVALID_CART)
            }

            val cartReferences = initialCart.documents.map { it.reference }
            val userReference = firestore.collection(USERS_COLLECTION).document(userId)
            val outcome = firestore.runTransaction<ClientOrderOutcome> { transaction ->
                val existingOrder = transaction.get(orderReference)
                if (existingOrder.exists()) {
                    if (
                        existingOrder.getString("userId") == userId &&
                        existingOrder.getString("requestId") == requestId
                    ) {
                        val existingTotal = existingOrder.getLong("total")
                        if (existingTotal != null && existingTotal >= 0L) {
                            return@runTransaction ClientOrderOutcome.Success(
                                orderId,
                                existingTotal
                            )
                        }
                    }
                    return@runTransaction ClientOrderOutcome.Failure(CheckoutError.UNKNOWN)
                }

                val userSnapshot = transaction.get(userReference)
                if (
                    !userSnapshot.exists() ||
                    userSnapshot.getString("role") != CUSTOMER_ROLE
                ) {
                    return@runTransaction ClientOrderOutcome.Failure(
                        CheckoutError.PERMISSION_DENIED
                    )
                }

                val cartSnapshots = cartReferences.map(transaction::get)
                if (cartSnapshots.any { !it.exists() }) {
                    return@runTransaction ClientOrderOutcome.Failure(CheckoutError.INVALID_CART)
                }

                val cartLines = cartSnapshots.map { snapshot ->
                    val quantity = snapshot.getLong("quantity")
                        ?: return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    if (quantity !in 1..MAX_QUANTITY) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    }
                    snapshot to quantity
                }
                val productReferences = cartLines.map { (cartSnapshot, _) ->
                    firestore.collection(PRODUCTS_COLLECTION).document(cartSnapshot.id)
                }
                val productSnapshots = productReferences.map(transaction::get)
                val items = mutableListOf<Map<String, Any>>()
                val stockUpdates = linkedMapOf<String, Long>()
                val itemIndices = linkedMapOf<String, Long>()
                val stockApplied = emptyMap<String, Boolean>()
                val verifiedSubtotal = 0L
                var subtotal = 0L

                for (index in cartLines.indices) {
                    val (cartSnapshot, quantity) = cartLines[index]
                    val product = productSnapshots[index]
                    if (!product.exists() || product.getBoolean("isActive") != true) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.PRODUCT_UNAVAILABLE
                        )
                    }

                    val name = product.getString("name")
                        ?.takeIf { it.isNotBlank() && it.length <= 200 }
                        ?: return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.PRODUCT_UNAVAILABLE
                        )
                    val imageUrl = product.getString("imageUrl").orEmpty()
                    val categoryId = product.getString("categoryId").orEmpty()
                    val price = product.getLong("price")
                        ?.takeIf { it in 0L..MAX_SAFE_INTEGER }
                        ?: return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.PRODUCT_UNAVAILABLE
                        )
                    val stock = product.getLong("stock")
                        ?.takeIf { it in 0L..MAX_SAFE_INTEGER }
                        ?: return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.PRODUCT_UNAVAILABLE
                        )
                    val soldCount = if (product.contains("soldCount")) {
                        product.getLong("soldCount")
                            ?: return@runTransaction ClientOrderOutcome.Failure(
                                CheckoutError.PRODUCT_UNAVAILABLE
                            )
                    } else {
                        0L
                    }
                    if (
                        imageUrl.length > MAX_IMAGE_URL_LENGTH ||
                        categoryId.length > MAX_CATEGORY_ID_LENGTH ||
                        soldCount !in 0..MAX_SAFE_INTEGER
                    ) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.PRODUCT_UNAVAILABLE
                        )
                    }
                    if (stock < quantity) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.OUT_OF_STOCK
                        )
                    }
                    val updatedSoldCount = try {
                        Math.addExact(soldCount, quantity)
                    } catch (exception: ArithmeticException) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    }
                    if (updatedSoldCount > MAX_SAFE_INTEGER) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    }

                    val lineTotal = try {
                        Math.multiplyExact(price, quantity)
                    } catch (exception: ArithmeticException) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    }
                    subtotal = try {
                        Math.addExact(subtotal, lineTotal)
                    } catch (exception: ArithmeticException) {
                        return@runTransaction ClientOrderOutcome.Failure(
                            CheckoutError.INVALID_CART
                        )
                    }

                    items += mapOf(
                        "productId" to product.id,
                        "name" to name,
                        "imageUrl" to imageUrl,
                        "categoryId" to categoryId,
                        "price" to price,
                        "quantity" to quantity,
                        "lineTotal" to lineTotal
                    )
                    stockUpdates[product.id] = quantity
                    itemIndices[product.id] = index.toLong()
                }

                val shippingFee =
                    if (subtotal >= FREE_SHIPPING_THRESHOLD) 0L else SHIPPING_FEE
                val total = try {
                    Math.addExact(subtotal, shippingFee)
                } catch (exception: ArithmeticException) {
                    return@runTransaction ClientOrderOutcome.Failure(
                        CheckoutError.INVALID_CART
                    )
                }
                val now = FieldValue.serverTimestamp()
                transaction.set(
                    orderReference,
                    mapOf(
                        "userId" to userId,
                        "customerName" to userSnapshot.getString("fullName")
                            .orEmpty()
                            .ifBlank { normalizedDetails.recipientName },
                        "customerEmail" to userSnapshot.getString("email").orEmpty(),
                        "recipientName" to normalizedDetails.recipientName,
                        "phone" to normalizedDetails.phone,
                        "address" to normalizedDetails.address,
                        "note" to normalizedDetails.note,
                        "items" to items,
                        "subtotal" to subtotal,
                        "shippingFee" to shippingFee,
                        "discount" to 0L,
                        "couponCode" to "",
                        "paymentMethod" to COD_PAYMENT_METHOD,
                        "total" to total,
                        "status" to RESERVING_STATUS,
                        "requestId" to requestId,
                        "stockUpdates" to stockUpdates,
                        "itemIndices" to itemIndices,
                        "stockApplied" to stockApplied,
                        "lastAppliedProductId" to "",
                        "verifiedSubtotal" to verifiedSubtotal,
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )
                ClientOrderOutcome.Success(orderId, total)
            }.await()

            when (outcome) {
                is ClientOrderOutcome.Success -> {
                    val reservation = orderReference.get().await()
                    if (
                        !reservation.exists() ||
                        reservation.getString("userId") != userId ||
                        reservation.getString("requestId") != requestId ||
                        reservation.getLong("total") != outcome.total
                    ) {
                        PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
                    } else {
                        completeReservation(userId, reservation)
                    }
                }
                is ClientOrderOutcome.Failure ->
                    PlaceOrderResult.Failure(outcome.error)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseNetworkException) {
            PlaceOrderResult.Failure(CheckoutError.NETWORK)
        } catch (exception: FirebaseFirestoreException) {
            logPermissionDenied("placeOrder", userId, exception)
            PlaceOrderResult.Failure(mapFirestoreCheckoutError(exception))
        } catch (exception: FirebaseException) {
            PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
        }
    }

    private suspend fun completeReservation(
        userId: String,
        reservation: DocumentSnapshot
    ): PlaceOrderResult {
        val orderId = reservation.id
        val total = reservation.getLong("total")
            ?.takeIf { it >= 0L }
            ?: return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
        if (reservation.getString("userId") != userId) {
            return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
        }
        val lines = reservation.toReservationLines()
            ?: return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
        val orderReference = reservation.reference
        val status = reservation.getString("status")

        if (status != PENDING_STATUS && status != RESERVING_STATUS) {
            return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
        }

        if (status == RESERVING_STATUS) {
            for (line in lines) {
                val productReference = firestore.collection(PRODUCTS_COLLECTION)
                    .document(line.productId)
                val result = firestore.runTransaction<CheckoutError?> { transaction ->
                    val order = transaction.get(orderReference)
                    if (
                        !order.exists() ||
                        order.getString("userId") != userId ||
                        order.getString("status") != RESERVING_STATUS
                    ) {
                        return@runTransaction CheckoutError.UNKNOWN
                    }

                    val product = transaction.get(productReference)
                    if (!product.exists() || product.getBoolean("isActive") != true) {
                        return@runTransaction CheckoutError.PRODUCT_UNAVAILABLE
                    }
                    val appliedProducts = (order.get("stockApplied") as? Map<*, *>)
                        ?.mapNotNull { (key, value) ->
                            if (key is String && value == true) key to true else null
                        }
                        ?.toMap()
                        .orEmpty()
                    if (product.getString("lastOrderId") == orderId) {
                        if (appliedProducts[line.productId] != true) {
                            return@runTransaction CheckoutError.UNKNOWN
                        }
                        return@runTransaction null
                    }
                    val previousOrderId = product.getString("lastOrderId")
                    if (previousOrderId != null) {
                        val previousOrder = transaction.get(
                            firestore.collection(ORDERS_COLLECTION)
                                .document(previousOrderId)
                        )
                        if (previousOrder.getString("status") == RESERVING_STATUS) {
                            return@runTransaction CheckoutError.OUT_OF_STOCK
                        }
                    }

                    val orderItem = order.get("items") as? List<*>
                        ?: return@runTransaction CheckoutError.INVALID_CART
                    val savedItem = orderItem.getOrNull(line.itemIndex) as? Map<*, *>
                        ?: return@runTransaction CheckoutError.INVALID_CART
                    if (
                        savedItem["productId"] != line.productId ||
                        (savedItem["quantity"] as? Number)?.toLong() != line.quantity ||
                        (savedItem["price"] as? Number)?.toLong() != product.getLong("price")
                    ) {
                        return@runTransaction CheckoutError.PRODUCT_UNAVAILABLE
                    }
                    val lineTotal = (savedItem["lineTotal"] as? Number)
                        ?.toLong()
                        ?.takeIf { it >= 0L }
                        ?: return@runTransaction CheckoutError.INVALID_CART
                    val verifiedSubtotal = order.getLong("verifiedSubtotal")
                        ?: return@runTransaction CheckoutError.INVALID_CART
                    val updatedVerifiedSubtotal = try {
                        Math.addExact(verifiedSubtotal, lineTotal)
                    } catch (exception: ArithmeticException) {
                        return@runTransaction CheckoutError.INVALID_CART
                    }
                    if (updatedVerifiedSubtotal > MAX_SAFE_INTEGER) {
                        return@runTransaction CheckoutError.INVALID_CART
                    }

                    val stock = product.getLong("stock")
                        ?.takeIf { it >= line.quantity }
                        ?: return@runTransaction CheckoutError.OUT_OF_STOCK
                    val soldCount = if (product.contains("soldCount")) {
                        product.getLong("soldCount")
                            ?.takeIf { it in 0L..MAX_SAFE_INTEGER }
                            ?: return@runTransaction CheckoutError.PRODUCT_UNAVAILABLE
                    } else {
                        0L
                    }
                    val updatedSoldCount = try {
                        Math.addExact(soldCount, line.quantity)
                    } catch (exception: ArithmeticException) {
                        return@runTransaction CheckoutError.INVALID_CART
                    }
                    if (updatedSoldCount > MAX_SAFE_INTEGER) {
                        return@runTransaction CheckoutError.INVALID_CART
                    }

                    transaction.update(
                        productReference,
                        mapOf(
                            "stock" to (stock - line.quantity),
                            "soldCount" to updatedSoldCount,
                            "lastOrderId" to orderId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    transaction.update(
                        orderReference,
                        mapOf(
                            "stockApplied" to
                                (appliedProducts + (line.productId to true)),
                            "lastAppliedProductId" to line.productId,
                            "verifiedSubtotal" to updatedVerifiedSubtotal
                        )
                    )
                    null
                }.await()
                if (result != null) return PlaceOrderResult.Failure(result)
            }

            val finalized = firestore.runTransaction<Boolean> { transaction ->
                val order = transaction.get(orderReference)
                if (
                    !order.exists() ||
                    order.getString("userId") != userId
                ) {
                    return@runTransaction false
                }
                if (order.getString("status") == PENDING_STATUS) {
                    return@runTransaction true
                }
                if (order.getString("status") != RESERVING_STATUS) {
                    return@runTransaction false
                }
                val products = lines.map { line ->
                    transaction.get(
                        firestore.collection(PRODUCTS_COLLECTION)
                            .document(line.productId)
                    )
                }
                if (products.any { it.getString("lastOrderId") != orderId }) {
                    return@runTransaction false
                }
                transaction.update(
                    orderReference,
                    mapOf(
                        "status" to PENDING_STATUS,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                true
            }.await()
            if (!finalized) {
                return PlaceOrderResult.Failure(CheckoutError.UNKNOWN)
            }
        }

        clearReservedCartItems(userId, lines)
        return PlaceOrderResult.Success(PlacedOrder(orderId, total))
    }

    private suspend fun clearReservedCartItems(
        userId: String,
        lines: List<ReservationLine>
    ) {
        val cartCollection = firestore.collection(CARTS_COLLECTION)
            .document(userId)
            .collection(CART_ITEMS_COLLECTION)
        val cartItems = lines.mapNotNull { line ->
            val reference = cartCollection.document(line.productId)
            val snapshot = reference.get().await()
            reference.takeIf { snapshot.getLong("quantity") == line.quantity }
        }
        if (cartItems.isNotEmpty()) {
            firestore.batch().also { batch ->
                cartItems.forEach(batch::delete)
            }.commit().await()
        }
    }

    private fun DocumentSnapshot.toReservationLines(): List<ReservationLine>? {
        val rawItems = get("items") as? List<*> ?: return null
        val stockUpdates = get("stockUpdates") as? Map<*, *> ?: return null
        val itemIndices = get("itemIndices") as? Map<*, *> ?: return null
        if (rawItems.isEmpty() || rawItems.size > MAX_ORDER_ITEMS) return null
        val lines = rawItems.mapIndexed { index, rawItem ->
            val item = rawItem as? Map<*, *> ?: return null
            val productId = (item["productId"] as? String)
                ?.takeIf { it.matches(PRODUCT_ID_PATTERN) }
                ?: return null
            val quantity = (item["quantity"] as? Number)?.toLong()
                ?.takeIf { it in 1..MAX_QUANTITY }
                ?: return null
            ReservationLine(productId, quantity, index)
        }
        if (
            lines.map(ReservationLine::productId).distinct().size != lines.size ||
            stockUpdates.size != lines.size ||
            itemIndices.size != lines.size ||
            lines.any {
                (stockUpdates[it.productId] as? Number)?.toLong() != it.quantity ||
                    (itemIndices[it.productId] as? Number)?.toInt() != it.itemIndex
            }
        ) {
            return null
        }
        return lines
    }

    override fun observeCustomerOrders(userId: String): Flow<OrderFeedState> =
        observeOrders(
            firestore.collection(ORDERS_COLLECTION).whereEqualTo("userId", userId),
            operation = "observeCustomerOrders",
            requestedUserId = userId
        )

    override fun observeAdminOrders(): Flow<OrderFeedState> =
        observeOrders(
            firestore.collection(ORDERS_COLLECTION),
            operation = "observeAdminOrders",
            requestedUserId = null
        )

    override fun observeOrder(orderId: String): Flow<OrderDetailsState> = callbackFlow {
        trySend(OrderDetailsState.Loading)
        val registration = firestore.collection(ORDERS_COLLECTION)
            .document(orderId)
            .addSnapshotListener { snapshot, exception ->
                when {
                    exception != null ->
                        trySend(OrderDetailsState.Failure(mapReadError(exception)))
                    snapshot == null ->
                        trySend(OrderDetailsState.Failure(OrderReadError.UNKNOWN))
                    !snapshot.exists() ->
                        trySend(OrderDetailsState.Failure(OrderReadError.NOT_FOUND))
                    snapshot.getString("status") == RESERVING_STATUS ->
                        trySend(OrderDetailsState.Failure(OrderReadError.NOT_FOUND))
                    else -> {
                        val order = try {
                            snapshot.toPurchaseOrder()
                        } catch (exception: InvalidOrderDocumentException) {
                            trySend(
                                OrderDetailsState.Failure(OrderReadError.INVALID_ORDER_DATA)
                            )
                            return@addSnapshotListener
                        }
                        trySend(OrderDetailsState.Success(order))
                    }
                }
            }
        awaitClose { registration.remove() }
    }

    override fun observeOrderStatusHistory(
        orderId: String
    ): Flow<OrderStatusHistoryFeedState> = callbackFlow {
        trySend(OrderStatusHistoryFeedState.Loading)
        val registration = firestore.collection(ORDERS_COLLECTION)
            .document(orderId)
            .collection(STATUS_HISTORY_COLLECTION)
            .addSnapshotListener { snapshot, exception ->
                when {
                    exception != null ->
                        trySend(
                            OrderStatusHistoryFeedState.Failure(mapReadError(exception))
                        )
                    snapshot == null ->
                        trySend(
                            OrderStatusHistoryFeedState.Failure(OrderReadError.UNKNOWN)
                        )
                    else -> {
                        val entries = try {
                            snapshot.documents
                                .map { document -> document.toOrderStatusHistoryEntry() }
                                .sortedBy(OrderStatusHistoryEntry::changedAtMillis)
                        } catch (exception: InvalidOrderDocumentException) {
                            trySend(
                                OrderStatusHistoryFeedState.Failure(
                                    OrderReadError.INVALID_ORDER_DATA
                                )
                            )
                            return@addSnapshotListener
                        }
                        trySend(OrderStatusHistoryFeedState.Success(entries))
                    }
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun updateStatus(
        orderId: String,
        status: OrderStatus
    ): OrderUpdateResult {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: return OrderUpdateResult.Failure(OrderUpdateError.AUTH_REQUIRED)
        val orderReference = firestore.collection(ORDERS_COLLECTION).document(orderId)
        val userReference = firestore.collection(USERS_COLLECTION).document(userId)
        return try {
            when (
                val outcome = firestore.runTransaction<StatusUpdateOutcome> { transaction ->
                    val order = transaction.get(orderReference)
                    if (!order.exists()) {
                        return@runTransaction StatusUpdateOutcome.Failure(
                            OrderUpdateError.NOT_FOUND
                        )
                    }
                    val user = transaction.get(userReference)
                    if (user.getString("role") != ADMIN_ROLE) {
                        return@runTransaction StatusUpdateOutcome.Failure(
                            OrderUpdateError.PERMISSION_DENIED
                        )
                    }
                    val currentStatus = OrderStatus.fromValue(
                        order.getString("status").orEmpty()
                    ) ?: return@runTransaction StatusUpdateOutcome.Failure(
                        OrderUpdateError.INVALID_TRANSITION
                    )
                    if (currentStatus == status) {
                        return@runTransaction StatusUpdateOutcome.Success
                    }
                    if (status !in currentStatus.allowedNextStatuses()) {
                        return@runTransaction StatusUpdateOutcome.Failure(
                            OrderUpdateError.INVALID_TRANSITION
                        )
                    }

                    val stockToRestore = if (status == OrderStatus.CANCELLED) {
                        order.stockToRestore()
                            ?: return@runTransaction StatusUpdateOutcome.Failure(
                                OrderUpdateError.SERVER
                            )
                    } else {
                        emptyMap()
                    }
                    val productReferences = stockToRestore.keys.map { productId ->
                        firestore.collection(PRODUCTS_COLLECTION).document(productId)
                    }
                    val productSnapshots = productReferences.map(transaction::get)
                    val productUpdates = mutableListOf<Pair<
                        com.google.firebase.firestore.DocumentReference,
                        Map<String, Any>
                    >>()
                    for (index in productSnapshots.indices) {
                        val product = productSnapshots[index]
                        if (!product.exists()) continue
                        val quantity = stockToRestore[product.id]
                            ?: return@runTransaction StatusUpdateOutcome.Failure(
                                OrderUpdateError.SERVER
                            )
                        val stock = product.getLong("stock")
                            ?.takeIf { it >= 0L }
                            ?: return@runTransaction StatusUpdateOutcome.Failure(
                                OrderUpdateError.SERVER
                            )
                        val soldCount = if (product.contains("soldCount")) {
                            product.getLong("soldCount")
                                ?.takeIf { it >= 0L }
                                ?: return@runTransaction StatusUpdateOutcome.Failure(
                                    OrderUpdateError.SERVER
                                )
                        } else {
                            0L
                        }
                        val restoredStock = try {
                            Math.addExact(stock, quantity)
                        } catch (exception: ArithmeticException) {
                            return@runTransaction StatusUpdateOutcome.Failure(
                                OrderUpdateError.SERVER
                            )
                        }
                        productUpdates += product.reference to mapOf(
                            "stock" to restoredStock,
                            "soldCount" to (soldCount - quantity).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }

                    val historyReference = orderReference
                        .collection(STATUS_HISTORY_COLLECTION)
                        .document("${currentStatus.value}_${status.value}")
                    transaction.update(
                        orderReference,
                        mapOf(
                            "status" to status.value,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    transaction.set(
                        historyReference,
                        mapOf(
                            "from" to currentStatus.value,
                            "to" to status.value,
                            "changedBy" to userId,
                            "changedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    productUpdates.forEach { (reference, data) ->
                        transaction.update(reference, data)
                    }
                    StatusUpdateOutcome.Success
                }.await()
            ) {
                StatusUpdateOutcome.Success -> OrderUpdateResult.Success
                is StatusUpdateOutcome.Failure -> OrderUpdateResult.Failure(outcome.error)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseNetworkException) {
            OrderUpdateResult.Failure(OrderUpdateError.NETWORK)
        } catch (exception: FirebaseFirestoreException) {
            logPermissionDenied("updateStatus", userId, exception)
            OrderUpdateResult.Failure(mapFirestoreUpdateError(exception))
        } catch (exception: FirebaseException) {
            OrderUpdateResult.Failure(OrderUpdateError.UNKNOWN)
        }
    }

    private fun observeOrders(
        query: com.google.firebase.firestore.Query,
        operation: String,
        requestedUserId: String?
    ): Flow<OrderFeedState> = callbackFlow {
        trySend(OrderFeedState.Loading)
        val registration = query.addSnapshotListener { snapshot, exception ->
            when {
                exception != null -> {
                    logPermissionDenied(operation, requestedUserId, exception)
                    trySend(OrderFeedState.Failure(mapReadError(exception)))
                }
                snapshot == null ->
                    trySend(OrderFeedState.Failure(OrderReadError.UNKNOWN))
                else -> {
                    val orders = try {
                        snapshot.documents
                            .filterNot {
                                it.getString("status") == RESERVING_STATUS
                            }
                            .map { document -> document.toPurchaseOrder() }
                            .sortedByDescending(PurchaseOrder::createdAtMillis)
                    } catch (exception: InvalidOrderDocumentException) {
                        trySend(
                            OrderFeedState.Failure(OrderReadError.INVALID_ORDER_DATA)
                        )
                        return@addSnapshotListener
                    }
                    trySend(OrderFeedState.Success(orders))
                }
            }
        }
        awaitClose { registration.remove() }
    }

    private fun logPermissionDenied(
        operation: String,
        requestedUserId: String?,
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
                    "authUid=$authUid; requestedUid=${requestedUserId ?: "<admin-query>"}",
                exception
            )
        }
    }

    private fun DocumentSnapshot.toPurchaseOrder(): PurchaseOrder {
        val userId = getString("userId") ?: throw InvalidOrderDocumentException()
        val recipientName = getString("recipientName")
            ?: throw InvalidOrderDocumentException()
        val phone = getString("phone") ?: throw InvalidOrderDocumentException()
        val address = getString("address") ?: throw InvalidOrderDocumentException()
        val status = OrderStatus.fromValue(
            getString("status") ?: throw InvalidOrderDocumentException()
        ) ?: throw InvalidOrderDocumentException()
        val total = getLong("total")?.takeIf { it >= 0L }
            ?: throw InvalidOrderDocumentException()
        val subtotal = getLong("subtotal")?.takeIf { it >= 0L } ?: total
        val shippingFee = getLong("shippingFee")?.takeIf { it >= 0L } ?: 0L
        val discount = getLong("discount")?.takeIf { it >= 0L } ?: 0L
        val rawItems = get("items") as? List<*>
            ?: throw InvalidOrderDocumentException()
        if (rawItems.isEmpty() || rawItems.size > MAX_ORDER_ITEMS) {
            throw InvalidOrderDocumentException()
        }

        val items = rawItems.map { rawItem ->
            val item = rawItem as? Map<*, *> ?: throw InvalidOrderDocumentException()
            val productId = item["productId"] as? String
                ?: throw InvalidOrderDocumentException()
            val name = item["name"] as? String
                ?: throw InvalidOrderDocumentException()
            val imageUrl = item["imageUrl"] as? String
                ?: throw InvalidOrderDocumentException()
            val price = (item["price"] as? Number)?.toLong()
                ?.takeIf { it >= 0L }
                ?: throw InvalidOrderDocumentException()
            val quantity = (item["quantity"] as? Number)?.toLong()
                ?.takeIf { it in 1..MAX_QUANTITY }
                ?: throw InvalidOrderDocumentException()
            val lineTotal = (item["lineTotal"] as? Number)?.toLong()
                ?.takeIf { it >= 0L }
                ?: throw InvalidOrderDocumentException()
            val expectedLineTotal = try {
                Math.multiplyExact(price, quantity)
            } catch (exception: ArithmeticException) {
                throw InvalidOrderDocumentException()
            }
            if (lineTotal != expectedLineTotal) {
                throw InvalidOrderDocumentException()
            }
            OrderItemSnapshot(productId, name, imageUrl, price, quantity, lineTotal)
        }
        val calculatedTotal = try {
            items.fold(0L) { subtotal, item ->
                Math.addExact(subtotal, item.lineTotal)
            }
        } catch (exception: ArithmeticException) {
            throw InvalidOrderDocumentException()
        }
        val subtotalWithShipping = try {
            Math.addExact(subtotal, shippingFee)
        } catch (exception: ArithmeticException) {
            throw InvalidOrderDocumentException()
        }
        val calculatedGrandTotal = try {
            Math.subtractExact(subtotalWithShipping, discount)
        } catch (exception: ArithmeticException) {
            throw InvalidOrderDocumentException()
        }
        if (calculatedTotal != subtotal || discount > subtotalWithShipping || calculatedGrandTotal != total) {
            throw InvalidOrderDocumentException()
        }

        return PurchaseOrder(
            id = id,
            userId = userId,
            customerName = getString("customerName").orEmpty(),
            recipientName = recipientName,
            phone = phone,
            address = address,
            note = getString("note").orEmpty(),
            items = items,
            total = total,
            status = status,
            createdAtMillis = (get("createdAt") as? Timestamp)?.toDate()?.time ?: 0L,
            subtotal = subtotal,
            shippingFee = shippingFee,
            discount = discount,
            paymentMethod = getString("paymentMethod") ?: COD_PAYMENT_METHOD
        )
    }

    private fun DocumentSnapshot.toOrderStatusHistoryEntry(): OrderStatusHistoryEntry {
        val from = OrderStatus.fromValue(
            getString("from") ?: throw InvalidOrderDocumentException()
        ) ?: throw InvalidOrderDocumentException()
        val to = OrderStatus.fromValue(
            getString("to") ?: throw InvalidOrderDocumentException()
        ) ?: throw InvalidOrderDocumentException()
        val changedBy = getString("changedBy")
            ?.takeIf(String::isNotBlank)
            ?: throw InvalidOrderDocumentException()

        return OrderStatusHistoryEntry(
            id = id,
            from = from,
            to = to,
            changedBy = changedBy,
            changedAtMillis = (get("changedAt") as? Timestamp)?.toDate()?.time ?: 0L
        )
    }

    private fun DocumentSnapshot.stockToRestore(): Map<String, Long>? {
        val rawItems = get("items") as? List<*>
            ?: return null
        if (rawItems.isEmpty() || rawItems.size > MAX_ORDER_ITEMS) return null

        val quantities = linkedMapOf<String, Long>()
        rawItems.forEach { rawItem ->
            val item = rawItem as? Map<*, *> ?: return null
            val productId = (item["productId"] as? String)
                ?.takeIf { it.matches(PRODUCT_ID_PATTERN) }
                ?: return null
            val quantity = (item["quantity"] as? Number)?.toLong()
                ?.takeIf { it in 1..MAX_QUANTITY }
                ?: return null
            quantities[productId] = try {
                Math.addExact(quantities[productId] ?: 0L, quantity)
            } catch (exception: ArithmeticException) {
                return null
            }
        }
        return quantities
    }

    private fun mapReadError(exception: FirebaseException): OrderReadError =
        when (exception) {
            is FirebaseFirestoreException -> when (exception.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    OrderReadError.PERMISSION_DENIED
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    OrderReadError.NETWORK
                else -> OrderReadError.UNKNOWN
            }
            is FirebaseNetworkException -> OrderReadError.NETWORK
            else -> OrderReadError.UNKNOWN
        }

    private fun mapFirestoreUpdateError(
        exception: FirebaseFirestoreException
    ): OrderUpdateError =
        when (exception.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                OrderUpdateError.PERMISSION_DENIED
            FirebaseFirestoreException.Code.NOT_FOUND -> OrderUpdateError.NOT_FOUND
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED -> OrderUpdateError.NETWORK
            else -> OrderUpdateError.SERVER
        }

    private fun mapFirestoreCheckoutError(
        exception: FirebaseFirestoreException
    ): CheckoutError =
        when (exception.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                CheckoutError.PERMISSION_DENIED
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED -> CheckoutError.NETWORK
            else -> CheckoutError.UNKNOWN
        }

    private companion object {
        const val TAG = "FirebaseOrderRepository"
        const val USERS_COLLECTION = "users"
        const val PRODUCTS_COLLECTION = "products"
        const val CARTS_COLLECTION = "carts"
        const val CART_ITEMS_COLLECTION = "items"
        const val ORDERS_COLLECTION = "orders"
        const val STATUS_HISTORY_COLLECTION = "statusHistory"
        const val MAX_ORDER_ITEMS = 100
        const val MAX_QUANTITY = 99L
        const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L
        const val MAX_IMAGE_URL_LENGTH = 2_048
        const val MAX_CATEGORY_ID_LENGTH = 100
        const val CUSTOMER_ROLE = "customer"
        const val ADMIN_ROLE = "admin"
        const val COD_PAYMENT_METHOD = "cod"
        const val PENDING_STATUS = "pending"
        const val RESERVING_STATUS = "reserving"
        val PRODUCT_ID_PATTERN = Regex("^[A-Za-z0-9_-]+$")
        val REQUEST_ID_PATTERN = Regex("^[A-Za-z0-9_-]{20,80}$")
        val PHONE_PATTERN = Regex("""^(?:\+?84|0)?[0-9]{9,12}$""")
    }

    private class InvalidOrderDocumentException : Exception()

    private sealed interface ClientOrderOutcome {
        data class Success(val orderId: String, val total: Long) : ClientOrderOutcome
        data class Failure(val error: CheckoutError) : ClientOrderOutcome
    }

    private sealed interface StatusUpdateOutcome {
        data object Success : StatusUpdateOutcome
        data class Failure(val error: OrderUpdateError) : StatusUpdateOutcome
    }

    private data class NormalizedCheckoutDetails(
        val recipientName: String,
        val phone: String,
        val address: String,
        val note: String
    )

    private data class ReservationLine(
        val productId: String,
        val quantity: Long,
        val itemIndex: Int
    )

    private fun deterministicOrderId(userId: String, requestId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$userId:$requestId".toByteArray(StandardCharsets.UTF_8))
        val hash = digest.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
        return "order_$hash"
    }

    private fun CheckoutDetails.normalizedOrNull(): NormalizedCheckoutDetails? {
        val normalizedName = recipientName.trim()
        val rawPhone = phone.trim()
        val normalizedPhone = rawPhone.filterNot { character ->
            character.isWhitespace() || character in "().-"
        }
        val normalizedAddress = address.trim()
        val normalizedNote = note.trim()
        if (
            normalizedName.isEmpty() ||
            normalizedName.length > 100 ||
            rawPhone.length > 20 ||
            !normalizedPhone.matches(PHONE_PATTERN) ||
            normalizedAddress.isEmpty() ||
            normalizedAddress.length > 300 ||
            normalizedNote.length > 500
        ) {
            return null
        }
        return NormalizedCheckoutDetails(
            recipientName = normalizedName,
            phone = normalizedPhone,
            address = normalizedAddress,
            note = normalizedNote
        )
    }

}

internal fun mapCheckoutFunctionError(
    code: String,
    reason: String?
): CheckoutError =
    when (code) {
            "UNAUTHENTICATED" -> CheckoutError.AUTH_REQUIRED
            "INVALID_ARGUMENT" -> CheckoutError.INVALID_DETAILS
            "FAILED_PRECONDITION" ->
                when (reason) {
                    "empty-cart" -> CheckoutError.EMPTY_CART
                    "product-unavailable" -> CheckoutError.PRODUCT_UNAVAILABLE
                    else -> CheckoutError.INVALID_CART
                }
            "RESOURCE_EXHAUSTED" -> CheckoutError.OUT_OF_STOCK
            "NOT_FOUND" -> CheckoutError.PRODUCT_UNAVAILABLE
            "PERMISSION_DENIED" -> CheckoutError.PERMISSION_DENIED
            "UNAVAILABLE",
            "DEADLINE_EXCEEDED" -> CheckoutError.NETWORK
            "INTERNAL" -> CheckoutError.SERVER
            else -> CheckoutError.UNKNOWN
    }

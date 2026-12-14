package com.autoshop.ui.components

import com.autoshop.model.CartLine
import com.autoshop.model.OrderStatus
import com.autoshop.model.PurchaseOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class CustomerNavigationBadgeCountsTest {
    @Test
    fun countsCartQuantitiesAndOnlyOrdersThatStillNeedTracking() {
        val counts = customerNavigationBadgeCounts(
            cartItems = listOf(
                CartLine(productId = "oil", quantity = 2L, product = null),
                CartLine(productId = "filter", quantity = 3L, product = null)
            ),
            orders = listOf(
                order("pending", OrderStatus.PENDING),
                order("shipping", OrderStatus.SHIPPING),
                order("completed", OrderStatus.COMPLETED),
                order("cancelled", OrderStatus.CANCELLED)
            )
        )

        assertEquals(5L, counts.cartItemCount)
        assertEquals(2, counts.openOrderCount)
    }

    @Test
    fun hidesBadgesWhenThereAreNoCartItemsOrTrackableOrders() {
        val counts = customerNavigationBadgeCounts(emptyList(), emptyList())

        assertEquals(0L, counts.cartItemCount)
        assertEquals(0, counts.openOrderCount)
    }

    private fun order(id: String, status: OrderStatus) = PurchaseOrder(
        id = id,
        userId = "customer",
        customerName = "Customer",
        recipientName = "Customer",
        phone = "",
        address = "",
        note = "",
        items = emptyList(),
        total = 0L,
        status = status,
        createdAtMillis = 0L
    )
}

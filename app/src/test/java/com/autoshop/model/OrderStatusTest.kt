package com.autoshop.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrderStatusTest {
    @Test
    fun orderStatusesFollowForwardWorkflowAndAllowPreShippingCancellation() {
        assertEquals(
            listOf(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
            OrderStatus.PENDING.allowedNextStatuses()
        )
        assertEquals(
            listOf(OrderStatus.SHIPPING, OrderStatus.CANCELLED),
            OrderStatus.CONFIRMED.allowedNextStatuses()
        )
        assertEquals(
            listOf(OrderStatus.PAID),
            OrderStatus.SHIPPING.allowedNextStatuses()
        )
        assertEquals(
            listOf(OrderStatus.COMPLETED),
            OrderStatus.PAID.allowedNextStatuses()
        )
        assertEquals(emptyList<OrderStatus>(), OrderStatus.COMPLETED.allowedNextStatuses())
        assertEquals(emptyList<OrderStatus>(), OrderStatus.CANCELLED.allowedNextStatuses())
    }

    @Test
    fun unknownStatusValuesAreRejected() {
        assertNull(OrderStatus.fromValue("refunded"))
        assertEquals(OrderStatus.PENDING, OrderStatus.fromValue("pending"))
    }
}

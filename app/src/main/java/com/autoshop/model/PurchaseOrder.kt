package com.autoshop.model

data class OrderItemSnapshot(
    val productId: String,
    val name: String,
    val imageUrl: String,
    val price: Long,
    val quantity: Long,
    val lineTotal: Long
)

enum class OrderStatus(
    val value: String,
    val label: String
) {
    PENDING("pending", "Chờ xác nhận"),
    CONFIRMED("confirmed", "Đã xác nhận"),
    SHIPPING("shipping", "Đang giao"),
    PAID("paid", "Đã thanh toán"),
    COMPLETED("completed", "Đã giao thành công"),
    CANCELLED("cancelled", "Đã hủy");

    fun allowedNextStatuses(): List<OrderStatus> = when (this) {
        PENDING -> listOf(CONFIRMED, CANCELLED)
        CONFIRMED -> listOf(SHIPPING, CANCELLED)
        SHIPPING -> listOf(PAID)
        PAID -> listOf(COMPLETED)
        COMPLETED,
        CANCELLED -> emptyList()
    }

    companion object {
        fun fromValue(value: String): OrderStatus? =
            entries.firstOrNull { it.value == value }
    }
}

data class PurchaseOrder(
    val id: String,
    val userId: String,
    val customerName: String,
    val recipientName: String,
    val phone: String,
    val address: String,
    val note: String,
    val items: List<OrderItemSnapshot>,
    val total: Long,
    val status: OrderStatus,
    val createdAtMillis: Long,
    val subtotal: Long = total,
    val shippingFee: Long = 0L,
    val discount: Long = 0L,
    val paymentMethod: String = "cod"
)

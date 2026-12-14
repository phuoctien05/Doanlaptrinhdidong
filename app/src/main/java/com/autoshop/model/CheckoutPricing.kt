package com.autoshop.model

data class CheckoutTotals(
    val subtotal: Long,
    val shippingFee: Long,
    val discount: Long = 0L
) {
    val total: Long
        get() = subtotal + shippingFee - discount
}

fun calculateCheckoutTotals(subtotal: Long): CheckoutTotals {
    val shippingFee = if (subtotal >= FREE_SHIPPING_THRESHOLD) 0L else SHIPPING_FEE
    return CheckoutTotals(subtotal = subtotal, shippingFee = shippingFee)
}

const val SHIPPING_FEE = 30_000L
const val FREE_SHIPPING_THRESHOLD = 500_000L
const val MAX_CHECKOUT_PRODUCT_TYPES = 9

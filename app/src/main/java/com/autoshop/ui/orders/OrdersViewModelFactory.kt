package com.autoshop.ui.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.autoshop.repository.OrderRepository

class OrdersViewModelFactory(
    private val userId: String,
    private val isAdmin: Boolean,
    private val canUpdateStatus: Boolean,
    private val orderRepository: OrderRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(OrdersViewModel::class.java)) {
            return OrdersViewModel(
                userId,
                isAdmin,
                canUpdateStatus,
                orderRepository
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}

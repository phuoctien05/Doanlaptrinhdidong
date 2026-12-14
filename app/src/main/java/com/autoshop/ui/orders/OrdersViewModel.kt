package com.autoshop.ui.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autoshop.model.OrderStatus
import com.autoshop.repository.OrderDetailsState
import com.autoshop.repository.OrderFeedState
import com.autoshop.repository.OrderRepository
import com.autoshop.repository.OrderStatusHistoryFeedState
import com.autoshop.repository.OrderUpdateResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OrdersViewModel(
    private val userId: String,
    private val isAdmin: Boolean,
    private val canUpdateStatus: Boolean,
    private val orderRepository: OrderRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(OrdersUiState())
    val uiState = _uiState.asStateFlow()
    private var feedObservation: Job? = null
    private var detailsObservation: Job? = null
    private var historyObservation: Job? = null
    private var observedOrderId: String? = null

    init {
        observeOrders()
    }

    fun observeOrder(orderId: String) {
        val historyIsObserved = !isAdmin || historyObservation?.isActive == true
        if (
            observedOrderId == orderId &&
            detailsObservation?.isActive == true &&
            historyIsObserved
        ) return
        observedOrderId = orderId
        detailsObservation?.cancel()
        historyObservation?.cancel()
        _uiState.update {
            it.copy(
                details = OrderDetailsState.Loading,
                statusHistory = OrderStatusHistoryFeedState.Loading
            )
        }
        detailsObservation = viewModelScope.launch {
            orderRepository.observeOrder(orderId).collect { state ->
                _uiState.update { it.copy(details = state) }
            }
        }
        if (isAdmin) {
            historyObservation = viewModelScope.launch {
                orderRepository.observeOrderStatusHistory(orderId).collect { state ->
                    _uiState.update { it.copy(statusHistory = state) }
                }
            }
        } else {
            historyObservation = null
            _uiState.update {
                it.copy(statusHistory = OrderStatusHistoryFeedState.Success(emptyList()))
            }
        }
    }

    fun retryOrders() {
        observeOrders()
    }

    fun retryOrder(orderId: String) {
        detailsObservation?.cancel()
        historyObservation?.cancel()
        observedOrderId = null
        observeOrder(orderId)
    }

    fun updateStatus(orderId: String, status: OrderStatus) {
        if (!canUpdateStatus || _uiState.value.isUpdatingStatus) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isUpdatingStatus = true, updateError = null, statusUpdated = false)
            }
            when (val result = orderRepository.updateStatus(orderId, status)) {
                OrderUpdateResult.Success -> _uiState.update {
                    it.copy(isUpdatingStatus = false, statusUpdated = true)
                }
                is OrderUpdateResult.Failure -> _uiState.update {
                    it.copy(
                        isUpdatingStatus = false,
                        updateError = result.error,
                        statusUpdated = false
                    )
                }
            }
        }
    }

    private fun observeOrders() {
        feedObservation?.cancel()
        feedObservation = viewModelScope.launch {
            val feed = if (isAdmin) {
                orderRepository.observeAdminOrders()
            } else {
                orderRepository.observeCustomerOrders(userId)
            }
            feed.collect { state ->
                _uiState.update { it.copy(feed = state) }
            }
        }
    }
}

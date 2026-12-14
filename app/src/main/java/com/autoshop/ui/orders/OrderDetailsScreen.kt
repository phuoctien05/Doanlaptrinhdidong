package com.autoshop.ui.orders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.OrderItemSnapshot
import com.autoshop.model.OrderStatus
import com.autoshop.repository.OrderDetailsState
import com.autoshop.repository.OrderStatusHistoryFeedState
import com.autoshop.repository.OrderUpdateError
import com.autoshop.ui.components.AutoShopBrandLogo
import com.autoshop.ui.components.AutoShopErrorState
import com.autoshop.ui.components.AutoShopLoadingState
import com.autoshop.ui.components.CustomerBottomNavigation
import com.autoshop.ui.components.CustomerTab
import com.autoshop.ui.components.ProductImage
import com.autoshop.ui.components.formatPrice
import com.autoshop.ui.customer.viewmodel.ProductReviewsViewModel
import com.autoshop.ui.theme.AutoShopError
import com.autoshop.ui.theme.AutoShopSpacing
import com.autoshop.ui.theme.AutoShopSuccess

@Composable
fun OrderDetailsScreen(
    orderId: String,
    isAdmin: Boolean,
    viewModel: OrdersViewModel,
    onBack: () -> Unit,
    reviewsViewModel: ProductReviewsViewModel? = null,
    onOpenHome: () -> Unit = {},
    onOpenCatalog: () -> Unit = {},
    onOpenCart: () -> Unit = {},
    onOpenOrders: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    canUpdateStatus: Boolean = isAdmin
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reviewsState = reviewsViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    var showCancelConfirmation by rememberSaveable(orderId) { mutableStateOf(false) }
    var statusToConfirm by rememberSaveable(orderId) { mutableStateOf<OrderStatus?>(null) }

    LaunchedEffect(orderId) {
        viewModel.observeOrder(orderId)
    }
    LaunchedEffect(orderId, isAdmin) {
        if (!isAdmin) reviewsViewModel?.observeOrderReviews(orderId)
    }

    statusToConfirm?.let { nextStatus ->
        AlertDialog(
            onDismissRequest = {
                if (!state.isUpdatingStatus) statusToConfirm = null
            },
            title = {
                Text(
                    when (nextStatus) {
                        OrderStatus.CONFIRMED -> "Xác nhận đơn hàng?"
                        OrderStatus.SHIPPING -> "Chuyển đơn sang đang giao?"
                        OrderStatus.PAID -> "Xác nhận đã thanh toán?"
                        OrderStatus.COMPLETED -> "Xác nhận giao thành công?"
                        OrderStatus.CANCELLED -> "Hủy đơn hàng?"
                        OrderStatus.PENDING -> "Cập nhật trạng thái?"
                    }
                )
            },
            text = {
                Text(
                    when (nextStatus) {
                        OrderStatus.CONFIRMED ->
                            "Đơn sẽ chuyển sang trạng thái đã xác nhận."
                        OrderStatus.SHIPPING ->
                            "Hãy xác nhận đơn đã được bàn giao cho đơn vị vận chuyển."
                        OrderStatus.PAID ->
                            "Xác nhận đơn hàng đã được thanh toán."
                        OrderStatus.COMPLETED ->
                            "Chỉ xác nhận khi khách đã nhận được đơn hàng."
                        OrderStatus.CANCELLED ->
                            "Đơn sẽ bị hủy và tồn kho được hoàn lại."
                        OrderStatus.PENDING ->
                            "Không thể chuyển đơn hàng về trạng thái chờ xác nhận."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        statusToConfirm = null
                        viewModel.updateStatus(orderId, nextStatus)
                    },
                    enabled = !state.isUpdatingStatus
                ) {
                    Text(if (state.isUpdatingStatus) "Đang xử lý..." else "Xác nhận")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { statusToConfirm = null },
                    enabled = !state.isUpdatingStatus
                ) {
                    Text("Quay lại")
                }
            }
        )
    }

    if (showCancelConfirmation) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isUpdatingStatus) showCancelConfirmation = false
            },
            title = { Text("Hủy đơn hàng?") },
            text = {
                Text(
                    "Hệ thống sẽ hủy đơn và hoàn lại tồn kho trong giao dịch máy chủ. " +
                        "Backend hiện không lưu lý do hủy."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirmation = false
                        viewModel.updateStatus(orderId, OrderStatus.CANCELLED)
                    },
                    enabled = !state.isUpdatingStatus
                ) {
                    Text(if (state.isUpdatingStatus) "Đang xử lý..." else "Xác nhận hủy")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCancelConfirmation = false },
                    enabled = !state.isUpdatingStatus
                ) {
                    Text("Giữ đơn hàng")
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!isAdmin) {
                CustomerBottomNavigation(
                    selectedTab = CustomerTab.ORDERS,
                    onHomeClick = onOpenHome,
                    onCatalogClick = onOpenCatalog,
                    onCartClick = onOpenCart,
                    onOrdersClick = onOpenOrders,
                    onAccountClick = onOpenProfile
                )
            }
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AutoShopSpacing.large, vertical = AutoShopSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            if (isAdmin) {
                TextButton(onClick = onBack) { Text("← Quay lại danh sách") }
            } else {
                AutoShopBrandLogo(compact = true)
            }
            Text(
                "Chi tiết đơn hàng",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            when (val details = state.details) {
                OrderDetailsState.Loading -> AutoShopLoadingState(
                    "Đang tải chi tiết đơn hàng..."
                )
                is OrderDetailsState.Failure -> AutoShopErrorState(
                    message = orderReadErrorMessage(details.error),
                    onRetry = { viewModel.retryOrder(orderId) },
                    retryLabel = "Tải lại đơn hàng"
                )
                is OrderDetailsState.Success -> {
                    val order = details.order
                    OrderHeader(
                        orderId = order.id,
                        createdAtMillis = order.createdAtMillis,
                        status = order.status
                    )

                    if (!isAdmin) {
                        OrderTimeline(order.status)
                    }

                    DetailsSection(title = "Thông tin người nhận") {
                        DetailValue("Họ và tên", order.recipientName)
                        DetailValue("Số điện thoại", order.phone)
                        DetailValue("Địa chỉ", order.address)
                        DetailValue(
                            "Ghi chú",
                            order.note.ifBlank { "Không có ghi chú" }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
                        Text("Sản phẩm", style = MaterialTheme.typography.titleMedium)
                        order.items.forEach { item -> OrderItemCard(item) }
                    }

                    if (!isAdmin && order.status != OrderStatus.CANCELLED) {
                        if (
                            order.status == OrderStatus.COMPLETED &&
                            reviewsViewModel != null &&
                            reviewsState != null
                        ) {
                            CustomerOrderReviewSection(
                                order = order,
                                state = reviewsState.orderReviews,
                                viewModel = reviewsViewModel
                            )
                        } else if (order.status != OrderStatus.COMPLETED) {
                            DetailsSection(title = "Đánh giá sản phẩm") {
                                Text(
                                    "Bạn có thể đánh giá sau khi đơn hàng được giao thành công.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    DetailsSection(title = "Thanh toán") {
                        DetailValue("Phương thức", paymentMethodLabel(order.paymentMethod))
                        DetailValue("Tiền hàng", formatPrice(order.subtotal))
                        DetailValue(
                            "Phí vận chuyển",
                            if (order.shippingFee == 0L) {
                                "Miễn phí"
                            } else {
                                formatPrice(order.shippingFee)
                            }
                        )
                        if (order.discount > 0L) {
                            DetailValue("Giảm giá", "-${formatPrice(order.discount)}")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Tổng tiền",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                formatPrice(order.total),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isAdmin) {
                        StatusHistorySection(
                            state = state.statusHistory,
                            onRetry = { viewModel.retryOrder(orderId) }
                        )
                        if (canUpdateStatus) {
                            AdminStatusActions(
                                orderId = orderId,
                                status = order.status,
                                isUpdating = state.isUpdatingStatus,
                                statusUpdated = state.statusUpdated,
                                updateError = state.updateError,
                                onUpdate = { _, nextStatus ->
                                    statusToConfirm = nextStatus
                                },
                                onRequestCancel = { showCancelConfirmation = true }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusHistorySection(
    state: OrderStatusHistoryFeedState,
    onRetry: () -> Unit
) {
    DetailsSection(title = "Lịch sử trạng thái") {
        when (state) {
            OrderStatusHistoryFeedState.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Text("Đang tải lịch sử...")
            }
            is OrderStatusHistoryFeedState.Failure -> {
                Text(
                    orderReadErrorMessage(state.error),
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onRetry) {
                    Text("Tải lại lịch sử")
                }
            }
            is OrderStatusHistoryFeedState.Success -> {
                if (state.entries.isEmpty()) {
                    Text(
                        "Chưa có lần cập nhật trạng thái nào.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.entries.forEachIndexed { index, entry ->
                        if (index > 0) {
                            androidx.compose.material3.HorizontalDivider()
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OrderStatusBadge(entry.from)
                                Text("→", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OrderStatusBadge(entry.to)
                            }
                            Text(
                                "Người thực hiện (UID): ${entry.changedBy}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Thời điểm: ${formatOrderTime(entry.changedAtMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderHeader(
    orderId: String,
    createdAtMillis: Long,
    status: OrderStatus
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
            ) {
                Text(
                    "Mã đơn #$orderId",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                OrderStatusBadge(status)
            }
            Text(
                "Ngày tạo: ${formatOrderTime(createdAtMillis)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OrderTimeline(status: OrderStatus) {
    if (status == OrderStatus.CANCELLED) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Row(
                modifier = Modifier.padding(AutoShopSpacing.large),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = null,
                    tint = AutoShopError
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Đơn hàng đã bị hủy",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        "Đơn hàng này không tiếp tục qua các bước giao hàng.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
        return
    }

    val steps = listOf(
        OrderStatus.PENDING,
        OrderStatus.CONFIRMED,
        OrderStatus.SHIPPING,
        OrderStatus.PAID,
        OrderStatus.COMPLETED
    )
    val currentStep = steps.indexOf(status)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            Text("Tiến trình đơn hàng", style = MaterialTheme.typography.titleMedium)
            steps.forEachIndexed { index, step ->
                TimelineStep(
                    label = step.label,
                    index = index,
                    currentStep = currentStep,
                    isLast = index == steps.lastIndex
                )
            }
        }
    }
}

@Composable
private fun TimelineStep(
    label: String,
    index: Int,
    currentStep: Int,
    isLast: Boolean
) {
    val isComplete = index < currentStep
    val isCurrent = index == currentStep
    val markerColor = when {
        isComplete -> AutoShopSuccess
        isCurrent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                modifier = Modifier.size(28.dp),
                shape = CircleShape,
                color = markerColor.copy(alpha = if (isCurrent || isComplete) 1f else 0.18f),
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isComplete) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(MaterialTheme.colorScheme.onPrimary, CircleShape)
                        )
                    }
                }
            }
            if (!isLast) {
                Spacer(
                    modifier = Modifier
                        .width(2.dp)
                        .height(28.dp)
                        .background(
                            if (isComplete) AutoShopSuccess else MaterialTheme.colorScheme.outline
                        )
                )
            }
        }
        Column(
            modifier = Modifier.padding(top = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                style = if (isCurrent) {
                    MaterialTheme.typography.titleSmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = if (index <= currentStep) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                when {
                    isCurrent -> "Trạng thái hiện tại"
                    isComplete -> "Đã hoàn thành"
                    else -> "Đang chờ"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun DetailsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun DetailValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun OrderItemCard(item: OrderItemSnapshot) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AutoShopSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProductImage(
                imageUrl = item.imageUrl,
                contentDescription = item.name,
                modifier = Modifier.size(76.dp),
                contentScale = ContentScale.Crop
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(item.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${item.quantity} × ${formatPrice(item.price)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Đơn giá tại thời điểm đặt: ${formatPrice(item.price)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Thành tiền: ${formatPrice(item.lineTotal)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun AdminStatusActions(
    orderId: String,
    status: OrderStatus,
    isUpdating: Boolean,
    statusUpdated: Boolean,
    updateError: OrderUpdateError?,
    onUpdate: (String, OrderStatus) -> Unit,
    onRequestCancel: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
        if (statusUpdated) {
            Text("Đã cập nhật trạng thái đơn hàng.", color = AutoShopSuccess)
        }
        updateError?.let { error ->
            Text(updateErrorMessage(error), color = MaterialTheme.colorScheme.error)
        }
        if (status.allowedNextStatuses().isNotEmpty()) {
            Text("Cập nhật trạng thái", style = MaterialTheme.typography.titleMedium)
            status.allowedNextStatuses().forEach { nextStatus ->
                Button(
                    onClick = {
                        if (nextStatus == OrderStatus.CANCELLED) {
                            onRequestCancel()
                        } else {
                            onUpdate(orderId, nextStatus)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isUpdating
                ) {
                    if (isUpdating) {
                        CircularProgressIndicator()
                    } else {
                        Text(statusActionLabel(nextStatus))
                    }
                }
            }
        }
    }
}

private fun statusActionLabel(status: OrderStatus): String =
    when (status) {
        OrderStatus.CONFIRMED -> "Xác nhận đơn"
        OrderStatus.SHIPPING -> "Chuyển sang đang giao"
        OrderStatus.PAID -> "Đánh dấu đã thanh toán"
        OrderStatus.COMPLETED -> "Đánh dấu giao thành công"
        OrderStatus.CANCELLED -> "Hủy đơn hàng"
        OrderStatus.PENDING -> "Chờ xác nhận"
    }

private fun updateErrorMessage(error: OrderUpdateError): String =
    when (error) {
        OrderUpdateError.AUTH_REQUIRED -> "Phiên đăng nhập hết hạn. Hãy đăng nhập lại."
        OrderUpdateError.PERMISSION_DENIED -> "Chỉ Admin mới được cập nhật trạng thái đơn."
        OrderUpdateError.NOT_FOUND -> "Không tìm thấy đơn hàng."
        OrderUpdateError.INVALID_TRANSITION ->
            "Không thể chuyển đơn hàng sang trạng thái này."
        OrderUpdateError.NETWORK -> "Lỗi kết nối. Hãy thử lại."
        OrderUpdateError.SERVER -> "Máy chủ chưa thể cập nhật đơn hàng."
        OrderUpdateError.UNKNOWN -> "Đã xảy ra lỗi khi cập nhật đơn hàng."
    }

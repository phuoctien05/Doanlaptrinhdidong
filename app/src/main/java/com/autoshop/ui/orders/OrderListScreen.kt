package com.autoshop.ui.orders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.OrderStatus
import com.autoshop.model.PurchaseOrder
import com.autoshop.repository.OrderFeedState
import com.autoshop.repository.OrderReadError
import com.autoshop.ui.components.AutoShopBrandLogo
import com.autoshop.ui.components.AutoShopEmptyState
import com.autoshop.ui.components.AutoShopErrorState
import com.autoshop.ui.components.AutoShopLoadingState
import com.autoshop.ui.components.CustomerBottomNavigation
import com.autoshop.ui.components.CustomerTab
import com.autoshop.ui.components.formatPrice
import com.autoshop.ui.theme.AutoShopError
import com.autoshop.ui.theme.AutoShopSpacing
import com.autoshop.ui.theme.AutoShopSuccess
import com.autoshop.ui.theme.AutoShopWarning
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private const val ALL_STATUSES = "all"

@Composable
fun OrderListScreen(
    isAdmin: Boolean,
    viewModel: OrdersViewModel,
    onOrderClick: (String) -> Unit,
    onBack: () -> Unit,
    onOpenHome: () -> Unit = {},
    onOpenCatalog: () -> Unit = {},
    onOpenCart: () -> Unit = {},
    onOpenOrders: () -> Unit = {},
    onOpenProfile: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var searchText by rememberSaveable { mutableStateOf("") }
    var selectedStatus by rememberSaveable { mutableStateOf(ALL_STATUSES) }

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
                .padding(horizontal = AutoShopSpacing.large, vertical = AutoShopSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            if (isAdmin) {
                TextButton(onClick = onBack) { Text("← Quay lại") }
            } else {
                AutoShopBrandLogo(compact = true)
            }
            Text(
                text = if (isAdmin) "Quản lý đơn hàng" else "Lịch sử đơn hàng",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )

            if (isAdmin) {
                val orderCount = (state.feed as? OrderFeedState.Success)?.orders?.size
                Text(
                    text = orderCount?.let { "Tổng số đơn hàng: $it" }
                        ?: "Đang cập nhật tổng số đơn hàng...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tìm mã đơn hoặc tên khách hàng") },
                    singleLine = true
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
                item(key = ALL_STATUSES) {
                    FilterChip(
                        selected = selectedStatus == ALL_STATUSES,
                        onClick = { selectedStatus = ALL_STATUSES },
                        label = { Text("Tất cả") }
                    )
                }
                items(OrderStatus.entries, key = OrderStatus::value) { status ->
                    FilterChip(
                        selected = selectedStatus == status.value,
                        onClick = { selectedStatus = status.value },
                        label = { Text(status.label) }
                    )
                }
            }

            when (val feed = state.feed) {
                OrderFeedState.Loading -> AutoShopLoadingState(
                    "Đang tải đơn hàng...",
                    modifier = Modifier.weight(1f)
                )
                is OrderFeedState.Failure -> AutoShopErrorState(
                    message = orderReadErrorMessage(feed.error),
                    onRetry = viewModel::retryOrders,
                    modifier = Modifier.weight(1f),
                    retryLabel = "Tải lại đơn hàng"
                )
                is OrderFeedState.Success -> {
                    val filteredOrders = feed.orders.filter { order ->
                        val matchesStatus = selectedStatus == ALL_STATUSES ||
                            order.status.value == selectedStatus
                        val query = searchText.trim()
                        val matchesSearch = !isAdmin || query.isBlank() ||
                            order.id.contains(query, ignoreCase = true) ||
                            order.customerName.contains(query, ignoreCase = true) ||
                            order.recipientName.contains(query, ignoreCase = true) ||
                            order.phone.contains(query, ignoreCase = true)
                        matchesStatus && matchesSearch
                    }
                    if (filteredOrders.isEmpty()) {
                        AutoShopEmptyState(
                            title = if (feed.orders.isEmpty()) {
                                if (isAdmin) "Chưa có đơn hàng" else "Bạn chưa có đơn hàng"
                            } else {
                                "Không tìm thấy đơn hàng"
                            },
                            message = if (feed.orders.isEmpty()) {
                                "Đơn hàng của bạn sẽ hiển thị tại đây sau khi đặt mua."
                            } else {
                                "Thử chọn trạng thái khác để xem thêm đơn hàng."
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
                        ) {
                            items(filteredOrders, key = PurchaseOrder::id) { order ->
                                OrderSummaryCard(
                                    order = order,
                                    showReviewAction = !isAdmin &&
                                        order.status == OrderStatus.COMPLETED,
                                    onClick = { onOrderClick(order.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderSummaryCard(
    order: PurchaseOrder,
    showReviewAction: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
                    "Mã đơn #${order.id}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                OrderStatusBadge(order.status)
            }
            Text(
                "Ngày tạo: ${formatOrderTime(order.createdAtMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Thanh toán: ${paymentMethodLabel(order.paymentMethod)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Khách hàng: ${order.customerName.ifBlank { order.recipientName }}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${order.items.sumOf { it.quantity }} sản phẩm",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    formatPrice(order.total),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClick) {
                    Text("Xem chi tiết")
                }
                if (showReviewAction) {
                    TextButton(onClick = onClick) {
                        Text("Đánh giá sản phẩm")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OrderStatusBadge(status: OrderStatus) {
    val statusColor = statusColor(status)
    Surface(
        color = statusColor.copy(alpha = 0.12f),
        contentColor = statusColor,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            status.label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun statusColor(status: OrderStatus) = when (status) {
    OrderStatus.PENDING -> AutoShopWarning
    OrderStatus.CONFIRMED,
    OrderStatus.SHIPPING,
    OrderStatus.PAID -> MaterialTheme.colorScheme.primary
    OrderStatus.COMPLETED -> AutoShopSuccess
    OrderStatus.CANCELLED -> AutoShopError
}

internal fun orderReadErrorMessage(error: OrderReadError): String =
    when (error) {
        OrderReadError.NOT_FOUND -> "Không tìm thấy đơn hàng."
        OrderReadError.PERMISSION_DENIED ->
            "Bạn không có quyền xem các đơn hàng này. Hãy kiểm tra Firestore Rules."
        OrderReadError.NETWORK -> "Lỗi kết nối mạng khi tải đơn hàng."
        OrderReadError.INVALID_ORDER_DATA -> "Dữ liệu đơn hàng không hợp lệ."
        OrderReadError.UNKNOWN -> "Đã xảy ra lỗi khi tải đơn hàng."
    }

internal fun formatOrderTime(timestampMillis: Long): String =
    if (timestampMillis <= 0L) {
        "Đang cập nhật"
    } else {
        DateFormat.getDateTimeInstance(
            DateFormat.MEDIUM,
            DateFormat.SHORT,
            Locale.forLanguageTag("vi-VN")
        ).format(Date(timestampMillis))
    }

internal fun paymentMethodLabel(paymentMethod: String): String =
    when (paymentMethod) {
        "cod" -> "COD · Thanh toán khi nhận hàng"
        else -> paymentMethod
    }

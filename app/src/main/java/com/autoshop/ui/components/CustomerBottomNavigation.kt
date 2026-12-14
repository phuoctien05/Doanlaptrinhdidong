package com.autoshop.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.autoshop.model.CartLine
import com.autoshop.model.OrderStatus
import com.autoshop.model.PurchaseOrder

enum class CustomerTab {
    HOME,
    CATALOG,
    CART,
    ORDERS,
    ACCOUNT
}

internal data class CustomerNavigationBadgeCounts(
    val cartItemCount: Long = 0L,
    val openOrderCount: Int = 0
)

internal val LocalCustomerNavigationBadgeCounts =
    compositionLocalOf { CustomerNavigationBadgeCounts() }

internal fun customerNavigationBadgeCounts(
    cartItems: List<CartLine>,
    orders: List<PurchaseOrder>
): CustomerNavigationBadgeCounts = CustomerNavigationBadgeCounts(
    cartItemCount = cartItems.sumOf(CartLine::quantity),
    openOrderCount = orders.count {
        it.status != OrderStatus.COMPLETED && it.status != OrderStatus.CANCELLED
    }
)

@Composable
fun CustomerBottomNavigation(
    selectedTab: CustomerTab,
    onHomeClick: () -> Unit,
    onCatalogClick: () -> Unit,
    onCartClick: () -> Unit,
    onOrdersClick: () -> Unit,
    onAccountClick: () -> Unit
) {
    val badgeCounts = LocalCustomerNavigationBadgeCounts.current
    NavigationBar {
        NavigationBarItem(
            selected = selectedTab == CustomerTab.HOME,
            onClick = onHomeClick,
            icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
            label = { Text("Trang chủ") }
        )
        NavigationBarItem(
            selected = selectedTab == CustomerTab.CATALOG,
            onClick = onCatalogClick,
            icon = { Icon(Icons.Outlined.Category, contentDescription = null) },
            label = { Text("Sản phẩm") }
        )
        NavigationBarItem(
            selected = selectedTab == CustomerTab.CART,
            onClick = onCartClick,
            icon = {
                NavigationIconWithBadge(
                    imageVector = Icons.Outlined.ShoppingCart,
                    count = badgeCounts.cartItemCount
                )
            },
            label = { Text("Giỏ hàng") }
        )
        NavigationBarItem(
            selected = selectedTab == CustomerTab.ORDERS,
            onClick = onOrdersClick,
            icon = {
                NavigationIconWithBadge(
                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                    count = badgeCounts.openOrderCount.toLong()
                )
            },
            label = { Text("Đơn hàng") }
        )
        NavigationBarItem(
            selected = selectedTab == CustomerTab.ACCOUNT,
            onClick = onAccountClick,
            icon = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) },
            label = { Text("Tài khoản") }
        )
    }
}

@Composable
private fun NavigationIconWithBadge(imageVector: ImageVector, count: Long) {
    BadgedBox(
        badge = {
            if (count > 0L) {
                Badge { Text(count.toString()) }
            }
        }
    ) {
        Icon(imageVector, contentDescription = null)
    }
}

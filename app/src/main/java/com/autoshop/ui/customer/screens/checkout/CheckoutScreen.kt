package com.autoshop.ui.customer.screens.checkout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.CartLine
import com.autoshop.model.CheckoutDetails
import com.autoshop.model.MAX_CHECKOUT_PRODUCT_TYPES
import com.autoshop.model.UserProfile
import com.autoshop.model.calculateCartTotal
import com.autoshop.model.calculateCheckoutTotals
import com.autoshop.repository.CartError
import com.autoshop.repository.CheckoutError
import com.autoshop.ui.components.AutoShopBrandLogo
import com.autoshop.ui.components.AutoShopEmptyState
import com.autoshop.ui.components.AutoShopLoadingState
import com.autoshop.ui.components.CustomerBottomNavigation
import com.autoshop.ui.components.CustomerTab
import com.autoshop.ui.components.ProductImage
import com.autoshop.ui.components.formatPrice
import com.autoshop.ui.customer.viewmodel.CartViewModel
import com.autoshop.ui.customer.viewmodel.CheckoutViewModel
import com.autoshop.ui.theme.AutoShopSpacing

@Composable
fun CheckoutScreen(
    profile: UserProfile,
    cartViewModel: CartViewModel,
    checkoutViewModel: CheckoutViewModel,
    onContinueShopping: () -> Unit,
    onViewOrder: (String) -> Unit,
    onBack: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenCart: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val cartState by cartViewModel.uiState.collectAsStateWithLifecycle()
    val checkoutState by checkoutViewModel.uiState.collectAsStateWithLifecycle()
    val order = checkoutState.placedOrder
    var recipientName by rememberSaveable(profile.uid) { mutableStateOf(profile.fullName) }
    var phone by rememberSaveable(profile.uid) { mutableStateOf(profile.phone) }
    var addressLine by rememberSaveable(profile.uid) { mutableStateOf(profile.address.line) }
    var ward by rememberSaveable(profile.uid) { mutableStateOf(profile.address.ward) }
    var district by rememberSaveable(profile.uid) { mutableStateOf(profile.address.district) }
    var city by rememberSaveable(profile.uid) { mutableStateOf(profile.address.city) }
    var note by rememberSaveable(profile.uid) { mutableStateOf("") }
    var showValidation by rememberSaveable(profile.uid) { mutableStateOf(false) }

    val addressParts = listOf(addressLine, ward, district, city)
    val readyToPlace = !cartState.isLoading &&
        !cartState.isMutating &&
        cartState.error == null &&
        cartState.items.isNotEmpty() &&
        cartState.items.size <= MAX_CHECKOUT_PRODUCT_TYPES &&
        cartState.items.all(CartLine::isAvailable)
    val detailsValid = recipientName.isNotBlank() &&
        phone.isNotBlank() &&
        addressParts.all(String::isNotBlank)
    val canSubmit = readyToPlace && !checkoutState.isSubmitting

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (order == null) {
                CustomerBottomNavigation(
                    selectedTab = CustomerTab.CART,
                    onHomeClick = onOpenHome,
                    onCatalogClick = onOpenCatalog,
                    onCartClick = onOpenCart,
                    onOrdersClick = onOpenOrders,
                    onAccountClick = onOpenProfile
                )
            }
        }
    ) { contentPadding ->
        if (order != null) {
            OrderSuccessContent(
                orderId = order.orderId,
                total = order.total,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                onViewOrder = { onViewOrder(order.orderId) },
                onContinueShopping = onContinueShopping
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AutoShopSpacing.large, vertical = AutoShopSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
            ) {
                TextButton(
                    onClick = onBack,
                    enabled = !checkoutState.isSubmitting
                ) {
                    Text("← Quay lại giỏ hàng")
                }
                AutoShopBrandLogo(compact = true)
                Text(
                    "Thanh toán",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                checkoutState.error?.let { error ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Text(
                            checkoutErrorMessage(error),
                            modifier = Modifier.padding(AutoShopSpacing.medium),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                if (cartState.isLoading) {
                    AutoShopLoadingState("Đang kiểm tra giỏ hàng...")
                } else if (cartState.error != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(AutoShopSpacing.medium),
                            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
                        ) {
                            Text(
                                cartErrorMessage(cartState.error),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = cartViewModel::retry,
                                enabled = !checkoutState.isSubmitting
                            ) {
                                Text("Tải lại giỏ hàng")
                            }
                        }
                    }
                } else if (cartState.items.isEmpty()) {
                    AutoShopEmptyState(
                        title = "Giỏ hàng đang trống",
                        message = "Thêm sản phẩm vào giỏ trước khi đặt hàng.",
                        actionLabel = "Tiếp tục mua sắm",
                        onAction = onContinueShopping
                    )
                } else if (cartState.items.size > MAX_CHECKOUT_PRODUCT_TYPES) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(AutoShopSpacing.medium),
                            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
                        ) {
                            Text(
                                "Mỗi đơn hàng tối đa $MAX_CHECKOUT_PRODUCT_TYPES loại sản phẩm. " +
                                    "Hãy chia giỏ hàng thành nhiều đơn.",
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onBack) {
                                Text("Quay lại giỏ hàng")
                            }
                        }
                    }
                } else {
                    RecipientSection(
                        recipientName = recipientName,
                        onRecipientNameChange = { recipientName = it },
                        phone = phone,
                        onPhoneChange = { phone = it },
                        addressLine = addressLine,
                        onAddressLineChange = { addressLine = it },
                        ward = ward,
                        onWardChange = { ward = it },
                        district = district,
                        onDistrictChange = { district = it },
                        city = city,
                        onCityChange = { city = it },
                        enabled = !checkoutState.isSubmitting,
                        showValidation = showValidation
                    )

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Ghi chú đơn hàng (không bắt buộc)") },
                        minLines = 2,
                        maxLines = 4,
                        enabled = !checkoutState.isSubmitting
                    )

                    CheckoutOrderSummary(cartState.items)
                    CodPaymentCard()

                    if (checkoutState.isSubmitting) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(AutoShopSpacing.medium),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Text(
                                    "Đơn hàng đang được xử lý. Vui lòng không bấm lại.",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            showValidation = true
                            if (detailsValid) {
                                checkoutViewModel.placeOrder(
                                    CheckoutDetails(
                                        recipientName = recipientName.trim(),
                                        phone = phone.trim(),
                                        address = addressParts
                                            .map(String::trim)
                                            .filter(String::isNotBlank)
                                            .joinToString(", "),
                                        note = note.trim()
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = canSubmit
                    ) {
                        if (checkoutState.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Đặt hàng")
                        }
                    }
                    Text(
                        "Giá và tồn kho được xác minh khi đặt hàng.",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipientSection(
    recipientName: String,
    onRecipientNameChange: (String) -> Unit,
    phone: String,
    onPhoneChange: (String) -> Unit,
    addressLine: String,
    onAddressLineChange: (String) -> Unit,
    ward: String,
    onWardChange: (String) -> Unit,
    district: String,
    onDistrictChange: (String) -> Unit,
    city: String,
    onCityChange: (String) -> Unit,
    enabled: Boolean,
    showValidation: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            Text("Thông tin người nhận", style = MaterialTheme.typography.titleMedium)
            RequiredTextField(
                value = recipientName,
                onValueChange = onRecipientNameChange,
                label = "Họ và tên",
                enabled = enabled,
                showError = showValidation && recipientName.isBlank(),
                errorMessage = "Vui lòng nhập họ tên người nhận."
            )
            RequiredTextField(
                value = phone,
                onValueChange = onPhoneChange,
                label = "Số điện thoại",
                enabled = enabled,
                keyboardType = KeyboardType.Phone,
                showError = showValidation && phone.isBlank(),
                errorMessage = "Vui lòng nhập số điện thoại."
            )
            RequiredTextField(
                value = addressLine,
                onValueChange = onAddressLineChange,
                label = "Địa chỉ",
                enabled = enabled,
                showError = showValidation && addressLine.isBlank(),
                errorMessage = "Vui lòng nhập địa chỉ."
            )
            RequiredTextField(
                value = ward,
                onValueChange = onWardChange,
                label = "Phường/Xã",
                enabled = enabled,
                showError = showValidation && ward.isBlank(),
                errorMessage = "Vui lòng nhập phường/xã."
            )
            RequiredTextField(
                value = district,
                onValueChange = onDistrictChange,
                label = "Quận/Huyện",
                enabled = enabled,
                showError = showValidation && district.isBlank(),
                errorMessage = "Vui lòng nhập quận/huyện."
            )
            RequiredTextField(
                value = city,
                onValueChange = onCityChange,
                label = "Tỉnh/Thành phố",
                enabled = enabled,
                showError = showValidation && city.isBlank(),
                errorMessage = "Vui lòng nhập tỉnh/thành phố."
            )
        }
    }
}

@Composable
private fun RequiredTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    showError: Boolean,
    errorMessage: String,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = showError,
        supportingText = if (showError) {
            { Text(errorMessage) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Next
        )
    )
}

@Composable
private fun CheckoutOrderSummary(items: List<CartLine>) {
    val totalItems = items.sumOf(CartLine::quantity)
    val totals = calculateCheckoutTotals(calculateCartTotal(items))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            Text("Đơn hàng", style = MaterialTheme.typography.titleMedium)
            items.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
                ) {
                    ProductImage(
                        imageUrl = line.product?.imageUrl.orEmpty(),
                        contentDescription = line.product?.name ?: "Sản phẩm",
                        modifier = Modifier.size(56.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            line.product?.name ?: "Sản phẩm không còn kinh doanh",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                        Text(
                            "${line.quantity} × ${
                                line.product?.let { formatPrice(it.price) } ?: "—"
                            }",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        formatPrice(line.lineTotal),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
            SummaryRow("Tổng số sản phẩm", totalItems.toString())
            SummaryRow("Tiền hàng", formatPrice(totals.subtotal))
            SummaryRow(
                "Phí vận chuyển",
                if (totals.shippingFee == 0L) "Miễn phí" else formatPrice(totals.shippingFee)
            )
            SummaryRow("Tổng thanh toán", formatPrice(totals.total), emphasized = true)
            Text(
                if (totals.shippingFee == 0L) {
                    "Đơn hàng được miễn phí vận chuyển từ 500.000đ."
                } else {
                    "Thêm ${formatPrice(500_000L - totals.subtotal)} để được miễn phí vận chuyển."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CodPaymentCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Phương thức thanh toán",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                "COD · Thanh toán khi nhận hàng",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                "Bạn thanh toán cho đơn vị giao hàng khi nhận sản phẩm.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun OrderSuccessContent(
    orderId: String,
    total: Long,
    modifier: Modifier = Modifier,
    onViewOrder: () -> Unit,
    onContinueShopping: () -> Unit
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AutoShopSpacing.large, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Outlined.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(76.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            "Đặt hàng thành công",
            modifier = Modifier.padding(top = AutoShopSpacing.medium),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            "Đơn hàng của bạn đã được tiếp nhận. Bạn sẽ thanh toán khi nhận hàng.",
            modifier = Modifier.padding(top = AutoShopSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AutoShopSpacing.large)
        ) {
            Column(
                modifier = Modifier.padding(AutoShopSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
            ) {
                SummaryRow("Mã đơn hàng", orderId)
                SummaryRow("Tổng tiền", formatPrice(total), emphasized = true)
                Text(
                    "Thanh toán: COD",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Button(
            onClick = onViewOrder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Xem đơn hàng")
        }
        TextButton(
            onClick = onContinueShopping,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Tiếp tục mua sắm")
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, emphasized: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = if (emphasized) {
                MaterialTheme.typography.titleSmall
            } else {
                MaterialTheme.typography.bodyMedium
            }
        )
        Text(
            value,
            style = if (emphasized) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = if (emphasized) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

private fun checkoutErrorMessage(error: CheckoutError): String =
    when (error) {
        CheckoutError.AUTH_REQUIRED -> "Phiên đăng nhập hết hạn. Vui lòng đăng nhập lại."
        CheckoutError.INVALID_DETAILS -> "Thông tin người nhận không hợp lệ. Hãy kiểm tra lại."
        CheckoutError.EMPTY_CART -> "Giỏ hàng đang trống."
        CheckoutError.INVALID_CART ->
            "Dữ liệu giỏ hàng hoặc sản phẩm đã thay đổi. Hãy tải lại giỏ hàng và thử lại."
        CheckoutError.PRODUCT_UNAVAILABLE ->
            "Sản phẩm không còn kinh doanh. Hãy quay lại giỏ hàng."
        CheckoutError.OUT_OF_STOCK ->
            "Sản phẩm không còn đủ tồn kho. Hãy cập nhật số lượng trong giỏ."
        CheckoutError.PERMISSION_DENIED -> "Tài khoản không có quyền đặt hàng."
        CheckoutError.NETWORK -> "Lỗi kết nối. Hãy kiểm tra mạng rồi thử lại."
        CheckoutError.SERVER -> "Máy chủ chưa thể xử lý đơn hàng. Vui lòng thử lại."
        CheckoutError.UNKNOWN -> "Đã xảy ra lỗi khi đặt hàng."
    }

private fun cartErrorMessage(error: CartError?): String =
    when (error) {
        null -> ""
        CartError.INVALID_CART_DATA -> "Dữ liệu giỏ hàng không hợp lệ."
        CartError.PRODUCT_UNAVAILABLE -> "Có sản phẩm không còn kinh doanh."
        CartError.OUT_OF_STOCK -> "Có sản phẩm không đủ tồn kho."
        CartError.PERMISSION_DENIED ->
            "Firebase từ chối đọc giỏ hàng. Hãy kiểm tra Firestore Security Rules."
        CartError.NETWORK -> "Lỗi kết nối mạng khi tải giỏ hàng."
        CartError.UNKNOWN -> "Không thể tải giỏ hàng."
    }

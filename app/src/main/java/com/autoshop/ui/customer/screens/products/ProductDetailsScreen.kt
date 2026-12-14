package com.autoshop.ui.customer.screens.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.Product
import com.autoshop.repository.CartError
import com.autoshop.ui.customer.viewmodel.ProductReviewsViewModel
import com.autoshop.ui.components.AutoShopBrandLogo
import com.autoshop.ui.components.AutoShopEmptyState
import com.autoshop.ui.components.AutoShopLoadingState
import com.autoshop.ui.components.CustomerBottomNavigation
import com.autoshop.ui.components.CustomerTab
import com.autoshop.ui.components.ProductImage
import com.autoshop.ui.components.formatPrice
import com.autoshop.ui.customer.viewmodel.CartViewModel
import com.autoshop.ui.customer.viewmodel.ProductViewModel
import com.autoshop.ui.theme.AutoShopSpacing

@Composable
fun ProductDetailsScreen(
    productId: String,
    productViewModel: ProductViewModel,
    cartViewModel: CartViewModel,
    reviewsViewModel: ProductReviewsViewModel,
    onBack: () -> Unit,
    onBuyNow: (Long) -> Unit,
    onOpenHome: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenCart: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val state by productViewModel.uiState.collectAsStateWithLifecycle()
    val cartState by cartViewModel.uiState.collectAsStateWithLifecycle()
    val reviewsState by reviewsViewModel.uiState.collectAsStateWithLifecycle()
    val product = state.products.firstOrNull { it.id == productId }
    val categoryName = state.categories
        .firstOrNull { it.id == product?.categoryId }
        ?.name
    val cartLine = cartState.items.firstOrNull { it.productId == productId }
    val currentCartQuantity = cartLine?.quantity ?: 0L
    val maximumAdditionalQuantity = product?.let {
        (it.stock - currentCartQuantity).coerceIn(0L, MAX_CART_QUANTITY)
    } ?: 0L
    var selectedQuantity by rememberSaveable(productId) { mutableIntStateOf(1) }

    LaunchedEffect(productId, maximumAdditionalQuantity) {
        if (maximumAdditionalQuantity > 0) {
            selectedQuantity = selectedQuantity.coerceAtMost(maximumAdditionalQuantity.toInt())
        }
    }
    LaunchedEffect(productId) {
        reviewsViewModel.observeProductReviews(productId)
    }

    val canAddToCart = product?.isActive == true &&
        maximumAdditionalQuantity > 0 &&
        selectedQuantity.toLong() <= maximumAdditionalQuantity &&
        !cartState.isLoading &&
        cartState.error == null &&
        !cartState.isMutating

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                if (product != null) {
                    AddToCartBar(
                        product = product,
                        selectedQuantity = selectedQuantity,
                        maximumQuantity = maximumAdditionalQuantity.toInt(),
                        isLoading = cartState.isLoading || cartState.isMutating,
                        enabled = canAddToCart,
                        onDecrease = {
                            if (selectedQuantity > 1) selectedQuantity -= 1
                        },
                        onIncrease = {
                            if (selectedQuantity < maximumAdditionalQuantity) {
                                selectedQuantity += 1
                            }
                        },
                        onAdd = {
                            cartViewModel.setQuantity(
                                productId,
                                currentCartQuantity + selectedQuantity
                            )
                        },
                        onBuyNow = { onBuyNow(selectedQuantity.toLong()) }
                    )
                }
                CustomerBottomNavigation(
                    selectedTab = CustomerTab.CATALOG,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Quay lại"
                    )
                }
                AutoShopBrandLogo(compact = true)
            }

            when {
                state.isLoadingProducts && product == null ->
                    AutoShopLoadingState("Đang tải thông tin sản phẩm...")
                state.productError != null && product == null -> {
                    com.autoshop.ui.components.ProductErrorMessage(state.productError)
                    TextButton(onClick = productViewModel::retry) {
                        Text("Thử tải lại")
                    }
                }
                product == null -> AutoShopEmptyState(
                    title = "Sản phẩm không khả dụng",
                    message = "Sản phẩm có thể đã ngừng kinh doanh hoặc không còn tồn tại.",
                    actionLabel = "Quay lại danh sách",
                    onAction = onBack
                )
                else -> {
                    ProductHeroImage(product)
                    Text(
                        product.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
                    ) {
                        Text(
                            formatPrice(product.price),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        product.originalPrice?.takeIf { it > product.price }?.let { originalPrice ->
                            Text(
                                formatPrice(originalPrice),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = TextDecoration.LineThrough
                            )
                        }
                    }
                    ProductInformationCard(
                        product = product,
                        categoryName = categoryName.orEmpty()
                    )
                    ProductReviewsSection(
                        orderedQuantity = product.soldCount,
                        state = reviewsState.productReviews,
                        onRetry = { reviewsViewModel.retryProductReviews(productId) }
                    )

                    if (cartState.isLoading) {
                        Text(
                            "Đang kiểm tra giỏ hàng...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    cartState.error?.let { error ->
                        Text(
                            cartErrorMessage(error),
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = cartViewModel::retry) {
                            Text("Thử tải lại giỏ hàng")
                        }
                    }
                    cartState.successMessage?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.primary)
                    }
                    cartState.actionError?.let { error ->
                        Text(cartErrorMessage(error), color = MaterialTheme.colorScheme.error)
                    }
                    if (product.stock <= currentCartQuantity) {
                        Text(
                            if (product.stock == 0L) {
                                "Sản phẩm hiện đã hết hàng."
                            } else {
                                "Số lượng trong giỏ đã đạt tồn kho hiện tại."
                            },
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductHeroImage(product: Product) {
    val images = product.imageUrls.ifEmpty { listOf(product.imageUrl) }
    val pagerState = rememberPagerState(pageCount = { images.size })

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 380.dp),
        shape = MaterialTheme.shapes.large
    ) {
        Box {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ProductImage(
                    imageUrl = images[page],
                    contentDescription = "${product.name} - ảnh ${page + 1}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
            if (images.size > 1) {
                Text(
                    "${pagerState.currentPage + 1}/${images.size}",
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(AutoShopSpacing.small),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ProductInformationCard(product: Product, categoryName: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            Text("Thông tin sản phẩm", style = MaterialTheme.typography.titleMedium)
            DetailRow("Thương hiệu", product.brand.ifBlank { "Chưa cập nhật" })
            DetailRow(
                "Danh mục",
                categoryName.ifBlank { "Danh mục không khả dụng" }
            )
            DetailRow(
                "Tồn kho",
                if (product.stock > 0) "${product.stock} sản phẩm" else "Hết hàng"
            )
            if (product.specifications.isNotEmpty()) {
                Text("Thông số kỹ thuật", style = MaterialTheme.typography.titleSmall)
                product.specifications.toSortedMap().forEach { (name, value) ->
                    DetailRow(name, value)
                }
            }
            Text("Mô tả", style = MaterialTheme.typography.titleSmall)
            Text(
                product.description.ifBlank { "Chưa có mô tả cho sản phẩm này." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            modifier = Modifier.weight(1.4f),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun AddToCartBar(
    product: Product,
    selectedQuantity: Int,
    maximumQuantity: Int,
    isLoading: Boolean,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onAdd: () -> Unit,
    onBuyNow: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AutoShopSpacing.medium, vertical = AutoShopSpacing.small),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AutoShopSpacing.small, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            IconButton(onClick = onDecrease, enabled = selectedQuantity > 1 && !isLoading) {
                Icon(Icons.Outlined.Remove, contentDescription = "Giảm số lượng")
            }
            Text(selectedQuantity.toString(), style = MaterialTheme.typography.titleMedium)
            IconButton(
                onClick = onIncrease,
                enabled = selectedQuantity < maximumQuantity && !isLoading
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Tăng số lượng")
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onBuyNow,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Text(if (maximumQuantity == 0) "Hết hàng" else "Mua ngay")
                    }
                }
                TextButton(onClick = onAdd, enabled = enabled) {
                    Text(
                        when {
                            product.stock == 0L -> "Hết hàng"
                            maximumQuantity == 0 -> "Đã đủ tồn kho"
                            else -> "Thêm vào giỏ"
                        }
                    )
                }
            }
        }
    }
}

private fun cartErrorMessage(error: CartError): String =
    when (error) {
        CartError.INVALID_CART_DATA -> "Dữ liệu giỏ hàng không hợp lệ."
        CartError.PRODUCT_UNAVAILABLE -> "Sản phẩm không còn được bán."
        CartError.OUT_OF_STOCK -> "Số lượng vượt quá tồn kho."
        CartError.PERMISSION_DENIED ->
            "Firebase từ chối thao tác giỏ hàng. Hãy kiểm tra Security Rules."
        CartError.NETWORK -> "Lỗi kết nối mạng. Hãy thử lại."
        CartError.UNKNOWN -> "Không thể cập nhật giỏ hàng."
    }

private const val MAX_CART_QUANTITY = 99L

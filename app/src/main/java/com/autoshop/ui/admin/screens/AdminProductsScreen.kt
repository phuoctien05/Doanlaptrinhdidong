package com.autoshop.ui.admin.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.Product
import com.autoshop.model.ProductCategory
import com.autoshop.model.ProductDraft
import com.autoshop.model.UserProfile
import com.autoshop.model.UserRole
import com.autoshop.model.parseVehicleFitments
import com.autoshop.repository.ProductError
import com.autoshop.ui.components.AutoShopEmptyState
import com.autoshop.ui.components.AutoShopErrorState
import com.autoshop.ui.components.AutoShopLoadingState
import com.autoshop.ui.components.ProductErrorMessage
import com.autoshop.ui.components.ProductImage
import com.autoshop.ui.components.formatPrice
import com.autoshop.ui.customer.viewmodel.ProductViewModel
import com.autoshop.ui.theme.AutoShopError
import com.autoshop.ui.theme.AutoShopSpacing
import com.autoshop.ui.theme.AutoShopSuccess

private const val FILTER_ALL = "all"
private const val FILTER_ACTIVE = "active"
private const val FILTER_INACTIVE = "inactive"
private const val CATEGORY_CREATED_MESSAGE = "Đã tạo danh mục."

@Composable
fun AdminProductsScreen(
    profile: UserProfile,
    productViewModel: ProductViewModel,
    onBack: () -> Unit
) {
    val state by productViewModel.uiState.collectAsStateWithLifecycle()
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var productToDeactivate by remember { mutableStateOf<Product?>(null) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            productViewModel.uploadImage(uri)
        }
    }

    LaunchedEffect(state.saveCompleted) {
        if (state.saveCompleted) {
            editorOpen = false
            editingProduct = null
            selectedImageUri = null
            productViewModel.consumeSaveCompletion()
        }
    }

    val closeEditor = {
        editorOpen = false
        editingProduct = null
        selectedImageUri = null
        productViewModel.clearFeedback()
        productViewModel.consumeSaveCompletion()
    }
    BackHandler(
        enabled = editorOpen && !state.isMutating && !state.isUploadingImage,
        onBack = closeEditor
    )

    if (editorOpen) {
        ProductEditorScreen(
            product = editingProduct,
            inventoryOnly = profile.role == UserRole.INVENTORY_STAFF,
            categories = state.categories,
            isLoadingCategories = state.isLoadingCategories,
            categoryError = state.categoryError,
            isSaving = state.isMutating,
            isUploadingImage = state.isUploadingImage,
            uploadedImageUrl = state.uploadedImageUrl,
            selectedImageUri = selectedImageUri,
            actionError = state.actionError,
            imageUploadError = state.imageUploadError,
            onBack = closeEditor,
            onSave = productViewModel::saveProduct,
            onImageInputChanged = productViewModel::clearImageUploadError,
            onPickImage = {
                imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
            },
            onUploadConsumed = {
                selectedImageUri = null
                productViewModel.consumeSaveCompletion()
            },
            onRetryCategories = productViewModel::retry
        )
    } else {
        AdminProductListScreen(
            profile = profile,
            productViewModel = productViewModel,
            onBack = onBack,
            onAdd = {
                editingProduct = null
                selectedImageUri = null
                editorOpen = true
                productViewModel.clearFeedback()
                productViewModel.consumeSaveCompletion()
            },
            onEdit = { product ->
                editingProduct = product
                selectedImageUri = null
                editorOpen = true
                productViewModel.clearFeedback()
                productViewModel.consumeSaveCompletion()
            },
            onDeactivate = { productToDeactivate = it },
            onDelete = { productToDelete = it }
        )
    }

    productToDeactivate?.let { product ->
        AlertDialog(
            onDismissRequest = {
                if (!state.isMutating) productToDeactivate = null
            },
            title = { Text("Ngừng kinh doanh sản phẩm?") },
            text = {
                Text(
                    "“${product.name}” sẽ bị ẩn khỏi danh sách khách hàng. " +
                        "Sản phẩm và lịch sử đơn hàng vẫn được giữ nguyên."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        productViewModel.deactivateProduct(product.id)
                        productToDeactivate = null
                    },
                    enabled = !state.isMutating
                ) {
                    Text(if (state.isMutating) "Đang cập nhật..." else "Ngừng kinh doanh")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { productToDeactivate = null },
                    enabled = !state.isMutating
                ) {
                    Text("Hủy")
                }
            }
        )
    }

    productToDelete?.let { product ->
        AlertDialog(
            onDismissRequest = {
                if (!state.isMutating) productToDelete = null
            },
            title = { Text("Xóa sản phẩm vĩnh viễn?") },
            text = {
                Text(
                    "“${product.name}” sẽ bị xóa khỏi kho sản phẩm và không thể khôi phục. " +
                        "Lịch sử đơn hàng vẫn được giữ; tồn kho của sản phẩm đã xóa " +
                        "không thể được hoàn lại."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        productViewModel.deleteProduct(product.id)
                        productToDelete = null
                    },
                    enabled = !state.isMutating
                ) {
                    Text(if (state.isMutating) "Đang xóa..." else "Xóa vĩnh viễn")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { productToDelete = null },
                    enabled = !state.isMutating
                ) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun AdminProductListScreen(
    profile: UserProfile,
    productViewModel: ProductViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Product) -> Unit,
    onDeactivate: (Product) -> Unit,
    onDelete: (Product) -> Unit
) {
    val state by productViewModel.uiState.collectAsStateWithLifecycle()
    var selectedStatus by rememberSaveable { mutableStateOf(FILTER_ALL) }
    var showAddCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var newCategoryName by rememberSaveable { mutableStateOf("") }
    var newCategoryDescription by rememberSaveable { mutableStateOf("") }
    val filteredProducts = productViewModel.visibleProducts.filter { product ->
        when (selectedStatus) {
            FILTER_ACTIVE -> product.isActive
            FILTER_INACTIVE -> !product.isActive
            else -> true
        }
    }

    LaunchedEffect(state.successMessage) {
        if (state.successMessage == CATEGORY_CREATED_MESSAGE) {
            showAddCategoryDialog = false
            newCategoryName = ""
            newCategoryDescription = ""
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Quản lý sản phẩm",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "${if (profile.role == UserRole.INVENTORY_STAFF) "Kho" else "Admin"}: ${profile.fullName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (profile.role == UserRole.ADMIN) {
                    Button(onClick = onAdd) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text("Thêm")
                    }
                }
            }
            if (profile.role == UserRole.INVENTORY_STAFF) {
                Text(
                    "Nhân viên kho chỉ có thể cập nhật số lượng tồn kho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = productViewModel::setSearchQuery,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Tìm theo tên sản phẩm") },
                singleLine = true
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Danh mục", style = MaterialTheme.typography.titleMedium)
                if (profile.role == UserRole.ADMIN) {
                    TextButton(
                        onClick = {
                            newCategoryName = ""
                            newCategoryDescription = ""
                            productViewModel.clearFeedback()
                            showAddCategoryDialog = true
                        }
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text("Thêm danh mục")
                    }
                }
            }

            if (state.categoryError != null) {
                ProductErrorMessage(state.categoryError)
                TextButton(onClick = productViewModel::retry) {
                    Text("Tải lại danh mục")
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
                    item(key = FILTER_ALL) {
                        FilterChip(
                            selected = state.selectedCategoryId == null,
                            onClick = { productViewModel.selectCategory(null) },
                            label = { Text("Mọi danh mục") }
                        )
                    }
                    items(state.categories, key = ProductCategory::id) { category ->
                        FilterChip(
                            selected = state.selectedCategoryId == category.id,
                            onClick = { productViewModel.selectCategory(category.id) },
                            label = { Text(category.name) }
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
                item(key = FILTER_ALL) {
                    FilterChip(
                        selected = selectedStatus == FILTER_ALL,
                        onClick = { selectedStatus = FILTER_ALL },
                        label = { Text("Tất cả trạng thái") }
                    )
                }
                item(key = FILTER_ACTIVE) {
                    FilterChip(
                        selected = selectedStatus == FILTER_ACTIVE,
                        onClick = { selectedStatus = FILTER_ACTIVE },
                        label = { Text("Đang kinh doanh") }
                    )
                }
                item(key = FILTER_INACTIVE) {
                    FilterChip(
                        selected = selectedStatus == FILTER_INACTIVE,
                        onClick = { selectedStatus = FILTER_INACTIVE },
                        label = { Text("Ngừng kinh doanh") }
                    )
                }
            }

            state.successMessage?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.primary)
            }
            if (!showAddCategoryDialog) ProductErrorMessage(state.actionError)

            when {
                state.isLoadingProducts -> AutoShopLoadingState(
                    "Đang tải sản phẩm...",
                    modifier = Modifier.weight(1f)
                )
                state.productError != null -> AutoShopErrorState(
                    message = productErrorMessage(state.productError),
                    onRetry = productViewModel::retry,
                    modifier = Modifier.weight(1f),
                    retryLabel = "Tải lại sản phẩm"
                )
                filteredProducts.isEmpty() -> AutoShopEmptyState(
                    title = if (state.products.isEmpty()) {
                        "Chưa có sản phẩm"
                    } else {
                        "Không tìm thấy sản phẩm"
                    },
                    message = if (state.products.isEmpty()) {
                        "Thêm sản phẩm đầu tiên để bắt đầu quản lý cửa hàng."
                    } else {
                        "Thử đổi từ khóa, danh mục hoặc trạng thái lọc."
                    },
                    modifier = Modifier.weight(1f)
                )
                else -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
                ) {
                    items(filteredProducts, key = Product::id) { product ->
                        AdminProductCard(
                            product = product,
                            categoryName = state.categories
                                .firstOrNull { it.id == product.categoryId }
                                ?.name
                                .orEmpty(),
                            isMutating = state.isMutating,
                            onEdit = { onEdit(product) },
                            onDeactivate = { onDeactivate(product) },
                            onActivate = { productViewModel.activateProduct(product.id) },
                            onDelete = { onDelete(product) },
                            canManageStatus = profile.role == UserRole.ADMIN
                        )
                    }
                }

            }
        }
    }

    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isMutating) showAddCategoryDialog = false
            },
            title = { Text("Thêm danh mục sản phẩm") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it.take(80) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Tên danh mục") },
                        singleLine = true,
                        enabled = !state.isMutating
                    )
                    OutlinedTextField(
                        value = newCategoryDescription,
                        onValueChange = { newCategoryDescription = it.take(300) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Mô tả (không bắt buộc)") },
                        minLines = 2,
                        maxLines = 4,
                        enabled = !state.isMutating
                    )
                    ProductErrorMessage(state.actionError)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        productViewModel.createCategory(
                            name = newCategoryName,
                            description = newCategoryDescription
                        )
                    },
                    enabled = !state.isMutating && newCategoryName.isNotBlank()
                ) {
                    Text(if (state.isMutating) "Đang lưu..." else "Tạo danh mục")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddCategoryDialog = false },
                    enabled = !state.isMutating
                ) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun AdminProductCard(
    product: Product,
    categoryName: String,
    isMutating: Boolean,
    onEdit: () -> Unit,
    onDeactivate: () -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
    canManageStatus: Boolean
) {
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
                imageUrl = product.imageUrl,
                contentDescription = product.name,
                modifier = Modifier.size(88.dp),
                contentScale = ContentScale.Crop
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    product.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    formatPrice(product.price),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Thương hiệu: ${product.brand.ifBlank { "Chưa cập nhật" }}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Tồn kho: ${product.stock} · ${categoryName.ifBlank { "Chưa phân loại" }}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProductStatusBadge(
                        label = if (product.isActive) "Đang kinh doanh" else "Ngừng kinh doanh",
                        isActive = product.isActive
                    )
                    if (product.isFeatured) ProductFeaturedBadge()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onEdit, enabled = !isMutating) {
                        Icon(Icons.Outlined.Edit, contentDescription = null)
                        Spacer(Modifier.size(4.dp))
                        Text("Chỉnh sửa")
                    }
                    if (canManageStatus) {
                        if (product.isActive) {
                            TextButton(onClick = onDeactivate, enabled = !isMutating) {
                                Text("Ngừng bán")
                            }
                        } else {
                            TextButton(onClick = onActivate, enabled = !isMutating) {
                                Text("Mở kinh doanh")
                            }
                            TextButton(onClick = onDelete, enabled = !isMutating) {
                                Text("Xóa")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductStatusBadge(label: String, isActive: Boolean) {
    val color = if (isActive) AutoShopSuccess else AutoShopError
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = 0.12f),
        contentColor = color
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

@Composable
private fun ProductFeaturedBadge() {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Text(
            "Nổi bật",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

@Composable
private fun ProductEditorScreen(
    product: Product?,
    inventoryOnly: Boolean,
    categories: List<ProductCategory>,
    isLoadingCategories: Boolean,
    categoryError: ProductError?,
    isSaving: Boolean,
    isUploadingImage: Boolean,
    uploadedImageUrl: String?,
    selectedImageUri: Uri?,
    actionError: ProductError?,
    imageUploadError: ProductError?,
    onBack: () -> Unit,
    onSave: (ProductDraft) -> Unit,
    onImageInputChanged: () -> Unit,
    onPickImage: () -> Unit,
    onUploadConsumed: () -> Unit,
    onRetryCategories: () -> Unit
) {
    var name by rememberSaveable(product?.id) { mutableStateOf(product?.name.orEmpty()) }
    var description by rememberSaveable(product?.id) {
        mutableStateOf(product?.description.orEmpty())
    }
    var price by rememberSaveable(product?.id) {
        mutableStateOf(product?.price?.toString().orEmpty())
    }
    var imageUrlsText by rememberSaveable(product?.id) {
        mutableStateOf(product?.imageUrls?.joinToString("\n") ?: product?.imageUrl.orEmpty())
    }
    var originalPrice by rememberSaveable(product?.id) {
        mutableStateOf(product?.originalPrice?.toString().orEmpty())
    }
    var specificationsText by rememberSaveable(product?.id) {
        mutableStateOf(
            product?.specifications?.entries
                ?.joinToString("\n") { (key, value) -> "$key: $value" }
                .orEmpty()
        )
    }
    var vehicleFitmentsText by rememberSaveable(product?.id) {
        mutableStateOf(
            product?.vehicleFitments
                ?.joinToString("\n") { "${it.make} | ${it.model} | ${it.fromYear}-${it.toYear}" }
                .orEmpty()
        )
    }
    var categoryId by rememberSaveable(product?.id) {
        mutableStateOf(product?.categoryId ?: categories.firstOrNull()?.id.orEmpty())
    }
    var stock by rememberSaveable(product?.id) {
        mutableStateOf(product?.stock?.toString().orEmpty())
    }
    var brand by rememberSaveable(product?.id) { mutableStateOf(product?.brand.orEmpty()) }
    var isActive by rememberSaveable(product?.id) {
        mutableStateOf(product?.isActive ?: true)
    }
    var isFeatured by rememberSaveable(product?.id) {
        mutableStateOf(product?.isFeatured ?: false)
    }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var showDeactivateConfirmation by remember { mutableStateOf(false) }
    var imageUploadSucceeded by rememberSaveable(product?.id) { mutableStateOf(false) }
    var showFitmentError by rememberSaveable(product?.id) { mutableStateOf(false) }

    LaunchedEffect(categories, product?.id) {
        if (categoryId.isBlank()) {
            categoryId = product?.categoryId ?: categories.firstOrNull()?.id.orEmpty()
        }
    }

    LaunchedEffect(uploadedImageUrl) {
        if (!uploadedImageUrl.isNullOrBlank()) {
            imageUrlsText = (imageUrlsText.lines().filter(String::isNotBlank) + uploadedImageUrl)
                .distinct()
                .take(5)
                .joinToString("\n")
            imageUploadSucceeded = true
            onUploadConsumed()
        }
    }

    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    val imagePreview = selectedImageUri?.toString()?.takeIf(String::isNotBlank)
        ?: imageUrlsText.lines().firstOrNull(String::isNotBlank).orEmpty()
    val saveEnabled = !isSaving &&
        !isUploadingImage &&
        !isLoadingCategories &&
        categoryError == null &&
        categories.isNotEmpty()
    val detailFieldsEnabled = !isSaving && !inventoryOnly

    fun submitSave() {
        val vehicleFitments = parseVehicleFitments(vehicleFitmentsText)
        if (vehicleFitments == null) {
            showFitmentError = true
            return
        }
        val imageUrls = imageUrlsText.lines()
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
            .take(5)
        onSave(
            ProductDraft(
                id = product?.id,
                name = name.trim(),
                description = description.trim(),
                price = price.toLongOrNull() ?: -1,
                imageUrl = imageUrls.firstOrNull().orEmpty(),
                categoryId = categoryId,
                stock = stock.toLongOrNull() ?: -1,
                brand = brand.trim(),
                isActive = isActive,
                isFeatured = isFeatured,
                imageUrls = imageUrls,
                originalPrice = originalPrice.toLongOrNull(),
                specifications = specificationsText.lines()
                    .mapNotNull { line ->
                        val separator = line.indexOf(':')
                        if (separator <= 0) {
                            null
                        } else {
                            line.substring(0, separator).trim() to
                                line.substring(separator + 1).trim()
                        }
                    }
                    .filter { (key, value) -> key.isNotBlank() && value.isNotBlank() }
                    .toMap(),
                vehicleFitments = vehicleFitments
            )
        )
    }

    if (showDeactivateConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeactivateConfirmation = false },
            title = { Text("Ngừng kinh doanh sản phẩm?") },
            text = {
                Text("Sản phẩm sẽ bị ẩn khỏi cửa hàng nhưng vẫn được giữ trong đơn hàng cũ.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeactivateConfirmation = false
                        submitSave()
                    },
                    enabled = saveEnabled
                ) {
                    Text("Xác nhận và lưu")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeactivateConfirmation = false }) {
                    Text("Quay lại")
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = AutoShopSpacing.large, vertical = AutoShopSpacing.small),
                verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
            ) {
                ProductErrorMessage(actionError)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
                ) {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        enabled = !isSaving && !isUploadingImage
                    ) {
                        Text("Hủy")
                    }
                    Button(
                        onClick = {
                            if (product?.isActive == true && !isActive) {
                                showDeactivateConfirmation = true
                            } else {
                                submitSave()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = saveEnabled
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(if (product == null) "Tạo sản phẩm" else "Lưu thay đổi")
                        }
                    }
                }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    enabled = !isSaving && !isUploadingImage
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Quay lại"
                    )
                }
                Text(
                    if (product == null) "Thêm sản phẩm" else "Chỉnh sửa sản phẩm",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            EditorSection(title = "Thông tin sản phẩm") {
                if (inventoryOnly) {
                    Text(
                        "Nhân viên kho chỉ có thể cập nhật số lượng tồn kho.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tên sản phẩm") },
                    singleLine = true,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Mô tả") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = price,
                    onValueChange = { price = it.filter(Char::isDigit) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Giá bán (VNĐ)") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = originalPrice,
                    onValueChange = { originalPrice = it.filter(Char::isDigit) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Giá gốc (để trống nếu không giảm giá)") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = specificationsText,
                    onValueChange = { specificationsText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Thông số (mỗi dòng: Tên: Giá trị)") },
                    minLines = 2,
                    maxLines = 6,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Thương hiệu") },
                    singleLine = true,
                    enabled = detailFieldsEnabled
                )
                OutlinedTextField(
                    value = stock,
                    onValueChange = { stock = it.filter(Char::isDigit) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tồn kho") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    singleLine = true,
                    enabled = !isSaving
                )
                when {
                    isLoadingCategories -> Text("Đang tải danh mục...")
                    categoryError != null -> {
                        ProductErrorMessage(categoryError)
                        TextButton(onClick = onRetryCategories) {
                            Text("Tải lại danh mục")
                        }
                    }
                    categories.isEmpty() -> ProductErrorMessage(ProductError.CATEGORIES_NOT_FOUND)
                    else -> Box {
                        OutlinedTextField(
                            value = selectedCategory?.name.orEmpty(),
                            onValueChange = {},
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Danh mục") },
                            readOnly = true,
                            trailingIcon = {
                                TextButton(
                                    onClick = { categoryMenuExpanded = true },
                                    enabled = detailFieldsEnabled
                                ) {
                                    Text("Chọn")
                                }
                            },
                            enabled = detailFieldsEnabled
                        )
                        DropdownMenu(
                            expanded = categoryMenuExpanded,
                            onDismissRequest = { categoryMenuExpanded = false }
                        ) {
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category.name) },
                                    onClick = {
                                        categoryId = category.id
                                        categoryMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            EditorSection(title = "Tương thích xe") {
                Text(
                    "Mỗi dòng nhập theo mẫu: Hãng | Dòng xe | Năm hoặc khoảng năm. " +
                        "Ví dụ: Toyota | Vios | 2019-2022",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = vehicleFitmentsText,
                    onValueChange = {
                        vehicleFitmentsText = it
                        showFitmentError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Các xe tương thích") },
                    placeholder = { Text("Toyota | Vios | 2020") },
                    minLines = 2,
                    maxLines = 6,
                    isError = showFitmentError,
                    supportingText = if (showFitmentError) {
                        { Text("Kiểm tra định dạng hãng | dòng xe | năm (1950-2100).") }
                    } else {
                        null
                    },
                    enabled = detailFieldsEnabled
                )
            }

            EditorSection(title = "Ảnh sản phẩm") {
                Text(
                    "Chọn JPG, PNG hoặc WebP tối đa 5 MB. Trên BlueStacks, hãy đưa ảnh " +
                        "từ máy tính vào thư mục chia sẻ trước.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ProductImage(
                    imageUrl = imagePreview,
                    contentDescription = "Ảnh xem trước sản phẩm",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp),
                    contentScale = ContentScale.Fit
                )
                Button(
                    onClick = onPickImage,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = detailFieldsEnabled && !isUploadingImage &&
                        imageUrlsText.lines().count(String::isNotBlank) < 5
                ) {
                    if (isUploadingImage) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Text("  Đang tải ảnh lên Cloudinary...")
                    } else {
                        Text("Chọn ảnh và tải lên Cloudinary")
                    }
                }
                if (imageUploadSucceeded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AutoShopSuccess
                        )
                        Text("Ảnh đã tải lên Cloudinary.", color = AutoShopSuccess)
                    }
                }
                ProductErrorMessage(imageUploadError)
                OutlinedTextField(
                    value = imageUrlsText,
                    onValueChange = {
                        imageUrlsText = it
                        imageUploadSucceeded = false
                        onImageInputChanged()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("URL ảnh Cloudinary (mỗi dòng một ảnh, tối đa 5)") },
                    minLines = 2,
                    maxLines = 5,
                    enabled = detailFieldsEnabled
                )
            }

            EditorSection(title = "Trạng thái") {
                SettingSwitchRow(
                    title = "Đang kinh doanh",
                    supportingText = "Tắt để ẩn sản phẩm khỏi cửa hàng khách hàng.",
                    checked = isActive,
                    onCheckedChange = { isActive = it },
                    enabled = detailFieldsEnabled
                )
                SettingSwitchRow(
                    title = "Sản phẩm nổi bật",
                    supportingText = "Hiển thị trong khu vực sản phẩm nổi bật.",
                    checked = isFeatured,
                    onCheckedChange = { isFeatured = it },
                    enabled = detailFieldsEnabled
                )
            }
            Spacer(Modifier.height(AutoShopSpacing.medium))
        }
    }
}

@Composable
private fun EditorSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    supportingText: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

private fun productErrorMessage(error: ProductError?): String =
    when (error) {
        null -> ""
        ProductError.PERMISSION_DENIED ->
            "Firebase từ chối thao tác. Hãy kiểm tra quyền Admin trong Firestore."
        ProductError.NETWORK -> "Lỗi kết nối mạng. Hãy thử lại."
        ProductError.INVALID_PRODUCT_DATA -> "Dữ liệu sản phẩm không hợp lệ."
        ProductError.INVALID_CATEGORY_NAME -> "Tên danh mục trống, quá dài hoặc đã tồn tại."
        ProductError.INVALID_NAME -> "Vui lòng nhập tên sản phẩm."
        ProductError.INVALID_PRICE -> "Giá bán không hợp lệ."
        ProductError.INVALID_STOCK -> "Tồn kho không hợp lệ."
        ProductError.INVALID_VEHICLE_FITMENT -> "Thông tin tương thích xe không hợp lệ."
        ProductError.CATEGORIES_NOT_FOUND -> "Chưa có danh mục đang hoạt động."
        ProductError.CATEGORY_REQUIRED -> "Vui lòng chọn danh mục."
        ProductError.IMAGE_REQUIRED -> "Vui lòng thêm ảnh sản phẩm."
        ProductError.INVALID_IMAGE_URL -> "Ảnh phải được tải lên Cloudinary."
        ProductError.INVALID_IMAGE_TYPE -> "Chỉ hỗ trợ ảnh JPEG, PNG hoặc WebP."
        ProductError.IMAGE_TOO_LARGE -> "Ảnh vượt quá kích thước cho phép."
        ProductError.CLOUDINARY_NOT_CONFIGURED -> "Cloudinary chưa được cấu hình."
        ProductError.IMAGE_UPLOAD_FAILED -> "Không tải được ảnh lên Cloudinary."
        ProductError.INVALID_CATEGORY_DATA -> "Dữ liệu danh mục không hợp lệ."
        ProductError.UNKNOWN -> "Đã xảy ra lỗi khi xử lý sản phẩm."
    }

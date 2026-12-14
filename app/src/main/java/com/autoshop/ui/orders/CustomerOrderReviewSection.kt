package com.autoshop.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoshop.model.ProductReview
import com.autoshop.model.PurchaseOrder
import com.autoshop.repository.ProductReviewError
import com.autoshop.repository.ProductReviewFeedState
import com.autoshop.ui.customer.viewmodel.ProductReviewsViewModel
import com.autoshop.ui.theme.AutoShopSpacing

@Composable
internal fun CustomerOrderReviewSection(
    order: PurchaseOrder,
    state: ProductReviewFeedState,
    viewModel: ProductReviewsViewModel
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.medium)
        ) {
            Text("Đánh giá sản phẩm", style = MaterialTheme.typography.titleMedium)
            when (state) {
                ProductReviewFeedState.Loading -> CircularProgressIndicator()
                is ProductReviewFeedState.Failure -> Text(
                    reviewMutationErrorMessage(
                        when (state.error) {
                            com.autoshop.repository.ProductReviewReadError.PERMISSION_DENIED ->
                                ProductReviewError.PERMISSION_DENIED
                            com.autoshop.repository.ProductReviewReadError.NETWORK ->
                                ProductReviewError.NETWORK
                            com.autoshop.repository.ProductReviewReadError.INVALID_DATA,
                            com.autoshop.repository.ProductReviewReadError.UNKNOWN ->
                                ProductReviewError.UNKNOWN
                        }
                    ),
                    color = MaterialTheme.colorScheme.error
                )
                is ProductReviewFeedState.Success -> order.items.forEach { item ->
                    val existingReview = state.reviews.firstOrNull {
                        it.productId == item.productId && it.orderId == order.id
                    }
                    ReviewEditor(
                        orderId = order.id,
                        productId = item.productId,
                        productName = item.name,
                        review = existingReview,
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewEditor(
    orderId: String,
    productId: String,
    productName: String,
    review: ProductReview?,
    viewModel: ProductReviewsViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reviewKey = "$orderId:$productId"
    var rating by rememberSaveable(orderId, productId, review?.updatedAtMillis) {
        mutableIntStateOf(review?.rating ?: MAX_REVIEW_RATING)
    }
    var comment by rememberSaveable(orderId, productId, review?.updatedAtMillis) {
        mutableStateOf(review?.comment.orEmpty())
    }
    val isSaving = state.savingReviewKey == reviewKey

    Column(verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)) {
        Text(productName, style = MaterialTheme.typography.titleSmall)
        if (review != null) {
            Text(
                "Bạn đã đánh giá sản phẩm này. Bạn có thể chỉnh sửa đánh giá.",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            (1..MAX_REVIEW_RATING).forEach { star ->
                TextButton(
                    onClick = { rating = star },
                    enabled = !isSaving,
                    contentPadding = PaddingValues(4.dp)
                ) {
                    Text(
                        if (star <= rating) "★" else "☆",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            }
        }
        OutlinedTextField(
            value = comment,
            onValueChange = { comment = it.take(MAX_REVIEW_COMMENT_LENGTH) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Bình luận") },
            minLines = 2,
            maxLines = 4,
            enabled = !isSaving
        )
        val saved = state.savedReviewKey == reviewKey
        if (saved) {
            Text("Đã lưu đánh giá.", color = MaterialTheme.colorScheme.primary)
        }
        state.mutationError?.takeIf { state.failedReviewKey == reviewKey }?.let { error ->
            Text(
                reviewMutationErrorMessage(error),
                color = MaterialTheme.colorScheme.error
            )
        }
        Button(
            onClick = { viewModel.saveReview(orderId, productId, rating, comment) },
            enabled = !isSaving &&
                state.savingReviewKey == null &&
                comment.trim().isNotEmpty()
        ) {
            if (isSaving) {
                CircularProgressIndicator()
            } else {
                Text(if (review == null) "Gửi đánh giá" else "Cập nhật đánh giá")
            }
        }
    }
}

private const val MAX_REVIEW_RATING = 5
private const val MAX_REVIEW_COMMENT_LENGTH = 1000

private fun reviewMutationErrorMessage(error: ProductReviewError): String =
    when (error) {
        ProductReviewError.AUTH_REQUIRED ->
            "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."
        ProductReviewError.PERMISSION_DENIED ->
            "Bạn không có quyền gửi đánh giá này."
        ProductReviewError.INVALID_REVIEW ->
            "Đánh giá cần có từ 1 đến 5 sao và bình luận không quá 1000 ký tự."
        ProductReviewError.ORDER_NOT_ELIGIBLE ->
            "Chỉ có thể đánh giá sản phẩm trong đơn đã giao thành công."
        ProductReviewError.NETWORK -> "Lỗi kết nối khi gửi đánh giá."
        ProductReviewError.UNKNOWN -> "Không thể lưu đánh giá."
    }

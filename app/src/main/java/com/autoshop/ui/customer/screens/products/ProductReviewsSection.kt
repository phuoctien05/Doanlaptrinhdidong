package com.autoshop.ui.customer.screens.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autoshop.repository.ProductReviewFeedState
import com.autoshop.repository.ProductReviewReadError
import com.autoshop.ui.theme.AutoShopSpacing
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ProductReviewsSection(
    orderedQuantity: Long,
    state: ProductReviewFeedState,
    onRetry: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(
            modifier = Modifier.padding(AutoShopSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AutoShopSpacing.small)
        ) {
            Text("Đánh giá khách hàng", style = MaterialTheme.typography.titleMedium)
            Text(
                "Đã đặt: $orderedQuantity sản phẩm",
                style = MaterialTheme.typography.bodyMedium
            )
            when (state) {
                ProductReviewFeedState.Loading -> CircularProgressIndicator()
                is ProductReviewFeedState.Failure -> {
                    Text(
                        reviewReadErrorMessage(state.error),
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRetry) { Text("Tải lại đánh giá") }
                }
                is ProductReviewFeedState.Success -> {
                    val reviews = state.reviews
                    val averageRating = if (reviews.isEmpty()) {
                        0.0
                    } else {
                        reviews.sumOf { it.rating }.toDouble() / reviews.size
                    }
                    Text(
                        "Đánh giá trung bình: ${String.format(Locale.US, "%.1f", averageRating)}/5 sao",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Tổng đánh giá: ${reviews.size} lượt",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (reviews.isEmpty()) {
                        Text(
                            "Sản phẩm chưa có đánh giá.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        reviews.forEach { review ->
                            androidx.compose.material3.HorizontalDivider()
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        review.customerName.ifBlank { "Khách hàng" },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        "${"★".repeat(review.rating)}${"☆".repeat(5 - review.rating)}",
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Text(
                                    review.comment,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    formatReviewTime(review.createdAtMillis),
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
}

private fun reviewReadErrorMessage(error: ProductReviewReadError): String =
    when (error) {
        ProductReviewReadError.PERMISSION_DENIED ->
            "Bạn không có quyền xem đánh giá sản phẩm."
        ProductReviewReadError.NETWORK -> "Lỗi mạng khi tải đánh giá."
        ProductReviewReadError.INVALID_DATA -> "Dữ liệu đánh giá không hợp lệ."
        ProductReviewReadError.UNKNOWN -> "Không tải được đánh giá sản phẩm."
    }

private fun formatReviewTime(timestampMillis: Long): String =
    DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM,
        DateFormat.SHORT,
        Locale.forLanguageTag("vi-VN")
    ).format(Date(timestampMillis))

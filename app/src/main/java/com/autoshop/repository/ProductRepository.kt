package com.autoshop.repository

import android.net.Uri
import com.autoshop.model.ProductDraft
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    fun observeProducts(includeInactive: Boolean): Flow<ProductFeedState>

    fun observeCategories(): Flow<CategoryFeedState>

    suspend fun saveProduct(draft: ProductDraft): ProductOperationResult

    suspend fun createCategory(name: String, description: String): ProductOperationResult

    suspend fun activateProduct(productId: String): ProductOperationResult

    suspend fun deactivateProduct(productId: String): ProductOperationResult

    suspend fun deleteProduct(productId: String): ProductOperationResult
}

interface ProductImageRepository {
    suspend fun uploadImage(uri: Uri): ImageUploadResult
}

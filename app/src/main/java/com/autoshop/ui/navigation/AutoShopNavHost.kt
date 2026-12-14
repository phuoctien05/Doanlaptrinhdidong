package com.autoshop.ui.navigation

import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.autoshop.BuildConfig
import com.autoshop.data.repository.CloudinaryProductImageRepository
import com.autoshop.data.repository.FirestoreProductRepository
import com.autoshop.data.repository.FirestoreCartRepository
import com.autoshop.data.repository.FirebaseOrderRepository
import com.autoshop.data.repository.FirebaseProductReviewRepository
import com.autoshop.model.UserRole
import com.autoshop.model.UserProfile
import com.autoshop.ui.admin.screens.AdminProductsScreen
import com.autoshop.ui.admin.screens.AdminDashboardScreen
import com.autoshop.ui.admin.screens.CustomerDirectoryScreen
import com.autoshop.ui.admin.viewmodel.AdminDashboardViewModel
import com.autoshop.ui.admin.viewmodel.AdminDashboardViewModelFactory
import com.autoshop.ui.authentication.screens.LoginScreen
import com.autoshop.ui.authentication.screens.RegisterScreen
import com.autoshop.ui.authentication.screens.SessionErrorScreen
import com.autoshop.ui.authentication.screens.SplashScreen
import com.autoshop.ui.authentication.screens.ForgotPasswordScreen
import com.autoshop.ui.authentication.viewmodel.AuthSessionState
import com.autoshop.ui.authentication.viewmodel.AuthUiState
import com.autoshop.ui.authentication.viewmodel.AuthViewModel
import com.autoshop.repository.OrderFeedState
import com.autoshop.ui.components.LocalCustomerNavigationBadgeCounts
import com.autoshop.ui.components.customerNavigationBadgeCounts
import com.autoshop.ui.customer.screens.profile.ProfileScreen
import com.autoshop.ui.customer.screens.home.HomeScreen
import com.autoshop.ui.customer.screens.cart.CartScreen
import com.autoshop.ui.customer.screens.checkout.CheckoutScreen
import com.autoshop.ui.customer.screens.products.ProductCatalogScreen
import com.autoshop.ui.customer.screens.products.ProductDetailsScreen
import com.autoshop.ui.customer.screens.products.VehicleFitmentSearchScreen
import com.autoshop.ui.customer.viewmodel.ProductViewModel
import com.autoshop.ui.customer.viewmodel.ProductViewModelFactory
import com.autoshop.ui.customer.viewmodel.ProductReviewsViewModel
import com.autoshop.ui.customer.viewmodel.ProductReviewsViewModelFactory
import com.autoshop.ui.customer.viewmodel.CartViewModel
import com.autoshop.ui.customer.viewmodel.CartViewModelFactory
import com.autoshop.ui.customer.viewmodel.CheckoutViewModel
import com.autoshop.ui.customer.viewmodel.CheckoutViewModelFactory
import com.autoshop.ui.orders.OrderDetailsScreen
import com.autoshop.ui.orders.OrderListScreen
import com.autoshop.ui.orders.OrdersViewModel
import com.autoshop.ui.orders.OrdersViewModelFactory

@Composable
fun AutoShopNavHost(
    uiState: AuthUiState,
    authViewModel: AuthViewModel
) {
    when (val session = uiState.session) {
        AuthSessionState.Loading -> SplashScreen()
        AuthSessionState.SignedOut -> {
            val navController = rememberNavController()
            NavHost(
                navController = navController,
                startDestination = AutoShopRoute.Login
            ) {
                composable(AutoShopRoute.Login) {
                    LoginScreen(
                        uiState = uiState,
                        onSignIn = authViewModel::signIn,
                        onNavigateToRegister = {
                            navController.navigate(AutoShopRoute.Register)
                        },
                        onNavigateToForgotPassword = {
                            navController.navigate(AutoShopRoute.ForgotPassword)
                        }
                    )
                }
                composable(AutoShopRoute.Register) {
                    RegisterScreen(
                        uiState = uiState,
                        onRegister = authViewModel::register,
                        onNavigateToLogin = { navController.popBackStack() }
                    )
                }
                composable(AutoShopRoute.ForgotPassword) {
                    ForgotPasswordScreen(
                        uiState = uiState,
                        onSendResetEmail = authViewModel::sendPasswordResetEmail,
                        onBackToLogin = { navController.popBackStack() }
                    )
                }
            }
        }
        is AuthSessionState.Authenticated -> {
            when (session.profile.role) {
                UserRole.CUSTOMER -> CustomerProductNavHost(
                    profile = session.profile,
                    onSignOut = authViewModel::signOut,
                    authViewModel = authViewModel,
                    authUiState = uiState
                )
                UserRole.ADMIN,
                UserRole.ORDER_STAFF,
                UserRole.INVENTORY_STAFF,
                UserRole.CUSTOMER_SUPPORT -> AdminProductNavHost(
                    profile = session.profile,
                    onSignOut = authViewModel::signOut
                )
            }
        }
        is AuthSessionState.Error -> SessionErrorScreen(
            error = session.error,
            onRetry = authViewModel::restoreSession,
            onSignOut = authViewModel::signOut
        )
    }
}

@Composable
private fun CustomerProductNavHost(
    profile: UserProfile,
    onSignOut: () -> Unit,
    authViewModel: AuthViewModel,
    authUiState: AuthUiState
) {
    val navController = rememberNavController()
    val productViewModel = rememberProductViewModel(includeInactive = false)
    val cartViewModel = rememberCartViewModel(profile.uid)
    val checkoutViewModel = rememberCheckoutViewModel()
    val ordersViewModel = rememberOrdersViewModel(profile.uid, isAdmin = false)
    val productReviewsViewModel = rememberProductReviewsViewModel()
    val cartState by cartViewModel.uiState.collectAsStateWithLifecycle()
    val ordersState by ordersViewModel.uiState.collectAsStateWithLifecycle()
    val navigationBadgeCounts = customerNavigationBadgeCounts(
        cartItems = cartState.items,
        orders = (ordersState.feed as? OrderFeedState.Success)?.orders.orEmpty()
    )
    fun navigateToCustomerTab(route: String) {
        navController.navigate(route) {
            popUpTo(AutoShopRoute.CustomerHome) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
    val openHome = { navigateToCustomerTab(AutoShopRoute.CustomerHome) }
    val openCatalog = { navigateToCustomerTab(AutoShopRoute.CustomerCatalog) }
    val openCart = { navigateToCustomerTab(AutoShopRoute.CustomerCart) }
    val openOrders = { navigateToCustomerTab(AutoShopRoute.CustomerOrders) }
    val openProfile = { navigateToCustomerTab(AutoShopRoute.CustomerProfile) }

    CompositionLocalProvider(
        LocalCustomerNavigationBadgeCounts provides navigationBadgeCounts
    ) {
        NavHost(
            navController = navController,
            startDestination = AutoShopRoute.CustomerHome
        ) {
        composable(AutoShopRoute.CustomerHome) {
            HomeScreen(
                profile = profile,
                productViewModel = productViewModel,
                onProductClick = { productId ->
                    navController.navigate(
                        AutoShopRoute.customerProductDetails(productId)
                    )
                },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(AutoShopRoute.CustomerCatalog) {
            ProductCatalogScreen(
                profile = profile,
                productViewModel = productViewModel,
                onProductClick = { productId ->
                    navController.navigate(
                        AutoShopRoute.customerProductDetails(productId)
                    )
                },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onVehicleSearch = {
                    navController.navigate(AutoShopRoute.CustomerVehicleSearch)
                },
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(AutoShopRoute.CustomerVehicleSearch) {
            VehicleFitmentSearchScreen(
                productViewModel = productViewModel,
                onBack = { navController.popBackStack() },
                onProductClick = { productId ->
                    navController.navigate(AutoShopRoute.customerProductDetails(productId))
                }
            )
        }
        composable(
            route = AutoShopRoute.CustomerProductDetails,
            arguments = listOf(navArgument("productId") { type = NavType.StringType })
        ) { backStackEntry ->
            ProductDetailsScreen(
                productId = backStackEntry.arguments?.getString("productId").orEmpty(),
                productViewModel = productViewModel,
                cartViewModel = cartViewModel,
                reviewsViewModel = productReviewsViewModel,
                onBack = { navController.popBackStack() },
                onBuyNow = { selectedQuantity ->
                    val product = productViewModel.uiState.value.products
                        .firstOrNull { it.id == backStackEntry.arguments?.getString("productId") }
                    if (product != null) {
                        val existingQuantity = cartViewModel.uiState.value.items
                            .firstOrNull { it.productId == product.id }
                            ?.quantity ?: 0L
                        cartViewModel.setQuantity(
                            product.id,
                            existingQuantity + selectedQuantity
                        )
                        navController.navigate(AutoShopRoute.CustomerCheckout) {
                            launchSingleTop = true
                        }
                    }
                },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(AutoShopRoute.CustomerCart) {
            CartScreen(
                profile = profile,
                cartViewModel = cartViewModel,
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile,
                onCheckout = {
                    navController.navigate(AutoShopRoute.CustomerCheckout) {
                        launchSingleTop = true
                    }
                }
            )
        }
        composable(AutoShopRoute.CustomerCheckout) {
            CheckoutScreen(
                profile = profile,
                cartViewModel = cartViewModel,
                checkoutViewModel = checkoutViewModel,
                onContinueShopping = {
                    navController.navigate(AutoShopRoute.CustomerCatalog) {
                        popUpTo(AutoShopRoute.CustomerCheckout) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onViewOrder = { orderId ->
                    navController.navigate(
                        AutoShopRoute.customerOrderDetails(orderId)
                    ) {
                        popUpTo(AutoShopRoute.CustomerCheckout) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onBack = { navController.popBackStack() },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(AutoShopRoute.CustomerOrders) {
            OrderListScreen(
                isAdmin = false,
                viewModel = ordersViewModel,
                onOrderClick = { orderId ->
                    navController.navigate(AutoShopRoute.customerOrderDetails(orderId))
                },
                onBack = { navController.popBackStack() },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(
            route = AutoShopRoute.CustomerOrderDetails,
            arguments = listOf(navArgument("orderId") { type = NavType.StringType })
        ) { backStackEntry ->
            OrderDetailsScreen(
                orderId = backStackEntry.arguments?.getString("orderId").orEmpty(),
                isAdmin = false,
                viewModel = ordersViewModel,
                reviewsViewModel = productReviewsViewModel,
                onBack = { navController.popBackStack() },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenProfile = openProfile
            )
        }
        composable(AutoShopRoute.CustomerProfile) {
            ProfileScreen(
                profile = profile,
                uiState = authUiState,
                onSave = authViewModel::updateProfile,
                onBack = { navController.popBackStack() },
                onOpenHome = openHome,
                onOpenCatalog = openCatalog,
                onOpenCart = openCart,
                onOpenOrders = openOrders,
                onOpenAccount = openProfile,
                onSignOut = onSignOut
            )
        }
        }
    }
}

@Composable
private fun AdminProductNavHost(
    profile: UserProfile,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val ordersViewModel = rememberOrdersViewModel(
        profile.uid,
        isAdmin = true,
        canUpdateStatus = profile.role == UserRole.ADMIN
    )
    val startDestination = when (profile.role) {
        UserRole.ADMIN -> AutoShopRoute.AdminDashboard
        UserRole.ORDER_STAFF -> AutoShopRoute.AdminOrders
        UserRole.INVENTORY_STAFF -> AutoShopRoute.AdminProducts
        UserRole.CUSTOMER_SUPPORT -> AutoShopRoute.StaffCustomers
        UserRole.CUSTOMER -> AutoShopRoute.AdminDashboard
    }
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(AutoShopRoute.AdminDashboard) {
            if (profile.role == UserRole.ADMIN) {
                AdminDashboardScreen(
                    profile = profile,
                    viewModel = rememberAdminDashboardViewModel(),
                    onSignOut = onSignOut,
                    onManageProducts = {
                        navController.navigate(AutoShopRoute.AdminProducts)
                    },
                    onManageOrders = {
                        navController.navigate(AutoShopRoute.AdminOrders)
                    },
                    onManageCustomers = {
                        navController.navigate(AutoShopRoute.StaffCustomers)
                    },
                    onOrderClick = { orderId ->
                        navController.navigate(AutoShopRoute.adminOrderDetails(orderId))
                    }
                )
            } else {
                CustomerDirectoryScreen(canManageRoles = false, onBack = onSignOut)
            }
        }
        composable(AutoShopRoute.AdminProducts) {
            if (profile.role == UserRole.ADMIN || profile.role == UserRole.INVENTORY_STAFF) {
                val productViewModel = rememberProductViewModel(includeInactive = true)
                AdminProductsScreen(
                    profile = profile,
                    productViewModel = productViewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
        composable(AutoShopRoute.AdminOrders) {
            if (profile.role == UserRole.ADMIN || profile.role == UserRole.ORDER_STAFF) {
                OrderListScreen(
                    isAdmin = true,
                    viewModel = ordersViewModel,
                    onOrderClick = { orderId ->
                        navController.navigate(AutoShopRoute.adminOrderDetails(orderId))
                    },
                    onBack = { navController.popBackStack() }
                )
            } else CustomerDirectoryScreen(
                canManageRoles = false,
                onBack = onSignOut
            )
        }
        composable(AutoShopRoute.StaffCustomers) {
            if (profile.role == UserRole.ADMIN || profile.role == UserRole.CUSTOMER_SUPPORT) {
                CustomerDirectoryScreen(
                    canManageRoles = profile.role == UserRole.ADMIN,
                    onBack = {
                        if (!navController.popBackStack()) onSignOut()
                    }
                )
            }
        }
        composable(
            route = AutoShopRoute.AdminOrderDetails,
            arguments = listOf(navArgument("orderId") { type = NavType.StringType })
        ) { backStackEntry ->
            if (profile.role == UserRole.ADMIN || profile.role == UserRole.ORDER_STAFF) {
                OrderDetailsScreen(
                    orderId = backStackEntry.arguments?.getString("orderId").orEmpty(),
                    isAdmin = true,
                    viewModel = ordersViewModel,
                    onBack = { navController.popBackStack() },
                    canUpdateStatus = profile.role == UserRole.ADMIN
                )
            }
        }
    }
}

@Composable
private fun rememberProductViewModel(includeInactive: Boolean): ProductViewModel {
    val context = LocalContext.current.applicationContext
    val factory = remember(includeInactive, context) {
        ProductViewModelFactory(
            productRepository = FirestoreProductRepository(),
            imageRepository = CloudinaryProductImageRepository(
                context = context,
                cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME,
                uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET
            ),
            includeInactive = includeInactive
        )
    }
    return viewModel(
        key = if (includeInactive) "admin-product-view-model" else "customer-product-view-model",
        factory = factory
    )
}

@Composable
private fun rememberCartViewModel(userId: String): CartViewModel {
    val factory = remember(userId) {
        CartViewModelFactory(
            userId = userId,
            cartRepository = FirestoreCartRepository()
        )
    }
    return viewModel(key = "customer-cart-$userId", factory = factory)
}

@Composable
private fun rememberCheckoutViewModel(): CheckoutViewModel {
    val factory = remember {
        CheckoutViewModelFactory(orderRepository = FirebaseOrderRepository())
    }
    return viewModel(key = "customer-checkout-view-model", factory = factory)
}

@Composable
private fun rememberOrdersViewModel(
    userId: String,
    isAdmin: Boolean,
    canUpdateStatus: Boolean = isAdmin
): OrdersViewModel {
    val factory = remember(userId, isAdmin, canUpdateStatus) {
        OrdersViewModelFactory(
            userId = userId,
            isAdmin = isAdmin,
            canUpdateStatus = canUpdateStatus,
            orderRepository = FirebaseOrderRepository()
        )
    }
    return viewModel(
        key = if (isAdmin) "admin-orders-view-model" else "customer-orders-$userId",
        factory = factory
    )
}

@Composable
private fun rememberAdminDashboardViewModel(): AdminDashboardViewModel {
    val factory = remember {
        AdminDashboardViewModelFactory(
            productRepository = FirestoreProductRepository(),
            orderRepository = FirebaseOrderRepository()
        )
    }
    return viewModel(key = "admin-dashboard-view-model", factory = factory)
}

@Composable
private fun rememberProductReviewsViewModel(): ProductReviewsViewModel {
    val factory = remember {
        ProductReviewsViewModelFactory(repository = FirebaseProductReviewRepository())
    }
    return viewModel(key = "customer-product-reviews-view-model", factory = factory)
}

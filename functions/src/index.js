"use strict";

const { initializeApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { setGlobalOptions } = require("firebase-functions/v2");
const { HttpsError, onCall } = require("firebase-functions/v2/https");
const { calculateShippingFee } = require("./checkoutPricing");
const {
  CheckoutInputError,
  validateCheckoutDetails,
  validateIdempotencyKey,
} = require("./validation");
const {
  canTransitionOrderStatus,
  isOrderAdmin,
  isOrderStatus,
} = require("./orderStatus");

initializeApp();
setGlobalOptions({ region: "asia-southeast1", maxInstances: 10 });

const firestore = getFirestore();
const MAX_CART_ITEMS = 100;
const MAX_QUANTITY = 99;

exports.placeOrder = onCall(async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in before placing an order.");
  }

  const uid = request.auth.uid;
  let requestId;
  let checkout;
  try {
    requestId = validateIdempotencyKey(request.data?.requestId);
    checkout = validateCheckoutDetails(request.data?.checkout);
  } catch (error) {
    if (error instanceof CheckoutInputError) {
      throw new HttpsError(error.code, error.message);
    }
    throw error;
  }
  const requestReference = firestore
    .collection("checkoutRequests")
    .doc(uid)
    .collection("requests")
    .doc(requestId);
  const userReference = firestore.collection("users").doc(uid);
  const cartReference = firestore
    .collection("carts")
    .doc(uid)
    .collection("items")
    .limit(MAX_CART_ITEMS + 1);

  try {
    return await firestore.runTransaction(async (transaction) => {
      const previousRequest = await transaction.get(requestReference);
      if (previousRequest.exists) {
        return {
          orderId: previousRequest.get("orderId"),
          total: previousRequest.get("total"),
        };
      }

      const [userSnapshot, cartSnapshot] = await Promise.all([
        transaction.get(userReference),
        transaction.get(cartReference),
      ]);
      if (!userSnapshot.exists || userSnapshot.get("role") !== "customer") {
        throw new HttpsError("permission-denied", "Customer account required.");
      }
      if (cartSnapshot.empty) {
        throw new HttpsError("failed-precondition", "Your cart is empty.", {
          reason: "empty-cart",
        });
      }
      if (cartSnapshot.size > MAX_CART_ITEMS) {
        throw new HttpsError("failed-precondition", "Too many items in cart.");
      }

      const cartItems = cartSnapshot.docs.map((document) => {
        const quantity = document.get("quantity");
        if (!Number.isSafeInteger(quantity) || quantity < 1 || quantity > MAX_QUANTITY) {
          throw new HttpsError("failed-precondition", "Invalid cart quantity.");
        }
        return { document, quantity };
      });

      const productSnapshots = await Promise.all(
        cartItems.map(({ document }) =>
          transaction.get(firestore.collection("products").doc(document.id)),
        ),
      );

      const orderItems = [];
      let subtotal = 0;
      for (let index = 0; index < cartItems.length; index += 1) {
        const { document, quantity } = cartItems[index];
        const product = productSnapshots[index];
        if (!product.exists || product.get("isActive") !== true) {
          throw new HttpsError(
            "failed-precondition",
            "A product in your cart is no longer available.",
            { reason: "product-unavailable" },
          );
        }

        const price = product.get("price");
        const stock = product.get("stock");
        const soldCount = product.get("soldCount") || 0;
        const name = product.get("name");
        const imageUrl = product.get("imageUrl") || "";
        const categoryId = product.get("categoryId") || "";
        if (
          !Number.isSafeInteger(price) ||
          price < 0 ||
          !Number.isSafeInteger(stock) ||
          !Number.isSafeInteger(soldCount) ||
          soldCount < 0 ||
          typeof name !== "string" ||
          name.trim().length === 0 ||
          name.length > 200 ||
          typeof imageUrl !== "string" ||
          imageUrl.length > 2048 ||
          typeof categoryId !== "string" ||
          categoryId.length > 100
        ) {
          throw new HttpsError(
            "failed-precondition",
            "A product in your cart has invalid price or stock.",
          );
        }
        if (stock < quantity) {
          throw new HttpsError(
            "resource-exhausted",
            "A product in your cart is out of stock.",
          );
        }
        if (!Number.isSafeInteger(soldCount + quantity)) {
          throw new HttpsError("failed-precondition", "Product sales count is too large.");
        }

        const lineTotal = price * quantity;
        subtotal += lineTotal;
        if (!Number.isSafeInteger(lineTotal) || !Number.isSafeInteger(subtotal)) {
          throw new HttpsError("failed-precondition", "Order total is too large.");
        }

        orderItems.push({
          productId: product.id,
          name,
          imageUrl,
          categoryId,
          price,
          quantity,
          lineTotal,
        });
      }

      const shippingFee = calculateShippingFee(subtotal);
      const total = subtotal + shippingFee;
      if (!Number.isSafeInteger(total)) {
        throw new HttpsError("failed-precondition", "Order total is too large.");
      }

      const orderReference = firestore.collection("orders").doc();
      transaction.create(orderReference, {
        userId: uid,
        customerName: userSnapshot.get("fullName") || checkout.recipientName,
        customerEmail: userSnapshot.get("email") || "",
        recipientName: checkout.recipientName,
        phone: checkout.phone,
        address: checkout.address,
        note: checkout.note,
        items: orderItems,
        subtotal,
        shippingFee,
        discount: 0,
        couponCode: "",
        paymentMethod: "cod",
        total,
        status: "pending",
        stockUpdates: Object.fromEntries(
          cartItems.map(({ document, quantity }) => [document.id, quantity]),
        ),
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      cartItems.forEach(({ document }, index) => {
        transaction.update(productSnapshots[index].ref, {
          stock: productSnapshots[index].get("stock") - cartItems[index].quantity,
          soldCount:
            (productSnapshots[index].get("soldCount") || 0) + cartItems[index].quantity,
          updatedAt: FieldValue.serverTimestamp(),
        });
        transaction.delete(document.ref);
      });
      transaction.create(requestReference, {
        orderId: orderReference.id,
        subtotal,
        shippingFee,
        total,
        createdAt: FieldValue.serverTimestamp(),
      });

      return { orderId: orderReference.id, subtotal, shippingFee, total };
    });
  } catch (error) {
    if (error instanceof HttpsError) {
      throw error;
    }
    if (error instanceof CheckoutInputError) {
      throw new HttpsError(error.code, error.message);
    }
    console.error("placeOrder failed", { uid, error });
    throw new HttpsError("internal", "Unable to place the order.");
  }
});

exports.updateOrderStatus = onCall(async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in before managing orders.");
  }

  const { orderId, status } = request.data || {};
  if (
    typeof orderId !== "string" ||
    orderId.length < 1 ||
    orderId.length > 128 ||
    !/^[A-Za-z0-9_-]+$/.test(orderId) ||
    !isOrderStatus(status)
  ) {
    throw new HttpsError("invalid-argument", "Invalid order or status.");
  }

  const uid = request.auth.uid;
  const orderReference = firestore.collection("orders").doc(orderId);
  const adminReference = firestore.collection("users").doc(uid);

  try {
    return await firestore.runTransaction(async (transaction) => {
      const [adminSnapshot, orderSnapshot] = await Promise.all([
        transaction.get(adminReference),
        transaction.get(orderReference),
      ]);
      const role = adminSnapshot.exists ? adminSnapshot.get("role") : null;
      if (!isOrderAdmin(role)) {
        throw new HttpsError("permission-denied", "Order management access required.");
      }
      if (!orderSnapshot.exists) {
        throw new HttpsError("not-found", "Order not found.");
      }

      const previousStatus = orderSnapshot.get("status");
      if (previousStatus === status) {
        return { orderId, status, unchanged: true };
      }
      if (!canTransitionOrderStatus(previousStatus, status)) {
        throw new HttpsError(
          "failed-precondition",
          "This order status transition is not allowed.",
        );
      }

      const stockToRestore = new Map();
      if (status === "cancelled") {
        const items = orderSnapshot.get("items");
        if (!Array.isArray(items) || items.length < 1 || items.length > MAX_CART_ITEMS) {
          throw new HttpsError("failed-precondition", "Invalid order items.");
        }
        for (const item of items) {
          if (
            !item ||
            typeof item.productId !== "string" ||
            !/^[A-Za-z0-9_-]+$/.test(item.productId) ||
            !Number.isSafeInteger(item.quantity) ||
            item.quantity < 1 ||
            item.quantity > MAX_QUANTITY
          ) {
            throw new HttpsError("failed-precondition", "Invalid order item.");
          }
          const nextQuantity = (stockToRestore.get(item.productId) || 0) + item.quantity;
          if (!Number.isSafeInteger(nextQuantity)) {
            throw new HttpsError("failed-precondition", "Invalid order quantity.");
          }
          stockToRestore.set(item.productId, nextQuantity);
        }
      }

      const products = new Map();
      if (stockToRestore.size > 0) {
        const productSnapshots = await Promise.all(
          [...stockToRestore.keys()].map((productId) =>
            transaction.get(firestore.collection("products").doc(productId)),
          ),
        );
        for (const productSnapshot of productSnapshots) {
          if (!productSnapshot.exists) {
            continue;
          }
          const stock = productSnapshot.get("stock");
          if (!Number.isSafeInteger(stock) || stock < 0) {
            throw new HttpsError(
              "failed-precondition",
              "Unable to restore stock for a cancelled order.",
            );
          }
          const restoredStock = stock + stockToRestore.get(productSnapshot.id);
          const soldCount = productSnapshot.get("soldCount") || 0;
          if (!Number.isSafeInteger(soldCount) || soldCount < 0) {
            throw new HttpsError(
              "failed-precondition",
              "Unable to update sales count for a cancelled order.",
            );
          }
          const adjustedSoldCount = Math.max(
            0,
            soldCount - stockToRestore.get(productSnapshot.id),
          );
          if (!Number.isSafeInteger(restoredStock)) {
            throw new HttpsError("failed-precondition", "Restored stock is too large.");
          }
          products.set(productSnapshot.ref, {
            stock: restoredStock,
            soldCount: adjustedSoldCount,
          });
        }
      }

      const historyReference = orderReference
        .collection("statusHistory")
        .doc(`${previousStatus}_${status}`);
      transaction.update(orderReference, {
        status,
        updatedAt: FieldValue.serverTimestamp(),
      });
      transaction.create(historyReference, {
        from: previousStatus,
        to: status,
        changedBy: uid,
        changedAt: FieldValue.serverTimestamp(),
      });
      products.forEach((product, productReference) => {
        transaction.update(productReference, {
          stock: product.stock,
          soldCount: product.soldCount,
          updatedAt: FieldValue.serverTimestamp(),
        });
      });

      return { orderId, status, unchanged: false };
    });
  } catch (error) {
    if (error instanceof HttpsError) {
      throw error;
    }
    console.error("updateOrderStatus failed", { uid, orderId, error });
    throw new HttpsError("internal", "Unable to update the order.");
  }
});

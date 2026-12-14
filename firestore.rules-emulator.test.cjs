const fs = require("node:fs");
const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const {
  collection,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  updateDoc,
  where,
  writeBatch,
  runTransaction,
  serverTimestamp,
} = require("firebase/firestore");

async function main() {
  const count = Number(process.env.ITEM_COUNT || 9);
  const env = await initializeTestEnvironment({
    projectId: "demo-autoshop",
    firestore: { host: "127.0.0.1", port: 8080, rules: fs.readFileSync("firestore.rules", "utf8") },
  });
  try {
    await env.clearFirestore();
    await env.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, "users/customer-1"), { role: "customer", email: "customer@example.com", fullName: "Test Customer" });
      await setDoc(doc(db, "users/admin-1"), { role: "admin", email: "admin@example.com", fullName: "Test Admin" });
      await setDoc(doc(db, "users/staff-1"), { role: "order_staff", email: "staff@example.com", fullName: "Test Staff" });
      await setDoc(doc(db, "users/customer-2"), { role: "customer", email: "other@example.com", fullName: "Other Customer" });
      for (let i = 0; i < count; i++) {
        await setDoc(doc(db, `products/product-${i}`), {
          name: `Product ${i}`, imageUrl: "", categoryId: "parts", price: 1000,
          isActive: true, stock: 10, soldCount: 0,
        });
      }
    });

    const uid = "customer-1";
    const adminUid = "admin-1";
    const orderId = "checkout-rules-test";
    const customerDb = env.authenticatedContext(uid).firestore();
    const adminDb = env.authenticatedContext(adminUid).firestore();
    const items = Array.from({ length: count }, (_, i) => ({
      productId: `product-${i}`, name: `Product ${i}`, imageUrl: "",
      categoryId: "parts", price: 1000, quantity: 1, lineTotal: 1000,
    }));
    const stockUpdates = Object.fromEntries(items.map(({ productId, quantity }) => [productId, quantity]));
    const itemIndices = Object.fromEntries(items.map(({ productId }, index) => [productId, index]));
    const order = (tampered, ownerId = uid, ownerEmail = "customer@example.com") => {
      const orderItems = items.map((item) => ({ ...item }));
      if (tampered) {
        orderItems[0].price = 1;
        orderItems[0].lineTotal = 1;
      }
      const subtotal = orderItems.reduce((sum, item) => sum + item.lineTotal, 0);
      return {
        userId: ownerId,
        customerName: ownerId === adminUid ? "Test Admin" : "Test Customer",
        customerEmail: ownerEmail,
        recipientName: "Test Customer", phone: "0912345678", address: "Test address",
        note: "", items: orderItems, subtotal, shippingFee: 30000, discount: 0,
        couponCode: "", paymentMethod: "cod", total: subtotal + 30000,
        status: "reserving", requestId: "test_request_identifier_123", stockUpdates,
        itemIndices, stockApplied: {}, lastAppliedProductId: "",
        verifiedSubtotal: 0,
        createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
      };
    };
    async function createOrder(
      tampered,
      database = customerDb,
      targetOrderId = orderId,
      ownerId = uid,
      ownerEmail = "customer@example.com",
    ) {
      const batch = writeBatch(database);
      batch.set(doc(database, "orders", targetOrderId), order(tampered, ownerId, ownerEmail));
      return batch.commit();
    }
    async function applyInventory(selectedItems = items, database = customerDb) {
      for (const item of selectedItems) {
        await runTransaction(database, async (transaction) => {
          const productRef = doc(database, "products", item.productId);
          const orderRef = doc(database, "orders", orderId);
          const product = await transaction.get(productRef);
          const orderSnapshot = await transaction.get(orderRef);
          const stockApplied = {
            ...orderSnapshot.data().stockApplied,
            [item.productId]: true,
          };
          transaction.update(productRef, {
            stock: product.data().stock - item.quantity,
            soldCount: 1,
            lastOrderId: orderId,
            updatedAt: serverTimestamp(),
          });
          transaction.update(orderRef, {
            stockApplied,
            lastAppliedProductId: item.productId,
            verifiedSubtotal:
              orderSnapshot.data().verifiedSubtotal + item.lineTotal,
          });
        });
      }
    }

    await assertSucceeds(createOrder(true));
    await assertFails(applyInventory());
    await env.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`orders/${orderId}`).delete();
    });
    console.log("PASS: modified product price rejected during inventory reservation");
    await assertSucceeds(createOrder(false));
    await assertSucceeds(applyInventory(items.slice(0, 1)));
    await assertFails(
      updateDoc(doc(customerDb, "orders", orderId), {
        status: "pending",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(applyInventory(items.slice(1)));
    await assertSucceeds(
      updateDoc(doc(customerDb, "orders", orderId), {
        status: "pending",
        updatedAt: serverTimestamp(),
      }),
    );
    console.log(`PASS: ${count}-product checkout accepted`);
    const savedOrder = await getDoc(doc(customerDb, "orders", orderId));
    if (!savedOrder.exists() || savedOrder.data().items.length !== count) {
      throw new Error("Committed order data was incomplete");
    }
    await assertSucceeds(getDoc(doc(customerDb, "orders", orderId)));
    await assertFails(
      getDoc(doc(env.authenticatedContext("customer-2").firestore(), "orders", orderId)),
    );
    console.log("PASS: customers can read only their own order");

    await assertFails(
      createOrder(false, adminDb, "admin-order-must-fail", adminUid, "admin@example.com"),
    );
    console.log("PASS: admin cannot create a customer order");
    await assertFails(
      createOrder(
        false,
        env.unauthenticatedContext().firestore(),
        "unauthenticated-order",
      ),
    );
    console.log("PASS: unauthenticated user cannot create an order");

    await assertFails(
      updateDoc(doc(customerDb, "orders", orderId), {
        status: "paid",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(doc(customerDb, "orders", orderId), {
        status: "completed",
        updatedAt: serverTimestamp(),
      }),
    );
    const customerBatch = writeBatch(customerDb);
    customerBatch.update(doc(customerDb, "orders", orderId), {
      status: "confirmed",
      updatedAt: serverTimestamp(),
    });
    customerBatch.set(doc(customerDb, "orders", orderId, "statusHistory", "pending_confirmed"), {
      from: "pending",
      to: "confirmed",
      changedBy: uid,
      changedAt: serverTimestamp(),
    });
    await assertFails(customerBatch.commit());
    console.log("PASS: customer cannot update order status");

    const adminBatch = writeBatch(adminDb);
    adminBatch.update(doc(adminDb, "orders", orderId), {
      status: "confirmed",
      updatedAt: serverTimestamp(),
    });
    adminBatch.set(doc(adminDb, "orders", orderId, "statusHistory", "pending_confirmed"), {
      from: "pending",
      to: "confirmed",
      changedBy: adminUid,
      changedAt: serverTimestamp(),
    });
    await assertSucceeds(adminBatch.commit());
    console.log("PASS: admin can update status with matching history");

    const staffDb = env.authenticatedContext("staff-1").firestore();
    const staffBatch = writeBatch(staffDb);
    staffBatch.update(doc(staffDb, "orders", orderId), {
      status: "shipping",
      updatedAt: serverTimestamp(),
    });
    staffBatch.set(doc(staffDb, "orders", orderId, "statusHistory", "confirmed_shipping"), {
      from: "confirmed",
      to: "shipping",
      changedBy: "staff-1",
      changedAt: serverTimestamp(),
    });
    await assertFails(staffBatch.commit());
    console.log("PASS: order_staff cannot update status");

    const reviewId = `${orderId}_product-0`;
    const reviewData = (rating = 5, comment = "Great product") => ({
      productId: "product-0",
      orderId,
      userId: uid,
      customerName: "Test Customer",
      rating,
      comment,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await assertFails(
      setDoc(doc(customerDb, "productReviews", reviewId), reviewData()),
    );
    console.log("PASS: review is denied before order delivery");

    async function advanceOrderStatus(from, to) {
      const batch = writeBatch(adminDb);
      batch.update(doc(adminDb, "orders", orderId), {
        status: to,
        updatedAt: serverTimestamp(),
      });
      batch.set(
        doc(adminDb, "orders", orderId, "statusHistory", `${from}_${to}`),
        {
          from,
          to,
          changedBy: adminUid,
          changedAt: serverTimestamp(),
        },
      );
      await assertSucceeds(batch.commit());
    }

    await advanceOrderStatus("confirmed", "shipping");
    await advanceOrderStatus("shipping", "paid");
    await advanceOrderStatus("paid", "completed");
    await assertSucceeds(
      setDoc(doc(customerDb, "productReviews", reviewId), reviewData()),
    );
    await assertFails(
      setDoc(doc(customerDb, "productReviews", reviewId), reviewData(4, "Duplicate")),
    );
    await assertFails(
      setDoc(
        doc(customerDb, "productReviews", `${orderId}_not-purchased`),
        { ...reviewData(), productId: "not-purchased" },
      ),
    );
    await assertFails(
      setDoc(
        doc(
          env.authenticatedContext("customer-2").firestore(),
          "productReviews",
          `${orderId}_product-0`,
        ),
        {
          ...reviewData(),
          userId: "customer-2",
          customerName: "Other Customer",
        },
      ),
    );
    console.log("PASS: eligible customer may review a purchased product once");

    await assertSucceeds(
      updateDoc(doc(customerDb, "productReviews", reviewId), {
        rating: 4,
        comment: "Updated review",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(doc(env.authenticatedContext("customer-2").firestore(), "productReviews", reviewId), {
        rating: 1,
        comment: "Not my review",
        updatedAt: serverTimestamp(),
      }),
    );
    const savedReview = await getDoc(doc(customerDb, "productReviews", reviewId));
    if (
      !savedReview.exists() ||
      savedReview.data().rating !== 4 ||
      savedReview.data().comment !== "Updated review"
    ) {
      throw new Error("Review update was not persisted");
    }
    const productReviews = await getDocs(
      query(
        collection(customerDb, "productReviews"),
        where("productId", "==", "product-0"),
      ),
    );
    if (productReviews.size !== 1) {
      throw new Error("Product review feed contains an unexpected review count");
    }
    console.log("PASS: owner may edit one review and product feed reflects it");
  } finally {
    await env.cleanup();
  }
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});

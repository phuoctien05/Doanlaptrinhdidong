"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const {
  canTransitionOrderStatus,
  isOrderAdmin,
  isOrderStatus,
} = require("../src/orderStatus");

test("order statuses allow only the forward workflow and pre-shipping cancellation", () => {
  assert.equal(canTransitionOrderStatus("pending", "confirmed"), true);
  assert.equal(canTransitionOrderStatus("pending", "cancelled"), true);
  assert.equal(canTransitionOrderStatus("confirmed", "shipping"), true);
  assert.equal(canTransitionOrderStatus("confirmed", "cancelled"), true);
  assert.equal(canTransitionOrderStatus("shipping", "paid"), true);
  assert.equal(canTransitionOrderStatus("paid", "completed"), true);
  assert.equal(canTransitionOrderStatus("shipping", "cancelled"), false);
  assert.equal(canTransitionOrderStatus("paid", "cancelled"), false);
  assert.equal(canTransitionOrderStatus("completed", "pending"), false);
  assert.equal(canTransitionOrderStatus("cancelled", "confirmed"), false);
});

test("unknown order statuses are rejected", () => {
  assert.equal(isOrderStatus("pending"), true);
  assert.equal(isOrderStatus("refunded"), false);
  assert.equal(canTransitionOrderStatus("unknown", "pending"), false);
});

test("only admins may update order status", () => {
  assert.equal(isOrderAdmin("admin"), true);
  assert.equal(isOrderAdmin("order_staff"), false);
  assert.equal(isOrderAdmin("customer"), false);
  assert.equal(isOrderAdmin(null), false);
});

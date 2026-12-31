"use strict";

const contract = require("../../contract/firebase-rtdb-contract.json");

function contractPath(name, values = {}) {
  const template = contract.paths[name];
  if (typeof template !== "string") {
    throw new Error(`Database path ${name} is missing from the shared Firebase contract.`);
  }
  const used = new Set();
  const path = template.replace(/\{([A-Za-z0-9_]+)\}/g, (_match, key) => {
    if (!Object.hasOwn(values, key)) {
      throw new Error(`Database path ${name} requires parameter ${key}.`);
    }
    used.add(key);
    return String(values[key]);
  });
  if (Object.keys(values).some((key) => !used.has(key))) {
    throw new Error(`Database path ${name} received an undeclared parameter.`);
  }
  return path;
}

function isObject(value) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function matchesType(value, type) {
  if (type.includes("|")) return type.split("|").some((option) => matchesType(value, option));
  switch (type) {
    case "string":
      return typeof value === "string";
    case "boolean":
      return typeof value === "boolean";
    case "integer":
      return Number.isSafeInteger(value);
    case "positiveInteger":
      return Number.isSafeInteger(value) && value > 0;
    case "nonNegativeInteger":
    case "epochMilliseconds":
      return Number.isSafeInteger(value) && value >= 0;
    case "object":
      return isObject(value);
    case "object[]":
      return Array.isArray(value) && value.every(isObject);
    case "string[]":
      return Array.isArray(value) && value.every((item) => typeof item === "string");
    case "Wallet":
      return isObject(value) &&
        contract.wallet.balanceFields.every((field) =>
          matchesType(value[field], contract.wallet.fields[field])) &&
        ["updatedAt", "updatedBy"].every((field) =>
          !Object.hasOwn(value, field) || matchesType(value[field], contract.wallet.fields[field]));
    default:
      return value === type;
  }
}

function assertRequest(name, data) {
  const definition = contract.callables[name];
  if (!definition) throw new Error(`Callable ${name} is missing from the shared Firebase contract.`);
  const input = data == null ? {} : data;
  if (!isObject(input)) {
    const error = new TypeError("Callable request data must be an object.");
    error.code = "invalid-argument";
    throw error;
  }
  for (const [field, type] of Object.entries(definition.request.required)) {
    if (!Object.hasOwn(input, field) || !matchesType(input[field], type)) {
      const error = new TypeError(`Callable ${name} requires ${field} (${type}).`);
      error.code = "invalid-argument";
      throw error;
    }
  }
  for (const [field, type] of Object.entries(definition.request.optional)) {
    if (Object.hasOwn(input, field) && input[field] !== null && !matchesType(input[field], type)) {
      const error = new TypeError(`Callable ${name} field ${field} must be ${type}.`);
      error.code = "invalid-argument";
      throw error;
    }
  }
  const allowedFields = new Set([
    ...Object.keys(definition.request.required),
    ...Object.keys(definition.request.optional),
  ]);
  const unexpectedField = Object.keys(input).find((field) => !allowedFields.has(field));
  if (unexpectedField) {
    const error = new TypeError(`Callable ${name} does not accept field ${unexpectedField}.`);
    error.code = "invalid-argument";
    throw error;
  }
}

function assertResponse(name, value) {
  const definition = contract.callables[name];
  if (!definition || !isObject(value)) {
    throw new TypeError(`Callable ${name} returned a non-object response.`);
  }
  for (const [field, type] of Object.entries(definition.response)) {
    if (!Object.hasOwn(value, field) || !matchesType(value[field], type)) {
      let detail = "";
      if (type === "Wallet" && isObject(value[field])) {
        const invalidWalletField = contract.wallet.balanceFields.find((walletField) =>
          !matchesType(value[field][walletField], contract.wallet.fields[walletField]));
        if (invalidWalletField) {
          const invalidValue = value[field][invalidWalletField];
          detail = ` (${invalidWalletField}: ${typeof invalidValue}/${invalidValue?.constructor?.name || "null"})`;
        }
      }
      throw new TypeError(`Callable ${name} returned an invalid ${field} response field${detail}.`);
    }
  }
  const unexpectedField = Object.keys(value).find((field) => !Object.hasOwn(definition.response, field));
  if (unexpectedField) {
    throw new TypeError(`Callable ${name} returned undeclared response field ${unexpectedField}.`);
  }
}

module.exports = {
  assertRequest,
  assertResponse,
  contractPath,
  contract,
};

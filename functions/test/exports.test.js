"use strict";

const assert = require("node:assert/strict");
const Module = require("node:module");
const test = require("node:test");
const contract = require("../../contract/firebase-rtdb-contract.json");

test("callable endpoints are exported when the Functions module loads", () => {
  const originalLoad = Module._load;
  const adminApp = {};
  const modules = {
    "firebase-admin/app": {
      initializeApp(options) {
        assert.equal(
          options.databaseURL,
          contract.databaseUrl,
        );
        return adminApp;
      },
    },
    "firebase-admin/auth": { getAuth() {} },
    "firebase-admin/database": {
      getDatabase(app, url) {
        assert.equal(app, adminApp);
        assert.equal(url, contract.databaseUrl);
        return {};
      },
    },
    "firebase-functions": { logger: { error() {} } },
    "firebase-functions/v2": { setGlobalOptions() {} },
    "firebase-functions/v2/https": {
      HttpsError: class HttpsError extends Error {
        constructor(code, message) {
          super(message);
          this.code = code;
        }
      },
      onCall: (_options, handler) => handler,
    },
  };

  Module._load = function (request, parent, isMain) {
    if (Object.hasOwn(modules, request)) return modules[request];
    return originalLoad.call(this, request, parent, isMain);
  };
  let endpoints;
  try {
    endpoints = require("../index");
  } finally {
    Module._load = originalLoad;
    delete require.cache[require.resolve("../index")];
  }

  assert.deepEqual(Object.keys(endpoints).sort(), Object.keys(contract.callables).sort());
  for (const endpoint of Object.keys(contract.callables)) {
    assert.equal(typeof endpoints[endpoint], "function", `${endpoint} should be exported`);
  }
});

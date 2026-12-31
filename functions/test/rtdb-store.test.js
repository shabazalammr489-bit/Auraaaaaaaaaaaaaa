"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const { RtdbStore } = require("../src/rtdb-store");

function clone(value) {
  return value == null ? value : JSON.parse(JSON.stringify(value));
}

function lookup(root, path) {
  return path.split("/").filter(Boolean).reduce((node, key) => node?.[key], root);
}

function write(root, path, value) {
  const keys = path.split("/").filter(Boolean);
  let node = root;
  for (const key of keys.slice(0, -1)) node = node[key] ||= {};
  node[keys.at(-1)] = clone(value);
}

class FakeDatabase {
  constructor(value = {}) {
    this.value = value;
    this.counter = 0;
  }

  ref(path = "") {
    const database = this;
    return {
      push() {
        return { key: `generated-${++database.counter}` };
      },
      async once() {
        const value = path ? lookup(database.value, path) : database.value;
        return { val: () => clone(value) };
      },
      async set(value) {
        if (path) write(database.value, path, value);
        else database.value = clone(value);
      },
      async update(values) {
        const current = path ? lookup(database.value, path) || {} : database.value;
        const next = { ...current };
        for (const [key, value] of Object.entries(values)) {
          if (value === null) delete next[key];
          else next[key] = clone(value);
        }
        if (path) write(database.value, path, next);
        else database.value = next;
      },
      async transaction(updater) {
        const current = path ? lookup(database.value, path) : database.value;
        const next = updater(clone(current));
        if (next === undefined) return { committed: false, snapshot: { val: () => clone(current) } };
        if (path) write(database.value, path, next);
        else database.value = clone(next);
        return { committed: true, snapshot: { val: () => clone(next) } };
      },
    };
  }
}

test("adminSystem RTDB transactions preserve stable keyed-map paths", async () => {
  const database = new FakeDatabase({ adminSystem: { owner: { uid: "head-owner" } } });
  const store = new RtdbStore(database);
  const ownerRef = store.collection("adminSystem").doc("owner");
  const roleRef = ownerRef.collection("roles").doc("role-a");
  await store.runTransaction(async (transaction) => {
    const owner = await transaction.get(ownerRef);
    assert.equal(owner.get("uid"), "head-owner");
    transaction.create(roleRef, {
      name: "Moderator",
      status: "active",
      permissionOverrides: { "users.suspend": false },
    });
  });
  const persistedRole = database.value.adminSystem.owner.roles["role-a"];
  assert.deepEqual(persistedRole, {
    name: "Moderator",
    status: "active",
    permissionOverrides: { "users%2Esuspend": false },
  });
  assert.deepEqual((await roleRef.get()).get("permissionOverrides"), { "users.suspend": false });
  assert.equal(database.value.adminSystem.owner.uid, "head-owner");
});

test("transactions spanning adminSystem and a user are committed against the RTDB root", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "head-owner" } },
    users: { target: { status: "active" } },
  });
  const store = new RtdbStore(database);
  const ownerRef = store.collection("adminSystem").doc("owner");
  const userRef = store.collection("users").doc("target");
  await store.runTransaction(async (transaction) => {
    const [owner, user] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(userRef),
    ]);
    assert.equal(owner.get("uid"), "head-owner");
    transaction.update(userRef, { status: "frozen" });
    transaction.update(ownerRef, { lastAction: user.get("status") });
  });
  assert.equal(database.value.users.target.status, "frozen");
  assert.equal(database.value.adminSystem.owner.lastAction, "active");
});

test("query facade applies equality filters and ordering to collection maps", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { admins: {
      first: { status: "active", createdAt: 1 },
      second: { status: "active", createdAt: 2 },
      third: { status: "suspended", createdAt: 3 },
    } } },
  });
  const store = new RtdbStore(database);
  const page = await store.collection("adminSystem/owner/admins")
    .where("status", "==", "active")
    .orderBy("createdAt", "desc")
    .limit(1)
    .get();
  assert.deepEqual(page.docs.map((document) => document.id), ["second"]);
});

test("document paths encode contract-provided dynamic RTDB key segments", async () => {
  const database = new FakeDatabase();
  const store = new RtdbStore(database);
  const userRef = store.document("users/user.with.dot");
  assert.equal(userRef.path, "users/user%2Ewith%2Edot");
  await userRef.set({ status: "active" });
  assert.equal(database.value.users["user%2Ewith%2Edot"].status, "active");
});

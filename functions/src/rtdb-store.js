"use strict";

const DELETE = Symbol("delete");

function encodeRtdbKey(key) {
  const value = String(key);
  if (/^(0|[1-9]\d*)$/.test(value)) return `%n${value}`;
  return value.replace(/[%.$#\/\[\]]/g, (character) =>
    `%${character.charCodeAt(0).toString(16).padStart(2, "0").toUpperCase()}`,
  );
}

function decodeRtdbKey(key) {
  if (/^%n(0|[1-9]\d*)$/.test(key)) return key.slice(2);
  try {
    return decodeURIComponent(key);
  } catch {
    return key;
  }
}

class StoreTimestamp {
  constructor(milliseconds) {
    this.milliseconds = Number(milliseconds);
  }

  static fromMillis(milliseconds) {
    return new StoreTimestamp(milliseconds);
  }

  static now() {
    return new StoreTimestamp(Date.now());
  }

  toMillis() {
    return this.milliseconds;
  }
}

const FieldValue = Object.freeze({
  delete: () => DELETE,
  serverTimestamp: () => new StoreTimestamp(Date.now()),
});

const Timestamp = Object.freeze({
  fromMillis: (milliseconds) => new StoreTimestamp(milliseconds),
  now: () => new StoreTimestamp(Date.now()),
});

function clone(value) {
  return value == null ? value : JSON.parse(JSON.stringify(value));
}

function canonical(value) {
  if (Array.isArray(value)) return value.map(canonical);
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.keys(value).sort().map((key) => [key, canonical(value[key])]),
    );
  }
  return value;
}

function stableJson(value) {
  return JSON.stringify(canonical(value ?? null));
}

function toStored(value) {
  if (value instanceof StoreTimestamp) return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (Array.isArray(value)) return value.map(toStored);
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value)
        .filter(([, child]) => child !== undefined && child !== DELETE)
        .map(([key, child]) => [encodeRtdbKey(key), toStored(child)]),
    );
  }
  return value;
}

function hydrate(value) {
  if (Array.isArray(value)) return value.map(hydrate);
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value).map(([key, child]) => [
        decodeRtdbKey(key),
        /(?:At|Until|expiresAt)$/i.test(key) && typeof child === "number"
          ? new StoreTimestamp(child)
          : hydrate(child),
      ]),
    );
  }
  return value;
}

function pathValue(root, path) {
  return path.split("/").filter(Boolean).reduce(
    (value, key) => (value == null ? undefined : value[key]),
    root,
  );
}

function putPath(root, path, value, { merge = false, update = false } = {}) {
  const keys = path.split("/").filter(Boolean);
  let node = root;
  for (const key of keys.slice(0, -1)) {
    if (!node[key] || typeof node[key] !== "object") node[key] = {};
    node = node[key];
  }
  const key = keys.at(-1);
  if (update && (node[key] == null || typeof node[key] !== "object")) {
    throw new Error(`Cannot update missing RTDB record: ${path}`);
  }
  const current = node[key] && typeof node[key] === "object" ? node[key] : {};
  const stored = toStored(value);
  if (merge || update) {
    const next = { ...current };
    for (const [field, child] of Object.entries(value || {})) {
      if (child === DELETE) delete next[field];
      else if (child !== undefined) next[field] = toStored(child);
    }
    node[key] = next;
  } else {
    node[key] = stored;
  }
}

function removePath(root, path) {
  const keys = path.split("/").filter(Boolean);
  let node = root;
  for (const key of keys.slice(0, -1)) {
    if (node == null) return;
    node = node[key];
  }
  if (node) delete node[keys.at(-1)];
}

function fieldValue(record, path) {
  return path.split(".").reduce((value, key) => value?.[key], record);
}

class DocumentSnapshot {
  constructor(ref, value) {
    this.ref = ref;
    this.id = ref.id;
    this.value = value == null ? null : value;
    this.exists = value != null;
  }

  data() {
    return this.exists ? hydrate(clone(this.value)) : undefined;
  }

  get(field) {
    return fieldValue(this.data(), field);
  }
}

class QuerySnapshot {
  constructor(docs) {
    this.docs = docs;
    this.size = docs.length;
    this.empty = docs.length === 0;
  }

  forEach(callback) {
    this.docs.forEach(callback);
  }
}

class Query {
  constructor(store, path, constraints = {}) {
    this.store = store;
    this.path = path;
    this.constraints = constraints;
  }

  where(field, operator, value) {
    return new Query(this.store, this.path, {
      ...this.constraints,
      filters: [...(this.constraints.filters || []), { field, operator, value }],
    });
  }

  orderBy(field, direction = "asc") {
    return new Query(this.store, this.path, {
      ...this.constraints,
      order: { field, direction },
    });
  }

  limit(count) {
    return new Query(this.store, this.path, { ...this.constraints, limit: count });
  }

  startAfter(snapshot) {
    return new Query(this.store, this.path, {
      ...this.constraints,
      afterId: encodeRtdbKey(snapshot.id),
    });
  }

  async get() {
    return this.store.querySnapshot(this.path, this.constraints);
  }

  count() {
    const query = this;
    return {
      get: async () => {
        const snapshot = await query.get();
        return { data: () => ({ count: snapshot.size }) };
      },
    };
  }
}

class CollectionReference extends Query {
  constructor(store, path) {
    super(store, path);
    this.path = path;
  }

  doc(id) {
    const key = id || this.store.database.ref(this.path).push().key;
    if (typeof key !== "string" || !key || key.length > 512) {
      throw new TypeError("Invalid RTDB record ID.");
    }
    return new DocumentReference(this.store, `${this.path}/${encodeRtdbKey(key)}`);
  }

  async add(value) {
    const ref = this.doc();
    await ref.set(value);
    return ref;
  }
}

class DocumentReference {
  constructor(store, path) {
    this.store = store;
    this.path = path;
    this.id = decodeRtdbKey(path.split("/").at(-1));
  }

  collection(name) {
    return new CollectionReference(this.store, `${this.path}/${name}`);
  }

  async get() {
    const snapshot = await this.store.database.ref(this.path).once("value");
    return new DocumentSnapshot(this, snapshot.val());
  }

  async set(value, options = {}) {
    const ref = this.store.database.ref(this.path);
    if (options.merge) await ref.update(toStored(value));
    else await ref.set(toStored(value));
  }

  async create(value) {
    const ref = this.store.database.ref(this.path);
    const result = await ref.transaction((current) => current == null ? toStored(value) : undefined);
    if (!result.committed) throw new Error(`RTDB record already exists: ${this.path}`);
  }

  async update(value) {
    const updates = {};
    for (const [key, child] of Object.entries(value)) {
      updates[key] = child === DELETE ? null : toStored(child);
    }
    await this.store.database.ref(this.path).update(updates);
  }
}

class Transaction {
  constructor(store, root, scope) {
    this.store = store;
    this.root = root;
    this.scope = scope;
    this.externalRead = false;
  }

  valueAt(ref) {
    const path = ref.path;
    if (path === this.scope) return this.root;
    if (path.startsWith(`${this.scope}/`)) return pathValue(this.root, path.slice(this.scope.length + 1));
    if (!this.isInScope(path)) this.externalRead = true;
    return pathValue(this.root, path);
  }

  async get(ref) {
    if (ref instanceof Query) {
      if (!this.isInScope(ref.path)) this.externalRead = true;
      const records = this.valueAt(ref) || {};
      const docs = Object.entries(records).map(([id, value]) => [
        id,
        value,
      ]);
      return this.store.makeQuerySnapshot(ref.path, ref.constraints, docs);
    }
    if (!this.isInScope(ref.path)) this.externalRead = true;
    return new DocumentSnapshot(ref, this.valueAt(ref));
  }

  isInScope(path) {
    return this.scope === "" || path === this.scope || path.startsWith(`${this.scope}/`);
  }

  create(ref, value) {
    if (this.valueAt(ref) != null) throw new Error(`RTDB record already exists: ${ref.path}`);
    this.write(ref, value);
  }

  set(ref, value, options = {}) {
    this.write(ref, value, options);
  }

  update(ref, value) {
    if (this.valueAt(ref) == null) throw new Error(`Cannot update missing RTDB record: ${ref.path}`);
    this.write(ref, value, { update: true });
  }

  delete(ref) {
    if (!this.isInScope(ref.path)) this.externalRead = true;
    const localPath = this.isInScope(ref.path)
      ? ref.path.slice(this.scope.length).replace(/^\/+/, "")
      : ref.path;
    removePath(this.root, localPath);
  }

  write(ref, value, options = {}) {
    if (!this.isInScope(ref.path)) this.externalRead = true;
    const localPath = this.isInScope(ref.path) ? ref.path.slice(this.scope.length).replace(/^\/+/, "") : ref.path;
    putPath(this.root, localPath, value, options);
  }
}

class RtdbStore {
  constructor(database) {
    this.database = database;
  }

  collection(path) {
    return new CollectionReference(this, path);
  }

  document(path) {
    if (typeof path !== "string" || !path.trim()) {
      throw new TypeError("A document path is required.");
    }
    const segments = path.split("/").filter(Boolean);
    if (segments.length === 0) throw new TypeError("A document path is required.");
    return new DocumentReference(this, segments.map(encodeRtdbKey).join("/"));
  }

  async querySnapshot(path, constraints) {
    const snapshot = await this.database.ref(path).once("value");
    const records = snapshot.val() || {};
    return this.makeQuerySnapshot(path, constraints, Object.entries(records));
  }

  makeQuerySnapshot(path, constraints, entries) {
    let rows = entries.map(([id, value]) => ({ id, value }));
    for (const filter of constraints.filters || []) {
      rows = rows.filter(({ value }) => {
        const actual = fieldValue(hydrate(value), filter.field);
        if (filter.operator === "==") return actual === filter.value;
        if (filter.operator === "in") return filter.value.includes(actual);
        return false;
      });
    }
    if (constraints.order) {
      const { field, direction } = constraints.order;
      rows.sort((a, b) => {
        const left = fieldValue(hydrate(a.value), field);
        const right = fieldValue(hydrate(b.value), field);
        const result = left === right ? a.id.localeCompare(b.id) : left < right ? -1 : 1;
        return direction === "desc" ? -result : result;
      });
    }
    if (constraints.afterId) {
      const index = rows.findIndex(({ id }) => id === constraints.afterId);
      if (index >= 0) rows = rows.slice(index + 1);
    }
    if (Number.isFinite(constraints.limit)) rows = rows.slice(0, constraints.limit);
    return new QuerySnapshot(rows.map(({ id, value }) =>
      new DocumentSnapshot(new DocumentReference(this, `${path}/${id}`), value),
    ));
  }

  async runTransaction(callback, transactionScope = "adminSystem") {
    for (let attempt = 0; attempt < 8; attempt += 1) {
      const scope = transactionScope;
      const initialSnapshot = await this.database.ref(scope).once("value");
      const initialValue = clone(initialSnapshot.val());
      const initial = initialValue || {};
      const working = clone(initial);
      const transaction = new Transaction(this, working, scope);
      let result;
      try {
        result = await callback(transaction);
      } catch (error) {
        if (!transaction.externalRead) throw error;
      }
      let commitScope = scope;
      let expected = initialValue;
      let replacement = working;

      if (transaction.externalRead) {
        commitScope = "";
        const rootSnapshot = await this.database.ref().once("value");
        expected = clone(rootSnapshot.val());
        replacement = clone(expected) || {};
        const rootTransaction = new Transaction(this, replacement, commitScope);
        result = await callback(rootTransaction);
      }

      const ref = commitScope ? this.database.ref(commitScope) : this.database.ref();
      const expectedJson = stableJson(expected);
      const resultSnapshot = await ref.transaction((current) => {
        if (stableJson(current) !== expectedJson) return undefined;
        return replacement;
      }, undefined, false);
      if (resultSnapshot.committed) return result;
    }
    throw new Error("RTDB transaction could not commit after repeated concurrent updates.");
  }
}

module.exports = { FieldValue, RtdbStore, Timestamp, StoreTimestamp, encodeRtdbKey };

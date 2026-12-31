"use strict";

const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const contractPath = path.join(__dirname, "firebase-rtdb-contract.json");
const outputPath = path.join(
  root,
  "app/src/main/java/com/aistudio/auraai/vkpqrx/data/cloud/FirebaseContract.kt",
);
const contract = JSON.parse(fs.readFileSync(contractPath, "utf8"));

function constantName(value) {
  return value
    .replace(/([a-z0-9])([A-Z])/g, "$1_$2")
    .replace(/[^A-Za-z0-9]+/g, "_")
    .toUpperCase();
}

function renderPath(name, template) {
  const parameters = [...template.matchAll(/\{([A-Za-z0-9_]+)\}/g)].map((match) => match[1]);
  const kotlinPath = template.replace(/\{([A-Za-z0-9_]+)\}/g, (_match, parameter) => `$${parameter}`);
  if (parameters.length === 0) {
    return `        const val ${constantName(name)} = "${kotlinPath}"`;
  }
  const args = parameters.map((parameter) => `${parameter}: String`).join(", ");
  return `        fun ${name}(${args}) = "${kotlinPath}"`;
}

function render() {
  const pathMembers = Object.entries(contract.paths)
    .map(([name, template]) => renderPath(name, template))
    .join("\n");
  const callableMembers = Object.keys(contract.callables)
    .map((name) => `        const val ${constantName(name)} = "${name}"`)
    .join("\n");
  const callableNames = Object.keys(contract.callables)
    .map((name) => `"${name}"`)
    .join(", ");
  const walletFields = Object.keys(contract.wallet.fields)
    .map((name) => `        const val ${constantName(name)} = "${name}"`)
    .join("\n");
  const adminPermissionMembers = Object.entries(contract.adminPermissions || {})
    .map(([name, value]) => `        const val ${constantName(name)} = "${value}"`)
    .join("\n");
  const consumptionOrder = contract.wallet.autoConsumptionOrder.map((field) => `"${field}"`).join(", ");
  return `// Generated from contract/firebase-rtdb-contract.json. Do not edit by hand.
package Shabaz.aura.ai.data.cloud

internal object FirebaseContract {
    const val PROJECT_ID = "${contract.projectId}"
    const val DATABASE_URL = "${contract.databaseUrl}"
    const val FUNCTIONS_REGION = "${contract.functionsRegion}"

    object AdminPermissions {
${adminPermissionMembers}
    }

    object Paths {
${pathMembers}
    }

    object Wallet {
        const val DEFAULT_FREE_ALLOWANCE = ${contract.wallet.defaultFreeAllowance}L
        const val RESET_PERIOD_MS = ${contract.wallet.resetPeriodMs}L
${walletFields}
        val CONSUMPTION_ORDER = listOf(${consumptionOrder})
    }

    object Callables {
${callableMembers}
        val ALL = setOf(${callableNames})
    }
}
`;
}

const generated = render();
if (process.argv.includes("--check")) {
  const current = fs.existsSync(outputPath) ? fs.readFileSync(outputPath, "utf8") : "";
  if (current !== generated) {
    console.error("FirebaseContract.kt is stale; run node contract/generate-kotlin-contract.js.");
    process.exitCode = 1;
  }
} else {
  fs.mkdirSync(path.dirname(outputPath), { recursive: true });
  fs.writeFileSync(outputPath, generated);
}

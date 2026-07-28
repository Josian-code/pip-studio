#!/usr/bin/env node

import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const referenceRoot = process.env.HOTSPOT_REFERENCE_ROOT
  || "/Users/burningice/Desktop/热点";
const sourceDir = path.join(referenceRoot, "rss-bridge-2025-08-05/bridges");
const outputPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-parameters.snapshot.json",
);
const moduleRoot = process.env.HOTSPOT_AUDIT_MODULE_ROOT
  || "/tmp/hotspot-reference-audit";
const requireFromAuditModules = createRequire(path.join(moduleRoot, "package.json"));
const PhpParser = requireFromAuditModules("php-parser");

const INHERITED_CONSTANTS = new Map([
  ["LIMIT", {
    name: "Limit",
    type: "number",
    title: "Maximum number of items to return",
  }],
]);

function text(value) {
  return String(value ?? "").trim();
}

function walk(directory) {
  return fs.readdirSync(directory, { withFileTypes: true })
    .flatMap((entry) => {
      const filePath = path.join(directory, entry.name);
      if (entry.isDirectory()) {
        return walk(filePath);
      }
      return entry.name.endsWith("Bridge.php") ? [filePath] : [];
    })
    .sort();
}

function scalarKey(value) {
  if (value === null || value === undefined) {
    return "";
  }
  return String(value);
}

function phpValue(node, constantNodes, stack = new Set()) {
  if (!node) {
    return null;
  }
  if (["string", "number", "boolean"].includes(node.kind)) {
    return node.value;
  }
  if (node.kind === "nullkeyword") {
    return null;
  }
  if (node.kind === "identifier") {
    return node.name;
  }
  if (node.kind === "unary") {
    const value = Number(phpValue(node.what, constantNodes, stack));
    if (!Number.isFinite(value)) {
      return null;
    }
    return node.type === "-" ? -value : value;
  }
  if (node.kind === "staticlookup") {
    const constantName = text(node.offset?.name);
    if (!constantName || stack.has(constantName)) {
      return null;
    }
    if (constantNodes.has(constantName)) {
      const nextStack = new Set(stack);
      nextStack.add(constantName);
      return phpValue(constantNodes.get(constantName), constantNodes, nextStack);
    }
    return INHERITED_CONSTANTS.get(constantName) || null;
  }
  if (node.kind === "array") {
    const hasKeys = node.items.some((item) => item?.key);
    if (!hasKeys) {
      return node.items
        .filter(Boolean)
        .map((item) => phpValue(item.value, constantNodes, stack));
    }
    const result = {};
    for (const item of node.items) {
      if (!item) {
        continue;
      }
      const key = item.key
        ? scalarKey(phpValue(item.key, constantNodes, stack))
        : String(Object.keys(result).length);
      result[key] = phpValue(item.value, constantNodes, stack);
    }
    return result;
  }
  return null;
}

function parameterOptions(values) {
  if (!values || typeof values !== "object") {
    return [];
  }
  const options = [];
  for (const [label, value] of Object.entries(values)) {
    if (value && typeof value === "object" && !Array.isArray(value)) {
      for (const [childLabel, childValue] of Object.entries(value)) {
        if (["string", "number", "boolean"].includes(typeof childValue)) {
          options.push({
            label: `${label} / ${childLabel}`,
            value: String(childValue),
          });
        }
      }
    } else if (["string", "number", "boolean"].includes(typeof value)) {
      options.push({ label, value: String(value) });
    }
  }
  return options;
}

function parameterMetadata(value) {
  const source = value && typeof value === "object" && !Array.isArray(value)
    ? value
    : {};
  return {
    name: text(source.name),
    title: text(source.title),
    description: text(source.description),
    type: text(source.type) || "text",
    required: source.required === true,
    defaultValue: source.defaultValue ?? "",
    exampleValue: source.exampleValue ?? "",
    pattern: text(source.pattern),
    options: parameterOptions(source.values),
  };
}

function contextsFor(parameters) {
  if (!parameters || typeof parameters !== "object") {
    return { default: {} };
  }
  if (Array.isArray(parameters)) {
    const first = parameters[0];
    return {
      default: first && typeof first === "object" && !Array.isArray(first)
        ? first
        : {},
    };
  }
  return parameters;
}

if (!fs.existsSync(sourceDir)) {
  throw new Error(`RSS-Bridge source directory not found: ${sourceDir}`);
}

const parser = new PhpParser.Engine({
  parser: { extractDoc: true, suppressErrors: true },
  ast: { withPositions: false },
});
const bridges = {};
const parseErrors = [];

for (const filePath of walk(sourceDir)) {
  try {
    const ast = parser.parseCode(fs.readFileSync(filePath, "utf8"));
    const classNode = ast.children.find((item) => item.kind === "class");
    if (!classNode) {
      continue;
    }
    const constantNodes = new Map();
    for (const statement of classNode.body || []) {
      if (statement.kind !== "classconstant") {
        continue;
      }
      for (const constant of statement.constants || []) {
        constantNodes.set(constant.name.name, constant.value);
      }
    }
    const parameters = phpValue(constantNodes.get("PARAMETERS"), constantNodes);
    const contexts = {};
    for (const [contextName, contextParameters] of Object.entries(contextsFor(parameters))) {
      const properties = contextParameters
        && typeof contextParameters === "object"
        && !Array.isArray(contextParameters)
        ? contextParameters
        : {};
      contexts[contextName || "default"] = {
        parameters: Object.fromEntries(
          Object.entries(properties).map(([key, value]) => [
            key,
            parameterMetadata(value),
          ]),
        ),
      };
    }
    bridges[classNode.name.name] = {
      name: text(phpValue(constantNodes.get("NAME"), constantNodes)),
      uri: text(phpValue(constantNodes.get("URI"), constantNodes)),
      description: text(phpValue(constantNodes.get("DESCRIPTION"), constantNodes)),
      sourceFile: path.relative(referenceRoot, filePath).split(path.sep).join("/"),
      contexts,
    };
  } catch (error) {
    parseErrors.push({
      sourceFile: path.relative(referenceRoot, filePath).split(path.sep).join("/"),
      message: error.message,
    });
  }
}

const contextCount = Object.values(bridges)
  .reduce((count, bridge) => count + Object.keys(bridge.contexts).length, 0);
const parameterCount = Object.values(bridges)
  .flatMap((bridge) => Object.values(bridge.contexts))
  .reduce((count, context) => count + Object.keys(context.parameters).length, 0);
const snapshot = {
  schemaVersion: "rss-bridge-parameter-catalog-v1",
  sourceVersion: "rss-bridge-2025-08-05",
  bridgeCount: Object.keys(bridges).length,
  contextCount,
  parameterCount,
  parseErrors,
  bridges,
};

fs.writeFileSync(outputPath, `${JSON.stringify(snapshot, null, 2)}\n`);
console.log(JSON.stringify({
  outputPath,
  bridgeCount: snapshot.bridgeCount,
  contextCount,
  parameterCount,
  parseErrorCount: parseErrors.length,
}, null, 2));

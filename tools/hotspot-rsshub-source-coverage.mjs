import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import process from "node:process";

import ts from "../frontend/node_modules/typescript/lib/typescript.js";

const projectRoot = path.resolve(import.meta.dirname, "..");
const defaultSnapshotPath = path.join(
  projectRoot,
  "docs/product-planning/data/hotspot-reference-coverage/rsshub-routes.snapshot.json",
);
const defaultCatalogPath = path.join(
  projectRoot,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);

function text(value) {
  return String(value ?? "").trim();
}

function sourceRevision(sourceDir) {
  try {
    return text(execFileSync("git", ["-C", sourceDir, "rev-parse", "HEAD"], {
      encoding: "utf8",
      stdio: ["ignore", "pipe", "ignore"],
    }));
  } catch {
    return "";
  }
}

function parseArgs(argv) {
  const options = {
    sourceDir: "",
    snapshotPath: defaultSnapshotPath,
    catalogPath: defaultCatalogPath,
    outputPath: "",
  };
  const values = [...argv];
  while (values.length > 0) {
    const key = values.shift();
    const value = values.shift();
    if (!value) throw new Error(`missing value for ${key}`);
    if (key === "--source-dir") options.sourceDir = path.resolve(value);
    else if (key === "--snapshot") options.snapshotPath = path.resolve(value);
    else if (key === "--catalog") options.catalogPath = path.resolve(value);
    else if (key === "--output") options.outputPath = path.resolve(value);
    else throw new Error(`unsupported argument: ${key}`);
  }
  if (!options.sourceDir) throw new Error("--source-dir is required");
  return options;
}

function walkFiles(directory, result = []) {
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const filePath = path.join(directory, entry.name);
    if (entry.isDirectory()) walkFiles(filePath, result);
    else if (entry.isFile() && /[.]tsx?$/u.test(entry.name)) result.push(filePath);
  }
  return result;
}

function propertyName(node) {
  if (ts.isIdentifier(node) || ts.isStringLiteral(node)) return node.text;
  return "";
}

function unwrap(node) {
  let current = node;
  while (ts.isAsExpression(current)
      || ts.isSatisfiesExpression(current)
      || ts.isParenthesizedExpression(current)) {
    current = current.expression;
  }
  return current;
}

function stringValues(node, declarations) {
  const value = unwrap(node);
  if (ts.isStringLiteral(value) || ts.isNoSubstitutionTemplateLiteral(value)) {
    return [value.text];
  }
  if (ts.isArrayLiteralExpression(value)) {
    return value.elements.flatMap((element) => stringValues(element, declarations));
  }
  if (ts.isIdentifier(value) && declarations.has(value.text)) {
    return stringValues(declarations.get(value.text), declarations);
  }
  return [];
}

function sourceRoutePaths(filePath) {
  const source = fs.readFileSync(filePath, "utf8");
  const sourceFile = ts.createSourceFile(
    filePath,
    source,
    ts.ScriptTarget.Latest,
    true,
    filePath.endsWith(".tsx") ? ts.ScriptKind.TSX : ts.ScriptKind.TS,
  );
  const declarations = new Map();
  let routeObject = null;
  for (const statement of sourceFile.statements) {
    if (!ts.isVariableStatement(statement)) continue;
    for (const declaration of statement.declarationList.declarations) {
      if (!ts.isIdentifier(declaration.name) || !declaration.initializer) continue;
      declarations.set(declaration.name.text, declaration.initializer);
      if (declaration.name.text === "route") {
        const initializer = unwrap(declaration.initializer);
        if (ts.isObjectLiteralExpression(initializer)) routeObject = initializer;
      }
    }
  }
  if (!routeObject) return { paths: [], unresolved: false };
  const pathProperty = routeObject.properties.find((property) => (
    ts.isPropertyAssignment(property) && propertyName(property.name) === "path"
  ));
  if (!pathProperty) return { paths: [], unresolved: true };
  const paths = stringValues(pathProperty.initializer, declarations);
  return { paths, unresolved: paths.length === 0 };
}

function namespaceRoots(routeFiles, routesDirectory) {
  return new Set(routeFiles
    .filter((filePath) => path.basename(filePath) === "namespace.ts")
    .map((filePath) => path.relative(routesDirectory, path.dirname(filePath)).split(path.sep).join("/")));
}

function resolveNamespace(filePath, routesDirectory, roots) {
  const relative = path.relative(routesDirectory, filePath).split(path.sep).join("/");
  const segments = relative.split("/").filter(Boolean);
  for (let index = segments.length - 1; index >= 1; index -= 1) {
    const candidate = segments.slice(0, index).join("/");
    if (roots.has(candidate)) return candidate;
  }
  return segments[0];
}

function fullRoute(namespace, routePath) {
  const suffix = text(routePath);
  return `/${namespace}${suffix}`
    .replace(/[/]+/gu, "/")
    .replace(/[/]+$/u, "") || "/";
}

function normalizedRouteTemplate(route) {
  let wildcardIndex = 0;
  let patternDepth = 0;
  let normalized = "";
  for (const character of text(route)) {
    if (character === "{") {
      patternDepth += 1;
      normalized += character;
      continue;
    }
    if (character === "}") {
      patternDepth = Math.max(0, patternDepth - 1);
      normalized += character;
      continue;
    }
    if (character !== "*" || patternDepth > 0) {
      normalized += character;
      continue;
    }
    wildcardIndex += 1;
    const suffix = wildcardIndex === 1 ? "" : String(wildcardIndex);
    if (!normalized.endsWith("/")) normalized += "/";
    normalized += `:wildcard${suffix}{.+}?`;
  }
  normalized = normalized.replace(/[/]{2,}/gu, "/");
  return normalized.length > 1 ? normalized.replace(/[/]+$/u, "") : normalized;
}

function readSourceRoutes(sourceDir) {
  const routesDirectory = path.join(sourceDir, "lib/routes");
  if (!fs.existsSync(routesDirectory)) {
    throw new Error(`RSSHub routes directory not found: ${routesDirectory}`);
  }
  const files = walkFiles(routesDirectory).sort();
  const roots = namespaceRoots(files, routesDirectory);
  const routes = new Map();
  const unresolvedFiles = [];
  const identities = new Map();
  for (const filePath of files) {
    if (path.basename(filePath) === "namespace.ts") continue;
    const extracted = sourceRoutePaths(filePath);
    if (extracted.paths.length === 0 && !extracted.unresolved) continue;
    const namespace = resolveNamespace(filePath, routesDirectory, roots);
    const sourceFile = path.relative(sourceDir, filePath).split(path.sep).join("/");
    const routesPrefix = `lib/routes/${namespace}/`;
    const location = sourceFile.startsWith(routesPrefix)
      ? sourceFile.slice(routesPrefix.length)
      : sourceFile.slice("lib/routes/".length).split("/").slice(1).join("/");
    const identity = `${namespace}:${location}`;
    if (extracted.unresolved) {
      unresolvedFiles.push(sourceFile);
      identities.set(identity, { namespace, sourceFile, location, route: "" });
      continue;
    }
    const [routePath, ...aliases] = extracted.paths;
    const route = fullRoute(namespace, routePath);
    const metadata = {
      identity,
      namespace,
      sourceFile,
      location,
      routePath,
      aliases: aliases.map((alias) => fullRoute(namespace, alias)),
      route,
    };
    routes.set(route, metadata);
    identities.set(identity, metadata);
  }
  return { routes, identities, namespaceCount: roots.size, unresolvedFiles };
}

function readSnapshotRoutes(snapshotPath) {
  const snapshot = JSON.parse(fs.readFileSync(snapshotPath, "utf8"));
  const routes = new Map();
  const identities = new Map();
  for (const [namespace, metadata] of Object.entries(snapshot)) {
    for (const [routeKey, route] of Object.entries(metadata.routes || {})) {
      const routePaths = Array.isArray(route.path) ? route.path.map(text) : [text(route.path)];
      const normalizedRoute = routeKey.replace(/[/]+$/u, "") || "/";
      const location = text(route.location);
      const identity = `${namespace}:${location}`;
      const routeMetadata = {
        identity,
        namespace,
        location,
        route: normalizedRoute,
        routePath: routePaths[0],
        aliases: routePaths.slice(1).map((alias) => fullRoute(namespace, alias)),
      };
      routes.set(normalizedRoute, routeMetadata);
      identities.set(identity, routeMetadata);
    }
  }
  return { routes, identities, namespaceCount: Object.keys(snapshot).length };
}

function catalogRsshubRoutes(catalogPath) {
  const catalog = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
  const routes = new Set();
  for (const channel of catalog.channels || []) {
    if (text(channel?.f_config_json?.providerType).toLowerCase() !== "rsshub") continue;
    const route = text(channel.f_config_json.routeTemplate || channel.f_config_json.route);
    if (route) routes.add(route.replace(/[/]+$/u, "") || "/");
  }
  return routes;
}

function sortedDifference(left, right) {
  return [...left.keys()].filter((key) => !right.has(key)).sort();
}

const options = parseArgs(process.argv.slice(2));
const source = readSourceRoutes(options.sourceDir);
const snapshot = readSnapshotRoutes(options.snapshotPath);
const catalogRoutes = catalogRsshubRoutes(options.catalogPath);
const missingIdentitiesFromSnapshot = [...source.identities.keys()]
  .filter((identity) => !snapshot.identities.has(identity))
  .sort();
const additionalIdentitiesInSnapshot = [...snapshot.identities.keys()]
  .filter((identity) => !source.identities.has(identity))
  .sort();
const missingSnapshotRoutesFromCatalog = [...snapshot.routes.keys()]
  .map(normalizedRouteTemplate)
  .filter((route) => !catalogRoutes.has(route))
  .sort();
const routeSignatureChanges = [...source.identities.entries()]
  .filter(([identity, route]) => (
    route.route && snapshot.identities.has(identity)
      && snapshot.identities.get(identity).route !== route.route
  ))
  .map(([identity, route]) => ({
    identity,
    sourceRoute: route.route,
    coveredRoute: snapshot.identities.get(identity).route,
  }))
  .sort((left, right) => left.identity.localeCompare(right.identity));
const report = {
  schemaVersion: "rsshub-source-coverage-v1",
  sourceDir: options.sourceDir,
  sourceRevision: sourceRevision(options.sourceDir),
  snapshotPath: options.snapshotPath,
  catalogPath: options.catalogPath,
  source: {
    namespacesWithMetadata: source.namespaceCount,
    routeDefinitions: source.identities.size,
    staticallyResolvedRoutes: source.routes.size,
    unresolvedRouteFiles: source.unresolvedFiles,
  },
  snapshot: {
    namespaces: snapshot.namespaceCount,
    routes: snapshot.routes.size,
  },
  catalog: {
    distinctRsshubRoutes: catalogRoutes.size,
  },
  coverage: {
    missingIdentitiesFromSnapshot,
    additionalIdentitiesInSnapshot,
    missingSnapshotRoutesFromCatalog,
    routeSignatureChanges,
    routePathOnlyDifferences: {
      missingFromSnapshot: sortedDifference(source.routes, snapshot.routes),
      additionalInSnapshot: sortedDifference(snapshot.routes, source.routes),
    },
  },
};
const output = `${JSON.stringify(report, null, 2)}\n`;
if (options.outputPath) {
  fs.mkdirSync(path.dirname(options.outputPath), { recursive: true });
  fs.writeFileSync(options.outputPath, output, "utf8");
}
process.stdout.write(output);

import fs from "node:fs";
import path from "node:path";
import { CHANNEL_COLUMNS, PLATFORM_COLUMNS, channelGroup, loadCatalog, sqlPaths } from "./hotspot-catalog.mjs";

const checkOnly = process.argv.includes("--check");
const snapshotFromDevDatabase = !checkOnly || process.argv.includes("--snapshot-from-dev-db");
// 每条临时表 INSERT 最多包含 200 行，避免 IDE 对单条超大语句反复分析。
const SEED_INSERT_MAX_ROWS = 200;
// 每条 INSERT 的 UTF-8 文本目标上限为 256 KiB；超限单行独立成批。
const SEED_INSERT_MAX_BYTES = 256 * 1024;

function sqlText(value) {
  return `'${String(value).replaceAll("'", "''")}'`;
}

function sqlValue(value, type) {
  if (value === null || value === undefined) return "NULL";
  if (type === "boolean") return value ? "true" : "false";
  if (type === "bigint" || type === "integer" || type.startsWith("numeric")) {
    return String(value);
  }
  if (type === "jsonb") return `${sqlText(JSON.stringify(value))}::jsonb`;
  return sqlText(value);
}

function seedInsertStatements(name, rows, columns) {
  // 保持普通 SQL 与现有 JDBC 脚本执行兼容，仅分割装载语句，不拆分外层事务。
  const prefix = `INSERT INTO ${name} VALUES\n`;
  const separator = ",\n";
  const separatorBytes = Buffer.byteLength(separator);
  const statementBytes = Buffer.byteLength(`${prefix};`);
  const statements = [];
  let batch = [];
  let batchBytes = statementBytes;

  for (const row of rows) {
    const rowSql = `    (${columns.map(([column, type]) => sqlValue(row[column], type)).join(", ")})`;
    const rowBytes = Buffer.byteLength(rowSql);
    if (batch.length > 0
        && (batch.length >= SEED_INSERT_MAX_ROWS
          || batchBytes + separatorBytes + rowBytes > SEED_INSERT_MAX_BYTES)) {
      statements.push(`${prefix}${batch.join(separator)};`);
      batch = [];
      batchBytes = statementBytes;
    }
    batchBytes += rowBytes + (batch.length > 0 ? separatorBytes : 0);
    batch.push(rowSql);
  }
  if (batch.length > 0) statements.push(`${prefix}${batch.join(separator)};`);
  return statements.join("\n\n");
}

function tempTable(name, columns, rows) {
  return `CREATE TEMP TABLE ${name} (\n${columns.map(([column, type]) => (
    `    ${column} ${type}`
  )).join(",\n")}\n) ON COMMIT DROP;\n\n${seedInsertStatements(name, rows, columns)}`;
}

function buildPlatformSql(catalog) {
  const columns = PLATFORM_COLUMNS.map(([column]) => column);
  return `-- Pip Studio canonical inspiration platform projection.\n`
    + `-- Generated from the unified channel catalog; do not maintain platform membership separately.\n`
    + `-- Catalog SHA-256: ${catalog.catalogHash}\n`
    + `BEGIN;\n\n`
    + `${tempTable("tmp_canonical_platform_seed", PLATFORM_COLUMNS, catalog.platforms)}\n\n`
    + `DO $$\nBEGIN\n`
    + `    IF EXISTS (\n`
    + `        SELECT 1 FROM tb_inspiration_platform target\n`
    + `        JOIN tmp_canonical_platform_seed seed ON seed.f_platform_key = target.f_platform_key\n`
    + `        WHERE target.f_deleted = 0 AND target.f_id <> seed.f_id\n`
    + `    ) THEN\n`
    + `        RAISE EXCEPTION 'Canonical platform ID conflicts with an existing platform key';\n`
    + `    END IF;\nEND\n$$;\n\n`
    + `INSERT INTO tb_inspiration_platform (${columns.join(", ")})\n`
    + `SELECT ${columns.join(", ")} FROM tmp_canonical_platform_seed\n`
    + `ON CONFLICT (f_platform_key) WHERE f_deleted = 0 DO NOTHING;\n\n`
    + `COMMIT;\n`;
}

function buildChannelSql(catalog, group) {
  const rows = catalog.channels.filter((channel) => channelGroup(channel) === group);
  const columns = CHANNEL_COLUMNS.map(([column]) => column);
  const labels = {
    hotlist: "hotlist channels, including dual-capability ranking RSS",
    subscription: "executable subscription-only RSS channels",
    template: "RSSHub and X subscription templates",
  };
  const tempName = `tmp_canonical_${group}_channel_seed`;
  return `-- Pip Studio canonical ${labels[group]}.\n`
    + `-- Generated from one unified channel catalog; every channel key belongs to exactly one shard.\n`
    + `-- Catalog SHA-256: ${catalog.catalogHash}\n`
    + `BEGIN;\n\n`
    + `${tempTable(tempName, CHANNEL_COLUMNS, rows)}\n\n`
    + `DO $$\nBEGIN\n`
    + `    IF EXISTS (\n`
    + `        SELECT 1 FROM tb_inspiration_channel target\n`
    + `        JOIN ${tempName} seed ON seed.f_channel_key = target.f_channel_key\n`
    + `        WHERE target.f_source_scope = 'system'\n`
    + `          AND target.f_deleted = 0\n`
    + `          AND target.f_id <> seed.f_id\n`
    + `    ) THEN\n`
    + `        RAISE EXCEPTION 'Canonical channel ID conflicts with an existing channel key';\n`
    + `    END IF;\nEND\n$$;\n\n`
    + `INSERT INTO tb_inspiration_channel (${columns.join(", ")})\n`
    + `SELECT ${columns.join(", ")} FROM ${tempName}\n`
    + `ON CONFLICT (f_channel_key) WHERE f_source_scope = 'system' AND f_deleted = 0\n`
    + `DO NOTHING;\n\n`
    + `COMMIT;\n`;
}

function generatedFiles(catalog) {
  return new Map([
    [sqlPaths.platform, buildPlatformSql(catalog)],
    [sqlPaths.hotlist, buildChannelSql(catalog, "hotlist")],
    [sqlPaths.subscription, buildChannelSql(catalog, "subscription")],
    [sqlPaths.template, buildChannelSql(catalog, "template")],
  ]);
}

const catalog = loadCatalog(snapshotFromDevDatabase);
const outputs = generatedFiles(catalog);
for (const [filePath, content] of outputs) {
  if (checkOnly) {
    if (!fs.existsSync(filePath) || fs.readFileSync(filePath, "utf8") !== content) {
      console.error(`Canonical SQL is stale: ${path.relative(process.cwd(), filePath)}`);
      process.exitCode = 1;
    }
  } else {
    fs.writeFileSync(filePath, content);
  }
}

const counts = Object.fromEntries(["hotlist", "subscription", "template"].map((group) => [
  group,
  catalog.channels.filter((channel) => channelGroup(channel) === group).length,
]));
console.log(JSON.stringify({
  checkOnly,
  snapshotFromDevDatabase,
  catalogHash: catalog.catalogHash,
  platformCount: catalog.platforms.length,
  channelCount: catalog.channels.length,
  channelGroups: counts,
}, null, 2));

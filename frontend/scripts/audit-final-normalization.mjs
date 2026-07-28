import { execFileSync, spawnSync } from "node:child_process";
import { existsSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const scriptDir = path.dirname(fileURLToPath(import.meta.url));
const frontendDir = path.resolve(scriptDir, "..");
const repoRoot = path.resolve(frontendDir, "..");

const checks = [
  {
    name: "frontend/src only has approved top-level directories",
    command: "find",
    args: ["frontend/src", "-maxdepth", "1", "-mindepth", "1", "-type", "d"],
    expectLines: [
      "frontend/src/app",
      "frontend/src/entities",
      "frontend/src/features",
      "frontend/src/pages",
      "frontend/src/shared",
    ],
  },
  {
    name: "old feature directories are removed",
    command: "find",
    args: [
      "frontend/src/features",
      "-type",
      "d",
      "(",
      "-name",
      "components",
      "-o",
      "-name",
      "composables",
      "-o",
      "-name",
      "stores",
      "-o",
      "-name",
      "utils",
      "-o",
      "-name",
      "constants",
      "-o",
      "-name",
      "adapters",
      ")",
    ],
    expectEmpty: true,
  },
  {
    name: "shared/utils is removed",
    command: "find",
    args: ["frontend/src/shared", "-type", "d", "-name", "utils"],
    expectEmpty: true,
  },
  {
    name: "public barrels do not use export star",
    command: "rg",
    args: ["-n", "export \\*", "frontend/src/features", "frontend/src/entities", "frontend/src/shared"],
    expectNoMatch: true,
  },
  {
    name: "cross-feature deep imports are removed",
    command: "rg",
    args: [
      "-n",
      "from ['\"]@/features/.+/(api|model|ui|lib|config|engine|components|composables|stores|utils|constants|adapters)/",
      "frontend/src",
    ],
    expectNoMatch: true,
  },
  {
    name: "shared and entities do not depend on features",
    command: "rg",
    args: ["-n", "from ['\"]@/features/", "frontend/src/shared", "frontend/src/entities"],
    expectNoMatch: true,
  },
  {
    name: "EventSource construction is centralized",
    command: "rg",
    args: ["-n", "new EventSource", "frontend/src"],
    allowedLines: ["frontend/src/shared/api/stream.ts:"],
  },
  {
    name: "Web Storage access is centralized",
    command: "rg",
    args: ["-n", "localStorage|sessionStorage", "frontend/src"],
    allowedLines: ["frontend/src/shared/lib/storage.ts:", ".test.ts:"],
  },
  {
    name: "forbidden TypeScript escape hatches and debug calls are absent",
    command: "rg",
    args: [
      "-n",
      "\\bas any\\b|:\\s*any\\b|Record<string, any>|@ts-ignore|@ts-expect-error|console\\.log|debugger",
      "frontend/src",
    ],
    expectNoMatch: true,
  },
  {
    name: "public feature API methods do not accept unknown payloads",
    command: "rg",
    args: ["-n", "export function \\w+\\([^)]*payload: unknown", "frontend/src/features", "--glob", "**/api/*.ts"],
    expectNoMatch: true,
  },
  {
    name: "legacy UI/editor compatibility naming is absent",
    command: "rg",
    args: [
      "-n",
      "legacy|deprecated|adapter-for-old|lucide-compat|Outlined|ant-design|antd|toast|toastui|tui-",
      "frontend/src",
      "--glob",
      "!**/*.test.ts",
      "--glob",
      "!frontend/scripts/audit-final-normalization.mjs",
    ],
    allowedLines: [
      "legacyEmergencyFallbackEnabled",
      "value: \"legacy-dom\"",
      "\"legacy-dom\": \"旧 DOM\"",
    ],
  },
  {
    name: "git diff has no whitespace errors",
    command: "git",
    args: ["diff", "--check"],
    expectEmpty: true,
  },
];

const qualityGates = [
  {
    name: "typecheck passes",
    command: "npm",
    args: ["run", "typecheck", "--", "--pretty", "false"],
  },
  {
    name: "lint has zero warnings",
    command: "npm",
    args: ["run", "lint", "--", "--max-warnings", "0"],
  },
  {
    name: "stylelint has zero warnings",
    command: "npm",
    args: ["run", "stylelint", "--", "--max-warnings", "0"],
  },
  {
    name: "unit tests pass",
    command: "npm",
    args: ["run", "test"],
  },
  {
    name: "production build passes",
    command: "npm",
    args: ["run", "build"],
  },
];

function run(command, args) {
  const result = spawnSync(command, args, {
    cwd: repoRoot,
    encoding: "utf8",
  });
  const stdout = result.stdout.trim();
  const stderr = result.stderr.trim();
  return {
    code: result.status ?? 1,
    output: [stdout, stderr].filter(Boolean).join("\n"),
  };
}

function runFrontend(command, args) {
  const result = spawnSync(command, args, {
    cwd: frontendDir,
    encoding: "utf8",
  });
  const stdout = result.stdout.trim();
  const stderr = result.stderr.trim();
  return {
    code: result.status ?? 1,
    output: [stdout, stderr].filter(Boolean).join("\n"),
  };
}

function sortedLines(output) {
  return output
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)
    .sort();
}

function assertCheck(check) {
  const result = run(check.command, check.args);
  const lines = sortedLines(result.output);

  if (check.expectNoMatch) {
    if (result.code === 1 && lines.length === 0) return;
    throw new Error(`${check.name}\n${result.output}`);
  }

  if (check.expectEmpty) {
    if (result.code === 0 && lines.length === 0) return;
    if (result.code === 1 && lines.length === 0) return;
    throw new Error(`${check.name}\n${result.output}`);
  }

  if (check.expectLines) {
    const expected = [...check.expectLines].sort();
    if (JSON.stringify(lines) === JSON.stringify(expected)) return;
    throw new Error(`${check.name}\nExpected:\n${expected.join("\n")}\nActual:\n${lines.join("\n")}`);
  }

  if (check.allowedLines) {
    if (result.code === 1 && lines.length === 0) return;
    const invalid = lines.filter((line) => !check.allowedLines.some((prefix) => line.includes(prefix)));
    if (invalid.length === 0) return;
    throw new Error(`${check.name}\n${invalid.join("\n")}`);
  }
}

function readTsconfig() {
  const raw = execFileSync(
    "node",
    ["-e", "console.log(JSON.stringify(JSON.parse(require('fs').readFileSync('tsconfig.json', 'utf8'))))"],
    {
      cwd: frontendDir,
      encoding: "utf8",
    }
  );
  return JSON.parse(raw);
}

function assertTsconfig() {
  const tsconfig = readTsconfig();
  const options = tsconfig.compilerOptions ?? {};
  const required = {
    strict: true,
    allowJs: false,
    noUncheckedIndexedAccess: true,
    exactOptionalPropertyTypes: true,
    noPropertyAccessFromIndexSignature: true,
    noImplicitReturns: true,
    noFallthroughCasesInSwitch: true,
  };

  const failures = Object.entries(required).filter(([key, value]) => options[key] !== value);
  if (failures.length > 0) {
    throw new Error(`tsconfig strict gates are incomplete: ${failures.map(([key]) => key).join(", ")}`);
  }
}

function assertRemovedTopLevelTypes() {
  if (existsSync(path.join(frontendDir, "src/types"))) {
    throw new Error("frontend/src/types must not exist");
  }
}

const failures = [];

for (const check of checks) {
  try {
    assertCheck(check);
    console.log(`PASS ${check.name}`);
  } catch (error) {
    failures.push(error instanceof Error ? error.message : String(error));
    console.error(`FAIL ${check.name}`);
  }
}

for (const gate of qualityGates) {
  const result = runFrontend(gate.command, gate.args);
  if (result.code === 0) {
    console.log(`PASS ${gate.name}`);
    continue;
  }
  failures.push(`${gate.name}\n${result.output}`);
  console.error(`FAIL ${gate.name}`);
}

try {
  assertRemovedTopLevelTypes();
  console.log("PASS frontend/src/types is removed");
} catch (error) {
  failures.push(error instanceof Error ? error.message : String(error));
  console.error("FAIL frontend/src/types is removed");
}

try {
  assertTsconfig();
  console.log("PASS tsconfig strict gates");
} catch (error) {
  failures.push(error instanceof Error ? error.message : String(error));
  console.error("FAIL tsconfig strict gates");
}

if (failures.length > 0) {
  console.error("\nFinal normalization audit failed:\n");
  for (const failure of failures) {
    console.error(`- ${failure}`);
  }
  process.exit(1);
}

console.log("\nFinal normalization audit passed.");

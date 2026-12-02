// Checks the `def` scanner that the VS Code extension's go-to-definition is
// built on (vscode/defs.js), and that the stl copy shipped with the extension
// declares the macros a program starts with.
//
// Run: npm run verify   (exits non-zero if any case fails)
import { readdirSync, readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const { scanDefs } = createRequire(import.meta.url)("../vscode/defs.js");

let pass = 0;
let fail = 0;
function record(ok, label, detail) {
  if (ok) pass++;
  else fail++;
  console.log(`  ${ok ? "PASS" : "FAIL"}  ${label}${ok || !detail ? "" : `  (${detail})`}`);
}

/** {name: ["line:column", ...]} */
function places(text) {
  return Object.fromEntries([...scanDefs(text)].map(([name, at]) => [name, at.map((p) => `${p.line}:${p.column}`)]));
}

const cases = [
  ["a def at the start of a line", "def xor a, b {", { xor: ["0:4"] }],
  ["an indented def", "ns hex {\n    def xor a, b {\n    }\n}", { xor: ["1:8"] }],
  ["a tab-indented def with several spaces", "\tdef   xor a", { xor: ["0:7"] }],
  ["a def with no parameters", "def startup{", { startup: ["0:4"] }],
  ["the same name twice", "def add a\ndef other\ndef add a, b", { add: ["0:4", "2:4"], other: ["1:4"] }],
  ["CRLF line ends", "def a {\r\n}\r\ndef b {\r\n}", { a: ["0:4"], b: ["2:4"] }],
  ["a longer name is another macro", "def xor2 a", { xor2: ["0:4"] }],
  ["a commented-out def declares nothing", "// def xor a, b", {}],
  ["a def after other text declares nothing", "x: def xor a", {}],
  ["redef is not def", "redef xor a", {}],
  ["a dotted name declares nothing", "def xor.foo a", {}],
  ["def without a name declares nothing", "def\ndef {", {}],
  ["a macro call named like def", "defx 5\nhex.def 3", {}],
];
console.log("The def scanner:");
for (const [label, text, expected] of cases) {
  const got = places(text);
  record(JSON.stringify(got) === JSON.stringify(expected), label, `got ${JSON.stringify(got)}`);
}

function fjFiles(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return fjFiles(path);
    return entry.name.endsWith(".fj") ? [path] : [];
  });
}

console.log("\nThe shipped stl copy:");
const declared = new Set();
for (const file of fjFiles(join(here, "..", "vscode", "stl"))) {
  for (const name of scanDefs(readFileSync(file, "utf8")).keys()) declared.add(name);
}
for (const name of ["startup", "startup_and_init_all", "output", "loop", "add", "xor", "vec", "fcall"]) {
  record(declared.has(name), `declares ${name}`);
}

console.log(`\n${pass} passed, ${fail} failed`);
process.exitCode = fail ? 1 : 0; // (not process.exit: on Windows it can abort node mid-shutdown)

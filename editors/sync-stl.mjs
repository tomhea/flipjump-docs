// Copies the FlipJump standard library from the vendored flip-jump submodule
// into both editor plugins, where go-to-definition falls back to it when the
// project and the installed `flipjump` package declare no such macro.
//
// The copies are committed, and refreshed on purpose (run this, rebuild both
// plugins) — not on every submodule bump.
//
// Run: npm run sync-stl      (needs `git submodule update --init`)
import { execFileSync } from "node:child_process";
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const flipjump = join(here, "..", "vendor", "flip-jump");
const source = join(flipjump, "flipjump", "stl");
const targets = ["vscode/stl", "jetbrains-plugin/src/main/resources/flipjump-stl"];

function fjFiles(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return fjFiles(path);
    return entry.name.endsWith(".fj") ? [path] : [];
  });
}

const version = execFileSync("git", ["-C", flipjump, "describe", "--tags", "--always"], { encoding: "utf8" }).trim();
const files = fjFiles(source);
if (!files.length) throw new Error(`no .fj files under ${source}: run \`git submodule update --init\``);

for (const target of targets) {
  const dst = join(here, target);
  rmSync(dst, { recursive: true, force: true });
  for (const file of files) {
    const to = join(dst, relative(source, file));
    mkdirSync(dirname(to), { recursive: true });
    writeFileSync(to, readFileSync(file, "utf8").replace(/\r\n/g, "\n"));
  }
  writeFileSync(
    join(dst, "README.md"),
    `The FlipJump standard library, from flipjump ${version}.\n\n` +
      "A read-only copy for go-to-definition. Do not edit it here: it is written by\n" +
      "`npm run sync-stl` (editors/sync-stl.mjs) from the vendored flip-jump submodule.\n",
  );
  console.log(`synced ${files.length} stl files (flipjump ${version}) -> ${target}`);
}

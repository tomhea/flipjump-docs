"use strict";

// Go-to-definition for FlipJump macros.
//
// Ctrl+click (or F12 / "Go to Definition") on a macro name jumps to where it's
// declared. FlipJump has no symbol table we can rely on, so — exactly like a
// project-wide content search for `def NAME ` — we look for a matching
// `def NAME` declaration and return those positions.
//
// The word under the cursor is the single dotted segment, so clicking `xor` in
// `hex.xor a b c` looks for `def xor` (the namespace prefix is intentionally
// dropped — a macro is declared `def xor` *inside* `ns hex`, never
// `def hex.xor`). One match jumps straight there; several show a peek list.
//
// Where it looks:
//   1. the workspace's .fj files. They are read once into an index of their
//      `def`s, which a file watcher keeps current, so a lookup reads no file;
//   2. if the workspace declares no such macro: the standard library —
//      the `flipjump.stlPath` setting, else the stl of the installed `flipjump`
//      Python package, else the copy shipped with this extension (./stl).

const vscode = require("vscode");
const fs = require("fs");
const path = require("path");
const { execFile } = require("child_process");
const { scanDefs } = require("./defs");

// A FlipJump identifier segment: letters/underscore then word chars, no dots.
// Passing this to getWordRangeAtPosition overrides the language's dotted
// wordPattern, so `hex.xor` yields just the clicked segment.
const SEGMENT = /[A-Za-z_]\w*/;

// A bigger .fj file is generated code, not where a person declares macros.
const MAX_INDEXED_BYTES = 4 * 1024 * 1024;
const READS_AT_ONCE = 32;

/** The text of a .fj file, or undefined when it is too big to index. A local
 *  file is read directly: through the editor's file API, a workspace of a
 *  thousand files takes seconds. */
async function readText(uri) {
  if (uri.scheme === "file") {
    const { size } = await fs.promises.stat(uri.fsPath);
    return size > MAX_INDEXED_BYTES ? undefined : fs.promises.readFile(uri.fsPath, "utf8");
  }
  const { size } = await vscode.workspace.fs.stat(uri);
  if (size > MAX_INDEXED_BYTES) return undefined;
  return Buffer.from(await vscode.workspace.fs.readFile(uri)).toString("utf8");
}

/** The `def`s of a set of .fj files, kept per file so that one file can be
 *  read again on its own. */
class DefIndex {
  constructor() {
    /** @type {Map<string, {uri: vscode.Uri, defs: Map<string, Array<{line: number, column: number}>>}>} */
    this.files = new Map();
  }

  setText(uri, text) {
    this.files.set(uri.toString(), { uri, defs: scanDefs(text) });
  }

  remove(uri) {
    this.files.delete(uri.toString());
  }

  async read(uri) {
    try {
      const text = await readText(uri);
      if (text === undefined) this.remove(uri);
      else this.setText(uri, text);
    } catch {
      this.remove(uri); // unreadable, or deleted meanwhile
    }
  }

  async readAll(uris) {
    for (let i = 0; i < uris.length; i += READS_AT_ONCE) {
      await Promise.all(uris.slice(i, i + READS_AT_ONCE).map((uri) => this.read(uri)));
    }
  }

  /** @returns {vscode.Location[]} */
  lookup(name) {
    const locations = [];
    for (const { uri, defs } of this.files.values()) {
      for (const { line, column } of defs.get(name) || []) {
        locations.push(new vscode.Location(uri, new vscode.Position(line, column)));
      }
    }
    return locations;
  }
}

/** Every .fj file under a directory that need not be in the workspace. */
async function fjFilesUnder(dir) {
  const found = [];
  let entries;
  try {
    entries = await vscode.workspace.fs.readDirectory(dir);
  } catch {
    return found;
  }
  for (const [name, type] of entries) {
    const uri = vscode.Uri.joinPath(dir, name);
    if (type & vscode.FileType.Directory) found.push(...(await fjFilesUnder(uri)));
    else if (name.endsWith(".fj")) found.push(uri);
  }
  return found;
}

/** The stl directory of the `flipjump` package that `python` imports, or
 *  undefined. It runs outside the workspace, so the workspace's own files are
 *  never imported. */
function installedStlPath(cwd) {
  const code = "import flipjump, os; print(os.path.join(os.path.dirname(flipjump.__file__), 'stl'))";
  const ask = (command) =>
    new Promise((resolve) => {
      execFile(command, ["-c", code], { cwd, timeout: 5000, windowsHide: true }, (error, stdout) =>
        resolve(error ? undefined : stdout.trim() || undefined)
      );
    });
  return ["python", "python3", "py"].reduce(
    (found, command) => found.then((dir) => dir || ask(command)),
    Promise.resolve(undefined)
  );
}

function activate(context) {
  const workspace = new DefIndex();
  // Excluding node_modules explicitly also overrides the user's files.exclude /
  // search.exclude — so a `def` in an otherwise-hidden folder is still found.
  const readWorkspace = async () => {
    workspace.files.clear();
    await workspace.readAll(await vscode.workspace.findFiles("**/*.fj", "**/node_modules/**"));
  };
  let workspaceRead = readWorkspace();

  const watcher = vscode.workspace.createFileSystemWatcher("**/*.fj");
  watcher.onDidCreate((uri) => workspace.read(uri));
  watcher.onDidChange((uri) => workspace.read(uri));
  watcher.onDidDelete((uri) => workspace.remove(uri));

  /** @type {Promise<DefIndex> | undefined} */
  let stl;
  const readStl = async () => {
    const index = new DefIndex();
    const configured = vscode.workspace.getConfiguration("flipjump").get("stlPath");
    const candidates = [
      configured,
      configured ? undefined : await installedStlPath(context.extensionPath),
      path.join(context.extensionPath, "stl"),
    ];
    for (const dir of candidates) {
      if (!dir) continue;
      const files = await fjFilesUnder(vscode.Uri.file(dir));
      if (files.length) {
        await index.readAll(files);
        break;
      }
    }
    return index;
  };

  async function provideDefinition(document, position) {
    const range = document.getWordRangeAtPosition(position, SEGMENT);
    if (!range) return undefined;
    const name = document.getText(range);

    await workspaceRead;
    // What the editors show is what counts: an unsaved edit, and a file that is
    // open without being in the workspace (the single-file case).
    for (const open of vscode.workspace.textDocuments) {
      if (open.languageId === "flipjump" && (open.isDirty || open === document)) {
        workspace.setText(open.uri, open.getText());
      }
    }
    const inWorkspace = workspace.lookup(name);
    if (inWorkspace.length) return inWorkspace;
    stl = stl || readStl();
    return (await stl).lookup(name);
  }

  context.subscriptions.push(
    watcher,
    // a closed editor's unsaved text is gone: the file on disk counts again
    vscode.workspace.onDidCloseTextDocument((closed) => {
      if (closed.languageId === "flipjump") workspace.read(closed.uri);
    }),
    vscode.workspace.onDidChangeWorkspaceFolders(() => {
      workspaceRead = readWorkspace();
    }),
    vscode.workspace.onDidChangeConfiguration((event) => {
      if (event.affectsConfiguration("flipjump.stlPath")) stl = undefined;
    }),
    vscode.languages.registerDefinitionProvider("flipjump", { provideDefinition })
  );
}

function deactivate() {}

module.exports = { activate, deactivate };

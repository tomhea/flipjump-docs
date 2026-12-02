"use strict";

// The `def NAME` declarations of FlipJump source text. Plain JavaScript with no
// editor API, so it is tested on its own (editors/test/verify-defs.mjs).

/** A `def NAME` declaration: optional indent, `def`, whitespace, then the name
 *  with nothing identifier-like after it — `(?![\w.])` rejects both a trailing
 *  word char and a trailing dot, so `def xor` and `def xor{` declare `xor`, but
 *  `redef xor` and `def xor.foo` declare nothing. */
const DECLARATION = /^[ \t]*def[ \t]+([A-Za-z_]\w*)(?![\w.])/;

/**
 * @param {string} text the text of a .fj file
 * @returns {Map<string, Array<{line: number, column: number}>>} where each
 *   macro name is declared (0-based; the column is the name's first character)
 */
function scanDefs(text) {
  const defs = new Map();
  const lines = text.split(/\r\n|\r|\n/);
  for (let line = 0; line < lines.length; line++) {
    const match = DECLARATION.exec(lines[line]);
    if (!match) continue;
    const name = match[1];
    const places = defs.get(name);
    const place = { line, column: match[0].length - name.length };
    if (places) places.push(place);
    else defs.set(name, [place]);
  }
  return defs;
}

module.exports = { scanDefs };

# Changelog

## 0.4.0

- **Go to definition is fast:** the `def`s of the workspace are indexed once and
  kept current as files change, so a jump no longer reads every `.fj` file (in a
  workspace of 1,250 files it took seconds per click).
- **Go to definition reaches the standard library:** when the workspace does not
  declare the macro, it looks in the stl of the installed `flipjump` Python
  package, or else in a copy shipped with the extension. The new
  `flipjump.stlPath` setting points it at another stl folder.
- **Highlighting:**
  - a macro call after a label is coloured as a macro call (`dst: hex.vec 4`);
  - the name before the `:` of a ternary is no longer coloured as a label (`c ? a : b`);
  - a flip-jump op that starts with an expression is no longer coloured as a macro call (`IO + bit;`), nor is the first name of a line that continues the one before it;
  - `~` is coloured as an operator.

## 0.3.0

- **FlipJump 1.6.0 support:** the new `assert condition, "message"` statement
  is highlighted as a directive (like `pad`, `reserve`, `segment`, `wflip`).
- **Highlighting:** a constant written with a space before the `=` at the
  start of a line (`foo = 5`) is coloured as a constant, not as a macro call;
  likewise a label with a space before its `:`.

## 0.2.0

- **Go to definition:** Ctrl/Cmd+click (or F12) on a macro name jumps to its
  `def` declaration, searching every `.fj` file in the workspace. The clicked
  dotted segment is used alone, so `xor` in `hex.xor` finds `def xor`; multiple
  matches open a peek list.
- **Highlighting:** namespace-relative macro calls that start with leading dots
  — `.zero`, `..foo`, `.a.b` — are now coloured as macro calls, as are calls
  inside a `rep(...)` clause (e.g. `rep(n, i) bit.exact_xor …`). A lone `.` and
  names with consecutive dots after a segment are no longer mis-coloured as
  calls.

## 0.1.0

- Initial release.
- TextMate grammar for `.fj` files, ported from the FlipJump IDE's Monaco
  tokenizer and verified for parity with the docs-site Pygments lexer.
- Ships the `fj-dark` colours scoped to FlipJump tokens only, so other
  languages and your chosen theme are unaffected.
- Language configuration: `//` line comments, bracket matching, auto-closing
  pairs.

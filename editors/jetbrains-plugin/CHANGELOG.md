# Changelog

## [0.4.0]

### Added

- **Go to definition reaches the standard library:** when the project does not
  declare the macro, the jump goes to the project's libraries (such as the
  installed `flipjump` Python package), or else to a copy of the stl shipped with
  the plugin.

### Changed

- **Go to definition is fast:** it asks an index which files declare the macro,
  instead of reading every `.fj` file of the project on each jump.

### Fixed

- A macro call after a label is coloured as a macro call (`dst: hex.vec 4`).
- The name before the `:` of a ternary is no longer coloured as a label (`c ? a : b`).
- A flip-jump op that starts with an expression is no longer coloured as a macro call (`IO + bit;`), nor is the first name of a line that continues the one before it.
- `~` is an operator (it was flagged as a bad character).

## [0.3.0]

### Added

- **FlipJump 1.6.0 support:** the new `assert condition, "message"` statement
  is highlighted as a directive (like `pad`, `reserve`, `segment`, `wflip`).

### Fixed

- A constant written with a space before the `=` at the start of a line
  (`foo = 5`) is coloured as a constant, not as a macro call; likewise a label
  with a space before its `:`.

## [0.2.0]

### Added

- **Go to definition:** Ctrl/Cmd+click (or *Go to Declaration*) on a macro name
  jumps to its `def` declaration, searching every `.fj` file in the project. The
  clicked dotted segment is used alone, so `xor` in `hex.xor` finds `def xor`;
  multiple matches open the usual navigation popup.

### Fixed

- Namespace-relative macro calls that start with leading dots — `.zero`,
  `..foo`, `.a.b` — are now highlighted as macro calls (previously a leading dot
  fell back to a plain identifier colour), as are calls inside a `rep(...)`
  clause (e.g. `rep(n, i) bit.exact_xor …`). A lone `.` and names with
  consecutive dots after a segment are no longer mis-coloured as calls.

## [0.1.0]

### Added

- Initial release of the native FlipJump plugin for JetBrains IDEs (IntelliJ
  IDEA, PyCharm, CLion, WebStorm, …).
- Hand-written lexer for `.fj` files reproducing the exact `fj-dark` colours of
  the FlipJump IDE and docs site, verified for parity with the docs-site
  Pygments lexer.
- Distinct colours for macro definitions (cyan) vs. macro calls (gold), plus
  `def`/`ns`/`rep` keywords, namespaces, directives, types, labels, constants,
  numbers, strings, and `//` comments.
- Colour customisation under *Settings → Editor → Color Scheme → FlipJump*.

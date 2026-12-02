"""Parity guard: the shared TextMate grammar must stay in lock-step with the
Pygments lexer.

The VS Code extension consumes
``editors/grammars/flipjump.tmLanguage.json``. That grammar is a hand-written
port of ``docs/_ext/fj_stl_extract/pygments_lexer.py`` (which mirrors the IDE's
Monaco tokenizer). These tests fail loudly if the lexer's word-lists change
without the grammar following, if the editor packages' colours drift from the
``fj-dark`` Pygments style, and if the per-editor synced copies drift from the
canonical grammar.
"""

from __future__ import annotations

import json
import re
from pathlib import Path

from fj_stl_extract.pygments_lexer import _NON_MACRO_LEAD_WORDS
from fj_stl_extract.pygments_style import FlipJumpDarkStyle

# Repo root = three levels up from tests/test_extractor/.
_ROOT = Path(__file__).resolve().parents[2]
_EDITORS = _ROOT / "editors"
_CANONICAL_GRAMMAR = _EDITORS / "grammars" / "flipjump.tmLanguage.json"
_CANONICAL_THEME = _EDITORS / "flipjump-dark.tmTheme"
_VSCODE_PKG = _EDITORS / "vscode" / "package.json"
_COLORS_MJS = _EDITORS / "colors.mjs"

_HEX = re.compile(r"#[0-9a-fA-F]{6}")


def _hexes(text: str) -> set[str]:
    return {h.lower() for h in _HEX.findall(text)}

# Keywords that introduce a name (def/ns) plus the bare keyword (rep). These
# are the non-directive, non-type words excluded from macro-call detection.
_KEYWORDS = {"def", "ns", "rep"}


def _grammar() -> dict:
    return json.loads(_CANONICAL_GRAMMAR.read_text(encoding="utf-8"))


def _all_rules(node: dict):
    """Every rule of the grammar: the top-level patterns, the patterns nested in
    a begin/end rule, and the repository's."""
    for rule in node.get("patterns", []):
        yield rule
        yield from _all_rules(rule)
    for entry in node.get("repository", {}).values():
        yield from _all_rules(entry)


def _pattern_match_by_scope(grammar: dict, scope: str) -> str:
    for rule in _all_rules(grammar):
        if rule.get("name") == scope:
            return rule["match"]
    raise AssertionError(f"no pattern with name {scope!r}")


def _alternation_words(regex: str) -> set[str]:
    """Pull the words out of a ``\\b(a|b|c)\\b`` style match."""
    m = re.search(r"\(([\w|]+)\)", regex)
    assert m, f"no alternation group found in {regex!r}"
    return set(m.group(1).split("|"))


def test_macro_call_exclusion_matches_lexer():
    """The negative-lookahead word-list in the macro-call rule must equal the
    lexer's ``_NON_MACRO_LEAD_WORDS`` exactly."""
    macro_rules = [
        r["match"] for r in _all_rules(_grammar()) if "(?!(?:" in r.get("match", "")
    ]
    # at a statement's start, after a label, after a rep header, and on the
    # line a rep header continues on
    assert len(macro_rules) == 4
    for macro_rule in macro_rules:
        inner = re.search(r"\(\?!\(\?:([^)]*)\)", macro_rule)
        assert inner, "could not find the (?!(?:...)) exclusion group"
        assert set(inner.group(1).split("|")) == set(_NON_MACRO_LEAD_WORDS)


def test_directive_and_type_words_partition_the_exclusion_list():
    """Directives + types + {def,ns,rep} must reconstruct the exclusion list,
    and directives must not overlap types — ties both rules back to the single
    exported constant."""
    grammar = _grammar()
    directives = _alternation_words(
        _pattern_match_by_scope(grammar, "keyword.other.directive.flipjump")
    )
    types = _alternation_words(
        _pattern_match_by_scope(grammar, "support.type.flipjump")
    )
    assert directives.isdisjoint(types)
    assert directives | types | _KEYWORDS == set(_NON_MACRO_LEAD_WORDS)


def test_bit_is_not_a_type():
    """`bit` is deliberately NOT a type (the IDE colours it as an identifier)."""
    grammar = _grammar()
    types = _alternation_words(
        _pattern_match_by_scope(grammar, "support.type.flipjump")
    )
    assert "bit" not in types


def test_both_plugins_ship_the_same_stl():
    """`npm run sync-stl` writes the stl into both plugins; go-to-definition
    falls back to it, so the two copies must be the same files."""
    copies = [
        _EDITORS / "vscode" / "stl",
        _EDITORS / "jetbrains-plugin" / "src" / "main" / "resources" / "flipjump-stl",
    ]
    contents = [
        {
            path.relative_to(copy).as_posix(): path.read_text(encoding="utf-8").replace("\r\n", "\n")
            for path in sorted(copy.rglob("*"))
            if path.is_file()
        }
        for copy in copies
    ]
    assert contents[0] == contents[1]
    assert "runlib.fj" in contents[0] and "hex/math.fj" in contents[0]


def test_synced_copies_are_byte_identical_to_canonical():
    """`npm run sync` copies the canonical grammar into the VS Code extension;
    the committed copy must match byte-for-byte."""
    canonical_grammar = _CANONICAL_GRAMMAR.read_bytes()
    copy = _EDITORS / "vscode" / "syntaxes" / "flipjump.tmLanguage.json"
    assert copy.read_bytes() == canonical_grammar, f"{copy} drifted; run `npm run sync`"


# ---- colour parity with the fj-dark Pygments style ----
#
# The fj-dark palette is mirrored by hand in three editor tables — the VS Code
# `configurationDefaults` (editors/vscode/package.json), the JetBrains
# `.tmTheme`, and the preview renderer's `editors/colors.mjs`. The canonical
# source is the Pygments style. These tests assert every copy stays equal to it
# (both the foreground colours and the bold/italic font styles), so the three
# copies cannot silently diverge from each other or from the docs site.

def _style_foreground_hexes() -> set[str]:
    """The distinct token foreground colours in the fj-dark Pygments style."""
    out: set[str] = set()
    for value in FlipJumpDarkStyle.styles.values():
        out |= _hexes(value)
    return out


def _style_styled_pairs() -> set[tuple[str, str]]:
    """(hex, fontStyle) pairs the Pygments style marks bold/italic, e.g.
    ``("#569cd6", "bold")`` for keywords and ``("#6a9955", "italic")`` for
    comments."""
    out: set[tuple[str, str]] = set()
    for value in FlipJumpDarkStyle.styles.values():
        hexes = _hexes(value)
        for style in ("bold", "italic"):
            if style in value:
                out |= {(h, style) for h in hexes}
    return out


def _vscode_rules() -> list[dict]:
    pkg = json.loads(_VSCODE_PKG.read_text(encoding="utf-8"))
    return pkg["contributes"]["configurationDefaults"][
        "editor.tokenColorCustomizations"
    ]["textMateRules"]


def _vscode_foreground_hexes() -> set[str]:
    return {
        r["settings"]["foreground"].lower()
        for r in _vscode_rules()
        if r["settings"].get("foreground")
    }


def _vscode_styled_pairs() -> set[tuple[str, str]]:
    return {
        (r["settings"]["foreground"].lower(), r["settings"]["fontStyle"])
        for r in _vscode_rules()
        if r["settings"].get("fontStyle") and r["settings"].get("foreground")
    }


def _tmtheme_styled_pairs() -> set[tuple[str, str]]:
    import plistlib

    theme = plistlib.loads(_CANONICAL_THEME.read_bytes())
    out: set[tuple[str, str]] = set()
    for entry in theme["settings"]:
        s = entry.get("settings", {})
        if s.get("fontStyle") and s.get("foreground"):
            out.add((s["foreground"].lower(), s["fontStyle"]))
    return out


# Each SCOPE_COLORS entry in colors.mjs looks like:
#   ["scope.name", { foreground: "#aabbcc", fontStyle: "bold" }],
_MJS_ENTRY = re.compile(
    r'foreground:\s*"(#[0-9a-fA-F]{6})"(?:\s*,\s*fontStyle:\s*"(\w+)")?'
)


def _colors_mjs_entries() -> list[tuple[str, str | None]]:
    return [
        (fg.lower(), style or None)
        for fg, style in _MJS_ENTRY.findall(_COLORS_MJS.read_text(encoding="utf-8"))
    ]


def test_vscode_colours_match_the_fj_dark_style():
    """The VS Code extension's token colours must be exactly the foreground
    palette of the docs-site fj-dark style — no more, no fewer."""
    assert _vscode_foreground_hexes() == _style_foreground_hexes()


def test_colors_mjs_matches_the_fj_dark_style():
    """The preview renderer's colour table must use the same palette."""
    mjs_hexes = {fg for fg, _ in _colors_mjs_entries()}
    assert mjs_hexes == _style_foreground_hexes()


def test_canonical_theme_covers_the_fj_dark_palette():
    """Every fj-dark token colour must appear in the canonical .tmTheme (which
    additionally carries editor-chrome colours, hence subset not equality)."""
    theme_hexes = _hexes(_CANONICAL_THEME.read_text(encoding="utf-8"))
    assert _style_foreground_hexes() <= theme_hexes


def test_bold_italic_font_styles_agree_everywhere():
    """The bold/italic emphases must match the Pygments style across all three
    editor tables — catches a colour being styled in one place but not another
    (e.g. bold `def` in VS Code but plain in JetBrains)."""
    expected = _style_styled_pairs()
    mjs_pairs = {(fg, style) for fg, style in _colors_mjs_entries() if style}
    assert _vscode_styled_pairs() == expected
    assert _tmtheme_styled_pairs() == expected
    assert mjs_pairs == expected

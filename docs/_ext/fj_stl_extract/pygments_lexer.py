"""Pygments lexer for FlipJump source.

Mirrors the Monaco/Monarch tokenizer that ships with the FlipJump IDE
at https://fj.tomhe.app — token kinds match exactly so this docs site
and the IDE colour `.fj` code blocks identically.

Reference: `components/CodeEditor.tsx` in the fj.tomhe.app repo,
`monaco.languages.setMonarchTokensProvider('flipjump', { ... })` call.

Token mapping (Monarch → Pygments):

    keywords ['ns', 'rep']        → Keyword
    'def'                          → Keyword.Declaration
    types ['dbit','dw','w','bit'] → Keyword.Type
    directives ['pad','reserve','segment','wflip','assert'] → Name.Builtin
    labels (ident before ':')     → Name.Label
    constants (ident before '=')  → Name.Constant
    macro names (after `def`)     → Name.Function
    macro calls (ident at line start, no `:`/`=`)
                                  → Name.Function.Magic
    `//` line comments            → Comment.Single
    numbers (0x, 0b, decimal)     → Number.Hex / Number.Bin / Number.Integer
    strings ("..." or '...')      → String.Double / String.Single
    `;` `,`                       → Punctuation
    operator chars                → Operator
    everything else                → Text / Name
"""

from __future__ import annotations

from pygments.lexer import RegexLexer, bygroups, default, include, words
from pygments.token import (
    Comment,
    Keyword,
    Name,
    Number,
    Operator,
    Punctuation,
    String,
    Text,
    Whitespace,
)

__all__ = ["FlipJumpLexer"]


# Bare-word identifiers that should NEVER be classified as a macro
# call, even when they appear at line-start. Mirrors the negative
# lookahead in the IDE's macro-call regex.
_NON_MACRO_LEAD_WORDS = (
    "def", "ns", "rep", "pad", "reserve", "segment", "wflip", "assert",
    "dbit", "dw", "w",
    # NOTE: `bit` is NOT in the IDE's `types` list, so it must NOT be
    # excluded here either. The IDE colours `bit` as a plain identifier.
)


# A macro call's name: it may carry leading dots (namespace-relative: `.zero`,
# `..foo`) and single dots between segments (`.a.b`), but never consecutive
# dots after the first segment, and a lone `.` is never a call.
_NAME = r"\.*[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*"

# A statement with a `;` outside strings and comments is a flip-jump op
# (`a + dbit; b`), never a macro call.
_NO_SEMICOLON = r"""(?!(?:[^;"'/\n]|"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|/(?!/))*;)"""

# The name of a macro call, where a statement may start: not a language word,
# followed by an args list, a comment, or EOL. An argument never starts with
# `=` or `:`, so `foo = 5` and `foo :` are left to the constant and label rules.
_CALL = (
    r"((?!(?:" + "|".join(_NON_MACRO_LEAD_WORDS) + r")\b)" + _NO_SEMICOLON + _NAME + r")"
    r"(?=[ \t]+[^;\s/=:]|[ \t]*(?://|$))"
)

# `IDENT:` at the start of a statement. The `(?!:)` avoids a `::` digraph.
# (The `a :` of a ternary `c ? a : b` is not at the start, so it is no label.)
_LABEL = r"(^[ \t]*)([A-Za-z_]\w*)([ \t]*)(:)(?!:)"

_CONTINUATION = r"\\[ \t]*\n"


class FlipJumpLexer(RegexLexer):
    name = "FlipJump"
    aliases = ["fj", "flipjump", "FlipJump"]
    filenames = ["*.fj"]
    mimetypes = ["text/x-flipjump"]

    tokens = {
        "root": [
            # ---- Line continuation ----
            # A trailing backslash joins the next physical line, which is then
            # not the start of a statement. After a `rep(...)` header the next
            # line starts with the macro call.
            (r"(\))([ \t]*)(" + _CONTINUATION + r")",
             bygroups(Punctuation, Whitespace, Whitespace), "continued_rep"),
            (_CONTINUATION, Whitespace, "continued"),

            # ---- The start of a statement (parity with the IDE) ----
            # A macro call after a label: `dst: hex.vec 4`.
            (_LABEL + r"([ \t]*)" + _CALL,
             bygroups(Whitespace, Name.Label, Whitespace, Punctuation,
                      Whitespace, Name.Function.Magic)),
            # A macro call.
            (r"(^[ \t]*)" + _CALL, bygroups(Whitespace, Name.Function.Magic)),
            # A label.
            (_LABEL, bygroups(Whitespace, Name.Label, Whitespace, Punctuation)),

            include("inline"),
        ],

        # The line after a `rep(...) \`: its first name is the macro call.
        "continued_rep": [
            (r"([ \t]*)" + _CALL, bygroups(Whitespace, Name.Function.Magic),
             ("#pop", "continued")),
            default(("#pop", "continued")),
        ],

        # The rest of a continued statement: up to the end of a line that
        # does not end with a backslash.
        "continued": [
            (_CONTINUATION, Whitespace),
            (r"\n", Whitespace, "#pop"),
            include("inline"),
        ],

        "inline": [
            # ---- Strings FIRST so quoted content isn't reinterpreted ----
            # (CR-ist M5 finding: previously a string like "def" had the
            # outer quote eaten by the catchall and `def` mis-classified
            # as Keyword.Declaration.)
            (r'"([^"\\]|\\.)*"', String.Double),
            (r"'([^'\\]|\\.)*'", String.Single),

            (r"//[^\n]*", Comment.Single),

            # ---- Macro call after a rep(...) clause ----
            # `rep(n, i) bit.exact_xor ...` — the call follows the rep header,
            # so it isn't at line start. Anchor on the closing paren; the rep
            # header itself is coloured by the rules below.
            (r"(\))([ \t]*)" + _CALL,
             bygroups(Punctuation, Whitespace, Name.Function.Magic)),

            (r"[ \t]+", Whitespace),
            (r"\n", Whitespace),

            # ---- def NAME / ns NAME with the introduced-name coloured ----
            (r"(\bdef\b)([ \t]+)([A-Za-z_]\w*)",
             bygroups(Keyword.Declaration, Whitespace, Name.Function)),
            (r"(\bns\b)([ \t]+)([A-Za-z_]\w*)",
             bygroups(Keyword, Whitespace, Name.Namespace)),

            # ---- Other simple keywords ----
            (r"\brep\b", Keyword),

            # ---- Constants BEFORE type/directive rules ----
            # so `dw = ...` is constant LHS, not a type word.
            # `IDENT = expr`. The `(?!=)` after `=` is critical so the rule
            # does NOT fire on `a == b` (CR-ist M5 finding).
            (r"([A-Za-z_]\w*)([ \t]*)(=)(?!=)",
             bygroups(Name.Constant, Whitespace, Operator)),

            # ---- Directives ----
            (words(("pad", "reserve", "segment", "wflip", "assert"), suffix=r"\b"),
             Name.Builtin),

            # ---- Well-known type-like names ----
            # Matches the IDE's `types` list — NOT including `bit`,
            # which the IDE classifies as a plain identifier.
            (words(("dbit", "dw", "w"), suffix=r"\b"),
             Keyword.Type),

            # ---- Identifiers ----
            # Dotted prefixes (namespace navigation): `.foo`, `..tables.x`, `...deep`.
            (r"\.+[A-Za-z_][\w.]*", Name.Other),
            # Bare or dotted identifiers (`stl.startup`, `bit`, `_local`).
            (r"[A-Za-z_][\w.]*", Name),

            # ---- Literals ----
            (r"0[xX][0-9a-fA-F]+", Number.Hex),
            (r"0[bB][01]+", Number.Bin),
            (r"\d+", Number.Integer),

            # ---- Punctuation & operators ----
            (r"[;,{}()\[\]]", Punctuation),
            (r"[!=<>?@^|%&*+\-/:#$~]", Operator),

            # ---- Fallback ----
            (r".", Text),
        ],
    }

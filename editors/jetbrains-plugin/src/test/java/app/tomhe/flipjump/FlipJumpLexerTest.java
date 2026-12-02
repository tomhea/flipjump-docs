package app.tomhe.flipjump;

import com.intellij.psi.tree.IElementType;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;

/**
 * Parity with the docs-site Pygments lexer contract
 * (tests/test_extractor/test_pygments_lexer.py) — the same golden cases the
 * shared TextMate grammar is verified against, so the native plugin classifies
 * tokens identically to VS Code and the docs.
 */
public class FlipJumpLexerTest {

    /** Type of the first token whose exact text equals {@code needle}. */
    private static @org.jetbrains.annotations.Nullable IElementType typeOf(String src, String needle) {
        FlipJumpLexer lx = new FlipJumpLexer();
        lx.start(src, 0, src.length(), 0);
        while (lx.getTokenType() != null) {
            if (src.substring(lx.getTokenStart(), lx.getTokenEnd()).equals(needle)) {
                return lx.getTokenType();
            }
            lx.advance();
        }
        return null;
    }

    private static boolean anyTokenHasType(String src, IElementType type) {
        FlipJumpLexer lx = new FlipJumpLexer();
        lx.start(src, 0, src.length(), 0);
        while (lx.getTokenType() != null) {
            if (lx.getTokenType() == type) return true;
            lx.advance();
        }
        return false;
    }

    @Test public void defName() {
        assertSame(FlipJumpTokens.KEYWORD, typeOf("def startup", "def"));
        assertSame(FlipJumpTokens.MACRO_DEF, typeOf("def startup", "startup"));
    }

    @Test public void nsName() {
        assertSame(FlipJumpTokens.KEYWORD, typeOf("ns stl", "ns"));
        assertSame(FlipJumpTokens.NAMESPACE, typeOf("ns stl", "stl"));
    }

    @Test public void constantWithASpaceBeforeTheEqualsIsNotAMacroCall() {
        assertSame(FlipJumpTokens.CONSTANT, typeOf("foo = 5", "foo"));
        assertSame(FlipJumpTokens.CONSTANT, typeOf("    foo = 5", "foo"));
        assertSame(FlipJumpTokens.LABEL, typeOf("foo :", "foo"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("foo 5", "foo"));
    }

    /** Where a statement starts: labels, the calls after them, flip-jump ops and
     *  continued lines (the cases of editors/test/fixtures.mjs). */
    @Test public void statementStart() {
        assertSame("a macro call after a label", FlipJumpTokens.MACRO_CALL, typeOf("dst: hex.vec 4", "hex.vec"));
        assertSame("the label before a macro call", FlipJumpTokens.LABEL, typeOf("dst: hex.vec 4", "dst"));
        assertSame("a macro call right after a label", FlipJumpTokens.MACRO_CALL, typeOf("x:foo 1", "foo"));
        assertSame("a leading-dot macro call after a label", FlipJumpTokens.MACRO_CALL, typeOf("zero: .bit 0", ".bit"));
        assertSame("a lone macro call after a label", FlipJumpTokens.MACRO_CALL, typeOf("neg: .bit", ".bit"));
        assertSame("a flip-jump op after a label is not a call", FlipJumpTokens.IDENTIFIER, typeOf("x: a + dbit; b", "a"));
        assertSame("a directive after a label", FlipJumpTokens.LABEL, typeOf("x: wflip a, b", "x"));
        assertSame("the middle of a ternary is not a label", FlipJumpTokens.IDENTIFIER, typeOf("foo c ? a : b", "a"));
        assertSame("the middle of a ternary in a flip-jump op", FlipJumpTokens.IDENTIFIER, typeOf("; expr ? l1 : l0", "l1"));
        assertSame("a flip-jump op that starts with an expression", FlipJumpTokens.IDENTIFIER, typeOf("IO + bit;", "IO"));
        assertSame("a flip-jump op with both operands", FlipJumpTokens.IDENTIFIER, typeOf("label_ptr + dbit;l1", "label_ptr"));
        assertSame("a leading-dot flip-jump op", FlipJumpTokens.IDENTIFIER, typeOf(".IO + (bit ? 1 : 0);", ".IO"));
        assertSame("a ; in a string does not end a call", FlipJumpTokens.MACRO_CALL, typeOf("stl.output \"a;b\"", "stl.output"));
        assertSame("a ; in a char does not end a call", FlipJumpTokens.MACRO_CALL, typeOf("stl.output_char ';'", "stl.output_char"));
        assertSame("a ; in a comment does not end a call", FlipJumpTokens.MACRO_CALL, typeOf("foo 1 // a; b", "foo"));
        assertSame("~ is an operator", FlipJumpTokens.OPERATOR, typeOf("foo ~1", "~"));
        assertSame("a continued line does not start a call", FlipJumpTokens.IDENTIFIER, typeOf("wflip a, \\\n    b + dbit", "b"));
        assertSame("a continued line does not start a label", FlipJumpTokens.IDENTIFIER, typeOf("foo c ? \\\n    a : b", "a"));
        assertSame("the line after a continued line starts a call", FlipJumpTokens.MACRO_CALL, typeOf("foo a, \\\n    b\nbar 1", "bar"));
        assertSame("a rep header continued on the next line", FlipJumpTokens.MACRO_CALL, typeOf("rep(n, i) \\\n    .add.step n", ".add.step"));
    }

    @Test public void directives() {
        for (String d : new String[]{"pad", "reserve", "segment", "wflip", "assert"}) {
            assertSame(d, FlipJumpTokens.DIRECTIVE, typeOf(d, d));
        }
        assertSame(FlipJumpTokens.DIRECTIVE, typeOf("assert n >= 1, \"n must be at least 1\"", "assert"));
    }

    @Test public void types() {
        for (String t : new String[]{"dbit", "dw", "w"}) {
            assertSame(t, FlipJumpTokens.TYPE, typeOf(t, t));
        }
    }

    @Test public void bitIsNotAType() {
        assertSame(FlipJumpTokens.NAMESPACE, typeOf("ns bit", "bit"));
    }

    @Test public void label() {
        assertSame(FlipJumpTokens.LABEL, typeOf("code_start:", "code_start"));
    }

    @Test public void constant() {
        assertSame(FlipJumpTokens.CONSTANT, typeOf("dw = 2 * w", "dw"));
    }

    @Test public void equalityIsNotAConstant() {
        assertFalse(anyTokenHasType("; a == b", FlipJumpTokens.CONSTANT));
        assertSame(FlipJumpTokens.IDENTIFIER, typeOf("; a == b", "a"));
    }

    @Test public void defInsideStringIsNotKeyword() {
        assertSame(FlipJumpTokens.STRING, typeOf("\"def foo\"", "\"def foo\""));
        assertFalse(anyTokenHasType("\"def foo\"", FlipJumpTokens.KEYWORD));
    }

    @Test public void macroCallAtLineStart() {
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("stl.output_char 'H'", "stl.output_char"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("stl.startup arg1, arg2", "stl.startup"));
    }

    @Test public void dottedIdentMidLineIsPlain() {
        assertSame(FlipJumpTokens.IDENTIFIER, typeOf("; stl.startup", "stl.startup"));
    }

    @Test public void leadingDotIdentMidLine() {
        assertSame(FlipJumpTokens.IDENTIFIER, typeOf("; .tables.x", ".tables.x"));
    }

    @Test public void leadingDotMacroCallAtLineStart() {
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf(".zero a b", ".zero"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf(".a.b arg", ".a.b"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("..foo x", "..foo"));
    }

    @Test public void loneDotIsNotAMacroCall() {
        assertFalse(anyTokenHasType(". arg", FlipJumpTokens.MACRO_CALL));
    }

    @Test public void consecutiveDotsAfterNameAreNotAMacroCall() {
        assertFalse(anyTokenHasType(".a..b x", FlipJumpTokens.MACRO_CALL));
        // It stays a plain member reference, not a call.
        assertSame(FlipJumpTokens.IDENTIFIER, typeOf(".a..b x", ".a..b"));
    }

    @Test public void macroCallAfterRepClause() {
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("rep(n, i) bit.exact_xor a, b", "bit.exact_xor"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("rep(n, i) .zero a", ".zero"));
        assertSame(FlipJumpTokens.MACRO_CALL, typeOf("rep((1<<n), i) foo a", "foo"));
    }

    @Test public void closeParenNotFollowedByNameIsNotAMacroCall() {
        assertFalse(anyTokenHasType("wflip (a), b", FlipJumpTokens.MACRO_CALL));
    }

    @Test public void numbers() {
        assertSame(FlipJumpTokens.NUMBER, typeOf("0xCAFE", "0xCAFE"));
        assertSame(FlipJumpTokens.NUMBER, typeOf("0b1010", "0b1010"));
        assertSame(FlipJumpTokens.NUMBER, typeOf("12345", "12345"));
    }

    @Test public void strings() {
        assertSame(FlipJumpTokens.STRING, typeOf("\"hello\"", "\"hello\""));
        assertSame(FlipJumpTokens.STRING, typeOf("'H'", "'H'"));
    }

    @Test public void comment() {
        assertSame(FlipJumpTokens.COMMENT, typeOf("// this is a comment", "// this is a comment"));
    }

    @Test public void semicolonIsPunctuation() {
        assertSame(FlipJumpTokens.PUNCTUATION, typeOf("f;j", ";"));
    }

    @Test public void plusIsOperator() {
        assertSame(FlipJumpTokens.OPERATOR, typeOf("a + b", "+"));
    }

    /** A line-start `NAME =` is a constant, whether or not NAME is a word the
     *  macro-call rule excludes. */
    @Test public void lineStartAssignIsAConstant() {
        assertSame(FlipJumpTokens.CONSTANT, typeOf("hw = w/4", "hw"));
        assertSame(FlipJumpTokens.CONSTANT, typeOf("dw = 2 * w", "dw"));
    }
}

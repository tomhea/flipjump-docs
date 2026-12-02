package app.tomhe.flipjump;

import com.intellij.codeInsight.navigation.actions.GotoDeclarationAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess;
import com.intellij.psi.PsiElement;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Go-to-definition, in a headless IDE: the project's own {@code def}s (through
 * the index), and the stl shipped with the plugin when the project has none.
 */
public class FlipJumpGotoDeclarationTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        VirtualFile stl = FlipJumpStlLibrary.root();
        assertNotNull("the stl is not among the plugin's resources", stl);
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), stl.getPath());
    }

    /** "file name: the line of the def" of every target of a click at the caret of {@code main.fj}. */
    private List<String> targets(String mainText) {
        myFixture.configureByText("main.fj", mainText);
        PsiElement[] found = GotoDeclarationAction.findAllTargetElements(
            getProject(), myFixture.getEditor(), myFixture.getCaretOffset());
        return Arrays.stream(found).map(el -> {
            String text = el.getContainingFile().getText();
            int start = text.lastIndexOf('\n', el.getTextOffset()) + 1;
            int end = text.indexOf('\n', el.getTextOffset());
            return el.getContainingFile().getName() + ": " + text.substring(start, end < 0 ? text.length() : end).trim();
        }).sorted().collect(Collectors.toList());
    }

    public void testADefInAnotherFileOfTheProject() {
        myFixture.addFileToProject("lib.fj", "ns mine {\n    def my_xor a, b {\n    }\n}\n");
        assertEquals(List.of("lib.fj: def my_xor a, b {"), targets("mine.my_<caret>xor a, b\n"));
    }

    public void testADefLaterInTheSameFile() {
        assertEquals(List.of("main.fj: def helper x {"), targets("hel<caret>per 5\ndef helper x {\n}\n"));
    }

    public void testEveryDefOfTheNameIsOffered() {
        myFixture.addFileToProject("a.fj", "ns a {\n    def twice x {\n    }\n}\n");
        myFixture.addFileToProject("b.fj", "ns b {\n    def twice x, y {\n    }\n}\n");
        assertEquals(List.of("a.fj: def twice x {", "b.fj: def twice x, y {"), targets("a.tw<caret>ice 1\n"));
    }

    public void testOnlyAnExactNameMatches() {
        myFixture.addFileToProject("lib.fj", "def my_xor2 a {\n}\n// def my_xor a\nredef my_xor a\n");
        assertEquals(List.of(), targets("my_<caret>xor a\n"));
    }

    public void testANewFileIsFoundWithoutReopening() {
        assertEquals(List.of(), targets("late_ma<caret>cro 1\n"));
        myFixture.addFileToProject("late.fj", "def late_macro a {\n}\n");
        assertEquals(List.of("late.fj: def late_macro a {"), targets("late_ma<caret>cro 1\n"));
    }

    public void testTheShippedStlWhenTheProjectHasNoSuchDef() {
        List<String> found = targets("stl.startup_and_<caret>init_all\n");
        assertFalse("startup_and_init_all was not found in the shipped stl", found.isEmpty());
        for (String target : found) assertTrue(target, target.startsWith("runlib.fj: def startup_and_init_all"));
    }

    public void testTheProjectsOwnDefWinsOverTheShippedStl() {
        myFixture.addFileToProject("mine.fj", "def startup_and_init_all {\n}\n");
        assertEquals(List.of("mine.fj: def startup_and_init_all {"), targets("startup_and_<caret>init_all\n"));
    }

    public void testNoTargetOutsideAFlipJumpFile() {
        myFixture.addFileToProject("lib.fj", "def my_xor a {\n}\n");
        myFixture.configureByText("notes.txt", "my_<caret>xor a\n");
        PsiElement[] found = GotoDeclarationAction.findAllTargetElements(
            getProject(), myFixture.getEditor(), myFixture.getCaretOffset());
        assertEquals(0, found.length);
    }
}

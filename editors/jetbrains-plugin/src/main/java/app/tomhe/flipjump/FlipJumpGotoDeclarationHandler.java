package app.tomhe.flipjump;

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.indexing.FileBasedIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Go-to-definition for FlipJump macros. Ctrl/Cmd+click (or Go to Declaration) on
 * a macro name jumps to its {@code def} — like a search for {@code def NAME }.
 * One hit jumps straight there; several show the usual popup.
 *
 * <p>The word is the single dotted segment under the cursor, so clicking
 * {@code xor} in {@code hex.xor a b c} looks for {@code def xor} — the {@code hex.}
 * namespace prefix is dropped, because a macro is declared {@code def xor} inside
 * {@code ns hex}, never {@code def hex.xor}.
 *
 * <p>Where it looks: the project's own files; if they declare no such macro, the
 * project's libraries (such as the installed {@code flipjump} Python package);
 * and if those do not either, the stl that ships with the plugin. The files come
 * from {@link FlipJumpDefIndex}, so no other file is read.
 */
public final class FlipJumpGotoDeclarationHandler implements GotoDeclarationHandler {

    @Override
    public PsiElement @Nullable [] getGotoDeclarationTargets(@Nullable PsiElement sourceElement,
                                                             int offset, @Nullable Editor editor) {
        if (sourceElement == null || editor == null) return null;
        // This is a global extension point fired for every language, so only act
        // on clicks inside a FlipJump file — otherwise we'd hijack go-to-decl in
        // other languages whenever a word coincides with a FlipJump macro name.
        if (!(sourceElement.getContainingFile() instanceof FlipJumpFile)) return null;
        Project project = sourceElement.getProject();
        // The index below is not available while the indexes are still building:
        // bail out gracefully rather than throwing IndexNotReadyException.
        if (DumbService.isDumb(project)) return null;

        String name = segmentAt(editor.getDocument().getCharsSequence(), offset);
        if (name == null) return null;

        Pattern declaration = Pattern.compile("(?m)^[ \\t]*def[ \\t]+(" + Pattern.quote(name) + ")(?![\\w.])");
        List<PsiElement> targets = new ArrayList<>();
        PsiManager psiManager = PsiManager.getInstance(project);
        FileDocumentManager docs = FileDocumentManager.getInstance();
        for (VirtualFile file : declaringFiles(project, name)) {
            Document doc = docs.getDocument(file);
            PsiFile psiFile = psiManager.findFile(file);
            if (doc == null || psiFile == null) continue;
            Matcher m = declaration.matcher(doc.getCharsSequence());
            while (m.find()) {
                PsiElement el = psiFile.findElementAt(m.start(1));
                if (el != null) targets.add(el);
            }
        }
        return targets.isEmpty() ? null : targets.toArray(PsiElement.EMPTY_ARRAY);
    }

    /** The files that declare a macro named {@code name}: the project's own; or
     *  else its libraries'; or else the shipped stl's. */
    private static @NotNull List<VirtualFile> declaringFiles(@NotNull Project project, @NotNull String name) {
        ProjectFileIndex roots = ProjectFileIndex.getInstance(project);
        List<VirtualFile> own = new ArrayList<>(), libraries = new ArrayList<>(), shipped = new ArrayList<>();
        for (VirtualFile file : FileBasedIndex.getInstance().getContainingFiles(
                FlipJumpDefIndex.NAME, name, GlobalSearchScope.allScope(project))) {
            (roots.isInContent(file) ? own : FlipJumpStlLibrary.contains(file) ? shipped : libraries).add(file);
        }
        return !own.isEmpty() ? own : !libraries.isEmpty() ? libraries : shipped;
    }

    /** The FlipJump identifier segment around {@code offset} — letters/underscore
     *  then word chars, stopping at dots — or null if there isn't one. */
    private static @Nullable String segmentAt(CharSequence text, int offset) {
        int len = text.length();
        if (offset > len) offset = len;
        if (offset < 0) offset = 0;
        int start = offset, end = offset;
        while (start > 0 && isWordChar(text.charAt(start - 1))) start--;
        while (end < len && isWordChar(text.charAt(end))) end++;
        if (start == end) return null;
        char first = text.charAt(start);
        if (!(first == '_' || Character.isLetter(first))) return null; // not a number
        return text.subSequence(start, end).toString();
    }

    private static boolean isWordChar(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }
}

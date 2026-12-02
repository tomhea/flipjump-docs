package app.tomhe.flipjump;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.AdditionalLibraryRootsProvider;
import com.intellij.openapi.roots.SyntheticLibrary;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URL;
import java.util.Collection;
import java.util.List;

/**
 * The copy of the FlipJump standard library that ships inside the plugin
 * ({@code resources/flipjump-stl}), offered to every project as a read-only
 * library: go-to-definition falls back to it when neither the project nor its
 * own libraries (such as the installed {@code flipjump} Python package) declare
 * the macro.
 */
public final class FlipJumpStlLibrary extends AdditionalLibraryRootsProvider {
    /** The folder of the shipped stl, or null if it cannot be found. */
    public static @Nullable VirtualFile root() {
        URL url = FlipJumpStlLibrary.class.getResource("/flipjump-stl");
        return url == null ? null : VfsUtil.findFileByURL(url);
    }

    /** Is the file part of the shipped stl? */
    public static boolean contains(@NotNull VirtualFile file) {
        VirtualFile root = root();
        return root != null && VfsUtilCore.isAncestor(root, file, false);
    }

    @Override
    public @NotNull Collection<SyntheticLibrary> getAdditionalProjectLibraries(@NotNull Project project) {
        VirtualFile root = root();
        return root == null ? List.of() : List.of(SyntheticLibrary.newImmutableLibrary(List.of(root)));
    }

    @Override
    public @NotNull Collection<VirtualFile> getRootsToWatch(@NotNull Project project) {
        VirtualFile root = root();
        return root == null ? List.of() : List.of(root);
    }
}

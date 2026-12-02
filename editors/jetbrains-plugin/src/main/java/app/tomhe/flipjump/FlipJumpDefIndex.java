package app.tomhe.flipjump;

import com.intellij.util.indexing.DataIndexer;
import com.intellij.util.indexing.DefaultFileTypeSpecificInputFilter;
import com.intellij.util.indexing.FileBasedIndex;
import com.intellij.util.indexing.FileContent;
import com.intellij.util.indexing.ID;
import com.intellij.util.indexing.ScalarIndexExtension;
import com.intellij.util.io.EnumeratorStringDescriptor;
import com.intellij.util.io.KeyDescriptor;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which {@code .fj} files declare a macro of a given name. The IDE keeps it
 * current as files change, so go-to-definition asks it for the few files that
 * declare the clicked name instead of reading every file of the project.
 */
public final class FlipJumpDefIndex extends ScalarIndexExtension<String> {
    public static final ID<String, Void> NAME = ID.create("flipjump.macro.defs");

    /** Optional indent, {@code def}, whitespace, then the name with nothing
     *  identifier-like after it: {@code (?![\w.])} rejects a trailing word char
     *  or dot, so {@code def xor} and {@code def xor{} declare {@code xor}, but
     *  {@code redef xor} and {@code def xor.foo} declare nothing. */
    static final Pattern DECLARATION = Pattern.compile("(?m)^[ \\t]*def[ \\t]+([A-Za-z_]\\w*)(?![\\w.])");

    @Override
    public @NotNull ID<String, Void> getName() {
        return NAME;
    }

    @Override
    public @NotNull DataIndexer<String, Void, FileContent> getIndexer() {
        return content -> {
            Map<String, Void> names = new HashMap<>();
            Matcher declaration = DECLARATION.matcher(content.getContentAsText());
            while (declaration.find()) names.put(declaration.group(1), null);
            return names;
        };
    }

    @Override
    public @NotNull KeyDescriptor<String> getKeyDescriptor() {
        return EnumeratorStringDescriptor.INSTANCE;
    }

    @Override
    public int getVersion() {
        return 1;
    }

    @Override
    public FileBasedIndex.@NotNull InputFilter getInputFilter() {
        return new DefaultFileTypeSpecificInputFilter(FlipJumpFileType.INSTANCE);
    }

    @Override
    public boolean dependsOnFileContent() {
        return true;
    }
}

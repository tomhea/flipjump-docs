/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.app.plugin.PluginCategoryNames;
import ghidra.app.plugin.ProgramPlugin;
import ghidra.app.services.CodeViewerService;
import ghidra.app.util.viewer.field.FieldFactory;
import ghidra.app.util.viewer.format.FieldFormatModel;
import ghidra.app.util.viewer.format.FormatManager;
import ghidra.framework.plugintool.PluginInfo;
import ghidra.framework.plugintool.PluginTool;
import ghidra.framework.plugintool.util.PluginStatus;
import ghidra.program.model.listing.Program;

/**
 * Adds the "FlipJump Value" listing field automatically, so a FlipJump program shows the live
 * combined value (bit→decimal / hex→0x… / str→"…") next to each data run without the user having to
 * add the field by hand. When a FlipJump program is opened, the field is appended to the listing's
 * Instruction/Data format (once) if it is not already present.
 */
//@formatter:off
@PluginInfo(
	status = PluginStatus.STABLE,
	packageName = "FlipJump",
	category = PluginCategoryNames.CODE_VIEWER,
	shortDescription = "FlipJump listing value field",
	description = "Shows the live combined value of FlipJump bit/hex/str data runs in the listing."
)
//@formatter:on
public class FlipJumpPlugin extends ProgramPlugin {

	public FlipJumpPlugin(PluginTool tool) {
		super(tool);
		log("constructor");
	}

	@Override
	protected void programActivated(Program program) {
		log("programActivated lang=" + (program == null ? "null" : program.getLanguageID()));
		addValueField(program);
	}

	@Override
	protected void init() {
		log("init currentProgram=" + (getCurrentProgram() == null ? "null"
				: getCurrentProgram().getLanguageID()));
		addValueField(getCurrentProgram());
	}

	private void addValueField(Program program) {
		boolean fj = program != null
				&& program.getLanguage().getProcessor().toString().equalsIgnoreCase("FlipJump");
		log("addValueField fj=" + fj);
		if (!fj) {
			return;
		}
		try {
			CodeViewerService cvs = tool.getService(CodeViewerService.class);
			log("  CodeViewerService=" + (cvs != null));
			if (cvs == null) {
				return;
			}
			FormatManager fm = cvs.getFormatManager();
			FieldFormatModel model = fm.getCodeUnitFormat();
			log("  model=" + (model == null ? "null" : model.getName()));
			if (model == null) {
				return;
			}
			// The combined value is now shown as the data run's EOL comment (set by the analyzer),
			// which renders cleanly on the data line. Remove the old custom value field that earlier
			// versions added (it floated above an array's header), and drop any now-empty extra row.
			int removed = 0;
			for (int r = model.getNumRows() - 1; r >= 0; r--) {
				FieldFactory[] fs = model.getFactorys(r);
				for (int c = fs.length - 1; c >= 0; c--) {
					if ("FlipJump Value".equals(fs[c].getFieldName())) {
						model.removeFactory(r, c);
						removed++;
					}
				}
			}
			for (int r = model.getNumRows() - 1; r >= 1; r--) {
				if (model.getFactorys(r).length == 0) {
					model.removeRow(r);
				}
			}
			if (removed > 0) {
				fm.update();
			}
			log("  removed old value field x" + removed);
		} catch (Exception e) {
			log("  EXCEPTION " + e);
		}
	}

	/** TEMP DEBUG: append a line to C:/temp/fj_plugin.log so the lifecycle is visible on disk. */
	private static void log(String msg) {
		try {
			java.nio.file.Path p = java.nio.file.Paths.get("C:/temp/fj_plugin.log");
			java.nio.file.Files.createDirectories(p.getParent());
			java.nio.file.Files.write(p, ("FJPLUGIN " + msg + "\n").getBytes(),
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Exception e) {
			// ignore
		}
	}
}

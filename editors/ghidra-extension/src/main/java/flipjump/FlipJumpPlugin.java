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
	}

	@Override
	protected void programActivated(Program program) {
		if (program == null
				|| !program.getLanguage().getProcessor().toString().equalsIgnoreCase("FlipJump")) {
			return;
		}
		CodeViewerService cvs = tool.getService(CodeViewerService.class);
		if (cvs == null) {
			return;
		}
		FormatManager fm = cvs.getFormatManager();
		FieldFormatModel model = fm.getModel(FieldFormatModel.INSTRUCTION_OR_DATA);
		if (model == null || hasValueField(model)) {
			return;
		}
		// Append the value on its own row (it renders only for FlipJump data runs; null elsewhere).
		model.addFactory(new FlipJumpValueFieldFactory(), model.getNumRows(), 0);
	}

	private static boolean hasValueField(FieldFormatModel model) {
		for (FieldFactory f : model.getFactorys()) {
			if (f instanceof FlipJumpValueFieldFactory) {
				return true;
			}
		}
		return false;
	}
}

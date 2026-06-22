/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.util.Iterator;

import ghidra.app.plugin.PluginCategoryNames;
import ghidra.app.plugin.ProgramPlugin;
import ghidra.app.services.CodeViewerService;
import ghidra.app.util.viewer.field.FieldFactory;
import ghidra.app.util.viewer.format.FieldFormatModel;
import ghidra.app.util.viewer.format.FormatManager;
import ghidra.framework.model.DomainObjectChangeRecord;
import ghidra.framework.model.DomainObjectChangedEvent;
import ghidra.framework.model.DomainObjectListener;
import ghidra.framework.plugintool.PluginInfo;
import ghidra.framework.plugintool.PluginTool;
import ghidra.framework.plugintool.util.PluginStatus;
import ghidra.program.model.address.Address;
import ghidra.program.model.data.Array;
import ghidra.program.model.data.DataType;
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.DataIterator;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.listing.Program;
import ghidra.program.util.ProgramChangeRecord;
import ghidra.program.util.ProgramEvent;

/**
 * Keeps the "= &lt;value&gt;" EOL comment on FlipJump data runs in sync: the analyzer sets it at
 * analysis time, and this plugin refreshes it live whenever a run is retyped or split (which fires
 * CODE_ADDED / CODE_REMOVED), so retyping bit↔hex↔str updates the shown value immediately. Also
 * removes the obsolete custom "FlipJump Value" listing field a previous version added.
 */
//@formatter:off
@PluginInfo(
	status = PluginStatus.STABLE,
	packageName = "FlipJump",
	category = PluginCategoryNames.CODE_VIEWER,
	shortDescription = "FlipJump data-run value",
	description = "Refreshes the live combined-value comment on FlipJump bit/hex/str data runs."
)
//@formatter:on
public class FlipJumpPlugin extends ProgramPlugin implements DomainObjectListener {

	private boolean updating = false;

	public FlipJumpPlugin(PluginTool tool) {
		super(tool);
	}

	@Override
	protected void programActivated(Program program) {
		removeObsoleteField();
		if (isFlipJump(program)) {
			program.addListener(this);
		}
	}

	@Override
	protected void programDeactivated(Program program) {
		if (program != null) {
			program.removeListener(this);
		}
	}

	@Override
	public void domainObjectChanged(DomainObjectChangedEvent ev) {
		if (updating || !ev.contains(ProgramEvent.CODE_ADDED, ProgramEvent.CODE_REMOVED)) {
			return;
		}
		Program p = getCurrentProgram();
		if (!isFlipJump(p)) {
			return;
		}
		updating = true;
		int tx = p.startTransaction("FlipJump value");
		try {
			for (Iterator<DomainObjectChangeRecord> it = ev.iterator(); it.hasNext();) {
				DomainObjectChangeRecord rec = it.next();
				if (rec instanceof ProgramChangeRecord) {
					ProgramChangeRecord pcr = (ProgramChangeRecord) rec;
					if (pcr.getStart() != null) {
						refreshRange(p, pcr.getStart(), pcr.getEnd());
					}
				}
			}
		} catch (Exception e) {
			// ignore
		} finally {
			p.endTransaction(tx, true);
			updating = false;
		}
	}

	/** Recompute the "= value" comment for every FlipJump data-run array in [start, end]. */
	private static void refreshRange(Program p, Address start, Address end) {
		Listing listing = p.getListing();
		Address last = (end != null) ? end : start;
		DataIterator di = listing.getDefinedData(start, true);
		while (di.hasNext()) {
			Data d = di.next();
			if (d.getMinAddress().compareTo(last) > 0) {
				break;
			}
			FlipJumpDataBase elem = element(d);
			if (elem != null) {
				long[] values = FlipJumpDataBase.readValues(d, d.getLength());
				listing.setComment(d.getAddress(), CodeUnit.EOL_COMMENT,
						"= " + elem.combinedValue(values));
			}
		}
	}

	private static FlipJumpDataBase element(Data d) {
		DataType dt = d.getDataType();
		if (dt instanceof Array) {
			DataType e = ((Array) dt).getDataType();
			if (e instanceof FlipJumpDataBase) {
				return (FlipJumpDataBase) e;
			}
		}
		return null;
	}

	private static boolean isFlipJump(Program p) {
		return p != null
				&& p.getLanguage().getProcessor().toString().equalsIgnoreCase("FlipJump");
	}

	/** Remove the obsolete custom "FlipJump Value" field (the value is an EOL comment now). */
	private void removeObsoleteField() {
		try {
			CodeViewerService cvs = tool.getService(CodeViewerService.class);
			if (cvs == null) {
				return;
			}
			FormatManager fm = cvs.getFormatManager();
			FieldFormatModel model = fm.getCodeUnitFormat();
			if (model == null) {
				return;
			}
			boolean changed = false;
			for (int r = model.getNumRows() - 1; r >= 0; r--) {
				FieldFactory[] fs = model.getFactorys(r);
				for (int c = fs.length - 1; c >= 0; c--) {
					if ("FlipJump Value".equals(fs[c].getFieldName())) {
						model.removeFactory(r, c);
						changed = true;
					}
				}
			}
			for (int r = model.getNumRows() - 1; r >= 1; r--) {
				if (model.getFactorys(r).length == 0) {
					model.removeRow(r);
				}
			}
			if (changed) {
				fm.update();
			}
		} catch (Exception e) {
			// ignore
		}
	}
}

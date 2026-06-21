/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.awt.Color;
import java.math.BigInteger;

import docking.widgets.fieldpanel.field.AttributedString;
import docking.widgets.fieldpanel.field.FieldElement;
import docking.widgets.fieldpanel.field.TextFieldElement;
import docking.widgets.fieldpanel.support.FieldLocation;
import ghidra.app.util.ListingHighlightProvider;
import ghidra.app.util.viewer.field.FieldFactory;
import ghidra.app.util.viewer.field.ListingField;
import ghidra.app.util.viewer.field.ListingTextField;
import ghidra.app.util.viewer.format.FieldFormatModel;
import ghidra.app.util.viewer.proxy.ProxyObj;
import ghidra.framework.options.Options;
import ghidra.framework.options.ToolOptions;
import ghidra.program.model.data.Array;
import ghidra.program.model.data.DataType;
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Data;
import ghidra.program.util.ProgramLocation;

/**
 * A listing field that shows the live combined value of a FlipJump data run — an array of
 * {@link FlipJumpDataType} elements — computed from the bytes (bit→decimal, hex→{@code 0x…},
 * str→{@code "…"}). Because it is recomputed every redraw, retyping the array (bit/hex/str) or
 * splitting it updates the value immediately, with no stale comment. Enable it via the listing's
 * field formatter ("FlipJump Value"). Auto-discovered as a {@link FieldFactory} ExtensionPoint.
 */
public class FlipJumpValueFieldFactory extends FieldFactory {

	public static final String FIELD_NAME = "FlipJump Value";

	public FlipJumpValueFieldFactory() {
		super(FIELD_NAME);
	}

	private FlipJumpValueFieldFactory(FieldFormatModel model, ListingHighlightProvider hl,
			Options displayOptions, Options fieldOptions) {
		super(FIELD_NAME, model, hl, displayOptions, fieldOptions);
	}

	@Override
	public FieldFactory newInstance(FieldFormatModel model, ListingHighlightProvider hl,
			ToolOptions displayOptions, ToolOptions fieldOptions) {
		return new FlipJumpValueFieldFactory(model, hl, displayOptions, fieldOptions);
	}

	@Override
	public boolean acceptsType(int category, Class<?> proxyObjectClass) {
		return CodeUnit.class.isAssignableFrom(proxyObjectClass)
				&& (category == FieldFormatModel.INSTRUCTION_OR_DATA
						|| category == FieldFormatModel.OPEN_DATA);
	}

	@Override
	public ListingField getField(ProxyObj<?> proxy, int varWidth) {
		Object obj = proxy.getObject();
		if (!enabled || !(obj instanceof Data)) {
			return null;
		}
		Data d = (Data) obj;
		FlipJumpDataType elem = elementType(d);
		if (elem == null) {
			return null;
		}
		long[] values = FlipJumpDataType.readValues(d, d.getLength());
		String text = elem.combinedValue(values);
		AttributedString as = new AttributedString(text, new Color(0x0a4f8b), getMetrics());
		FieldElement fe = new TextFieldElement(as, 0, 0);
		return ListingTextField.createSingleLineTextField(this, proxy, fe, startX + varWidth, width,
				hlProvider);
	}

	@Override
	public ProgramLocation getProgramLocation(int row, int col, ListingField bf) {
		return null;
	}

	@Override
	public FieldLocation getFieldLocation(ListingField bf, BigInteger index, int fieldNum,
			ProgramLocation loc) {
		return null;
	}

	/** The FlipJump element type if {@code d} is an array of one, else null. */
	private static FlipJumpDataType elementType(Data d) {
		DataType dt = d.getDataType();
		if (dt instanceof Array) {
			DataType e = ((Array) dt).getDataType();
			if (e instanceof FlipJumpDataType) {
				return (FlipJumpDataType) e;
			}
		}
		return null;
	}
}

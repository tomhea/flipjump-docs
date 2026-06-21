/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/** One op read as a bit; a run of these (8 ops per char, LSB-first bits) reads as text. */
public class FlipJumpStrData extends FlipJumpDataType {

	public FlipJumpStrData() {
		this(null);
	}

	public FlipJumpStrData(DataTypeManager dtm) {
		super("str.data", dtm);
	}

	@Override
	public DataType clone(DataTypeManager dtm) {
		return dtm == getDataTypeManager() ? this : new FlipJumpStrData(dtm);
	}

	@Override
	public String getDescription() {
		return "FlipJump data as text (8 ops per char, LSB-first bits); run value is a string";
	}

	@Override
	String perOpText(long k) {
		return Long.toString(k & 1);
	}

	@Override
	String combinedValue(long[] values) {
		return strText(values);
	}
}

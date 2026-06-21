/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/** One op read as a bit (0/1); a run of these reads as a binary number, LSB first. */
public class FlipJumpBitData extends FlipJumpDataType {

	public FlipJumpBitData() {
		this(null);
	}

	public FlipJumpBitData(DataTypeManager dtm) {
		super("bit.data", dtm);
	}

	@Override
	public DataType clone(DataTypeManager dtm) {
		return dtm == getDataTypeManager() ? this : new FlipJumpBitData(dtm);
	}

	@Override
	public String getDescription() {
		return "FlipJump data as bits (one bit per op, LSB first); run value is a binary number";
	}

	@Override
	String perOpText(long k) {
		return Long.toString(k & 1);
	}

	@Override
	String combinedValue(long[] values) {
		return bitText(values);
	}
}

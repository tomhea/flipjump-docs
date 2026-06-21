/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/** One op read as a nibble; a run of these reads as a hex number, LSB first. */
public class FlipJumpHexDataType extends FlipJumpDataBase {

	public FlipJumpHexDataType() {
		this(null);
	}

	public FlipJumpHexDataType(DataTypeManager dtm) {
		super("hex.data", dtm);
	}

	@Override
	public DataType clone(DataTypeManager dtm) {
		return dtm == getDataTypeManager() ? this : new FlipJumpHexDataType(dtm);
	}

	@Override
	public String getDescription() {
		return "FlipJump data as nibbles (one nibble per op, LSB first); run value is a hex number";
	}

	@Override
	String perOpText(long k) {
		return Long.toString(k & 0xf);
	}

	@Override
	String combinedValue(long[] values) {
		return hexText(values);
	}
}

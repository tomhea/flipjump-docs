/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.math.BigInteger;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/**
 * A data run read as a hex number: each op is one nibble, least-significant first. Always applies
 * (any data value fits a nibble via its low 4 bits). Example: {@code hex.data} over 3 ops {@code 0x25}.
 */
public class FlipJumpHexData extends FlipJumpDataType {

	public FlipJumpHexData() {
		this(null);
	}

	public FlipJumpHexData(DataTypeManager dtm) {
		super("hex.data", dtm);
	}

	@Override
	public DataType clone(DataTypeManager dtm) {
		return dtm == getDataTypeManager() ? this : new FlipJumpHexData(dtm);
	}

	@Override
	public String getDescription() {
		return "FlipJump data run read as a hex number (one nibble per op, LSB first)";
	}

	@Override
	boolean accepts(long[] values) {
		return true; // casting to hex always works
	}

	@Override
	String valueText(long[] values) {
		BigInteger hex = BigInteger.ZERO;
		for (int i = values.length - 1; i >= 0; i--) {
			hex = hex.shiftLeft(4).or(BigInteger.valueOf(values[i] & 0xf));
		}
		return "0x" + hex.toString(16);
	}
}

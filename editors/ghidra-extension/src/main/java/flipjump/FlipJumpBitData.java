/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.math.BigInteger;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/**
 * A data run read as a binary number: each op is one bit, least-significant first (first address =
 * bit 0). Accepts only all-0/1 data. Example: {@code bit.data} over 16 ops {@code 565}.
 */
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
		return "FlipJump data run read as a binary number (one bit per op, LSB first)";
	}

	@Override
	boolean accepts(long[] values) {
		for (long v : values) {
			if (v > 1) {
				return false;
			}
		}
		return true;
	}

	@Override
	String valueText(long[] values) {
		BigInteger bit = BigInteger.ZERO;
		for (int i = values.length - 1; i >= 0; i--) {
			bit = bit.shiftLeft(1).or(BigInteger.valueOf(values[i] & 1));
		}
		return bit.toString();
	}
}

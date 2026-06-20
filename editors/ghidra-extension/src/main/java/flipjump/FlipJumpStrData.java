/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;

/**
 * A data run read as text: 8 ops = 1 character (one bit per op, least-significant bit first; first 8
 * addresses = first char). Accepts only all-0/1 data whose op count is a multiple of 8. A {@code \0}
 * ends the string. Example: {@code str.data} over 16 ops {@code "Hi"}.
 */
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
		return "FlipJump data run read as text (8 ops per char, LSB-first bits)";
	}

	@Override
	boolean accepts(long[] values) {
		if (values.length == 0 || values.length % 8 != 0) {
			return false;
		}
		for (long v : values) {
			if (v > 1) {
				return false;
			}
		}
		return true;
	}

	@Override
	String valueText(long[] values) {
		StringBuilder sb = new StringBuilder("\"");
		int chars = values.length / 8;
		for (int c = 0; c < chars; c++) {
			int ch = 0;
			for (int b = 0; b < 8; b++) {
				ch |= (int) (values[c * 8 + b] & 1) << b;
			}
			if (ch == 0) {
				break; // NUL terminates
			}
			if (ch >= 0x20 && ch < 0x7f) {
				sb.append((char) ch);
			} else {
				sb.append(String.format("\\x%02x", ch));
			}
		}
		return sb.append('"').toString();
	}
}

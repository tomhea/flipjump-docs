/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.docking.settings.Settings;
import ghidra.program.model.data.BuiltIn;
import ghidra.program.model.data.CategoryPath;
import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;
import ghidra.program.model.data.Dynamic;
import ghidra.program.model.mem.MemBuffer;

/**
 * Base for the three live, editable "data run" types — {@code bit.data}, {@code hex.data},
 * {@code str.data}. A run of consecutive FlipJump data ops is laid down as ONE of these
 * length-specifiable {@link Dynamic} units; the operand shows the run's value, recomputed from the
 * bytes every time, so retyping (bit/hex/str) or resizing the unit updates the value immediately and
 * no stale comment is involved. Each op keeps its own {@code DATA_<bit>} label, so a flip/jump into a
 * run still resolves to the exact op it hit.
 *
 * <p>Manual recasting is gated by {@link #accepts}: {@link #getLength(MemBuffer, int)} returns -1
 * (so Ghidra rejects the type) when the bytes can't be read this way — e.g. {@code bit}/{@code str}
 * only accept all-0/1 data. Each value (k) is {@code jump / dw} of one op.
 */
abstract class FlipJumpDataType extends BuiltIn implements Dynamic {

	FlipJumpDataType(String name, DataTypeManager dtm) {
		super(CategoryPath.ROOT, name, dtm);
	}

	@Override
	public boolean canSpecifyLength() {
		return true;
	}

	@Override
	public DataType getReplacementBaseType() {
		return null;
	}

	@Override
	public int getLength() {
		return -1;
	}

	@Override
	public Object getValue(MemBuffer buf, Settings settings, int length) {
		return null;
	}

	@Override
	public String getMnemonic(Settings settings) {
		return getName();
	}

	@Override
	public boolean isEquivalent(DataType dt) {
		return dt != null && dt.getClass() == getClass();
	}

	@Override
	public int getLength(MemBuffer buf, int maxLength) {
		if (maxLength <= 0) {
			return -1;
		}
		return accepts(readValues(buf, maxLength)) ? maxLength : -1;
	}

	@Override
	public String getRepresentation(MemBuffer buf, Settings settings, int length) {
		return valueText(readValues(buf, length));
	}

	/** Whether this type can represent the given data values (drives manual-recast validity). */
	abstract boolean accepts(long[] values);

	/** The operand text for these values (the live "value in the type"). */
	abstract String valueText(long[] values);

	/** Decode the run's per-op data values k = jump/dw from the bytes. */
	static long[] readValues(MemBuffer buf, int length) {
		int wordBytes = buf.getAddress().getAddressSpace().getPointerSize();
		int opBytes = 2 * wordBytes;
		long dw = (long) wordBytes * 16L; // 2w bits, w = wordBytes*8
		int n = opBytes <= 0 ? 0 : length / opBytes;
		long[] v = new long[n];
		for (int i = 0; i < n; i++) {
			long jump = readWordLE(buf, i * opBytes + wordBytes, wordBytes);
			v[i] = dw == 0 ? 0 : jump / dw;
		}
		return v;
	}

	private static long readWordLE(MemBuffer buf, int offset, int wordBytes) {
		long v = 0;
		for (int b = 0; b < wordBytes; b++) {
			try {
				v |= (long) (buf.getByte(offset + b) & 0xff) << (8 * b);
			} catch (Exception e) {
				break;
			}
		}
		return v;
	}
}

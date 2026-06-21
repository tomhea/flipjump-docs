/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.math.BigInteger;

import ghidra.docking.settings.Settings;
import ghidra.program.model.data.BuiltIn;
import ghidra.program.model.data.CategoryPath;
import ghidra.program.model.data.DataTypeManager;
import ghidra.program.model.lang.ProgramArchitecture;
import ghidra.program.model.mem.MemBuffer;

/**
 * Base for the three one-op "data word" element types — {@code bit.data}, {@code hex.data},
 * {@code str.data}. A run of consecutive FlipJump data ops is laid down as an ARRAY of one of these
 * (so it can be split, retyped per-range, and labelled per-op in the GUI, and references resolve to
 * either {@code [index]} or whatever label you place on an op). Each element is one op
 * ({@code opBytes}) and shows its own value; the run's combined value
 * (bit→decimal / hex→{@code 0x…} / str→{@code "…"}) is shown live by
 * {@link FlipJumpValueFieldFactory}, which reads {@link #combinedValue} from the array's bytes.
 */
abstract class FlipJumpDataType extends BuiltIn {

	FlipJumpDataType(String name, DataTypeManager dtm) {
		super(CategoryPath.ROOT, name, dtm);
	}

	@Override
	public String getMnemonic(Settings settings) {
		return getName();
	}

	@Override
	public int getLength() {
		int ob = opBytes();
		return ob > 0 ? ob : 1;
	}

	@Override
	public Object getValue(MemBuffer buf, Settings settings, int length) {
		return null;
	}

	@Override
	public boolean isEquivalent(ghidra.program.model.data.DataType dt) {
		return dt != null && dt.getClass() == getClass();
	}

	@Override
	public String getRepresentation(MemBuffer buf, Settings settings, int length) {
		// One element = one op; show this op's own value.
		return perOpText(opValue(buf, wordBytes(buf)));
	}

	/** This element's per-op cell text (bit: 0/1; hex: a nibble; str: 0/1). */
	abstract String perOpText(long k);

	/** The whole run's combined value text from its per-op values (shown by the listing field). */
	abstract String combinedValue(long[] values);

	// ---- shared decoding helpers ----

	static int wordBytes(MemBuffer buf) {
		return buf.getAddress().getAddressSpace().getPointerSize();
	}

	/** data value k = jump/dw of the op whose flip word starts at {@code opStart} bytes into buf. */
	static long opValueAt(MemBuffer buf, int opStart, int wordBytes) {
		long dw = (long) wordBytes * 16L; // 2w bits
		long jump = readWordLE(buf, opStart + wordBytes, wordBytes);
		return dw == 0 ? 0 : jump / dw;
	}

	static long opValue(MemBuffer buf, int wordBytes) {
		return opValueAt(buf, 0, wordBytes);
	}

	/** Decode every op value k in a run of {@code length} bytes. */
	static long[] readValues(MemBuffer buf, int length) {
		int wb = wordBytes(buf);
		int opBytes = 2 * wb;
		int n = opBytes <= 0 ? 0 : length / opBytes;
		long[] v = new long[n];
		for (int i = 0; i < n; i++) {
			v[i] = opValueAt(buf, i * opBytes, wb);
		}
		return v;
	}

	static long readWordLE(MemBuffer buf, int offset, int wordBytes) {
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

	// ---- combined-value builders shared by the subclasses ----

	static String bitText(long[] values) {
		BigInteger bit = BigInteger.ZERO;
		for (int i = values.length - 1; i >= 0; i--) {
			bit = bit.shiftLeft(1).or(BigInteger.valueOf(values[i] & 1));
		}
		return bit.toString();
	}

	static String hexText(long[] values) {
		BigInteger hex = BigInteger.ZERO;
		for (int i = values.length - 1; i >= 0; i--) {
			hex = hex.shiftLeft(4).or(BigInteger.valueOf(values[i] & 0xf));
		}
		return "0x" + hex.toString(16);
	}

	static String strText(long[] values) {
		StringBuilder sb = new StringBuilder("\"");
		for (int c = 0; c + 8 <= values.length; c += 8) {
			int ch = 0;
			for (int b = 0; b < 8; b++) {
				ch |= (int) (values[c + b] & 1) << b;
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

	private int opBytes() {
		DataTypeManager dtm = getDataTypeManager();
		if (dtm != null) {
			ProgramArchitecture arch = dtm.getProgramArchitecture();
			if (arch != null && arch.getAddressFactory() != null) {
				int wb = arch.getAddressFactory().getDefaultAddressSpace().getPointerSize();
				if (wb > 0) {
					return 2 * wb;
				}
			}
		}
		return -1;
	}
}

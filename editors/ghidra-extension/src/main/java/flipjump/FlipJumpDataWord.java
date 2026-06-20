/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import ghidra.docking.settings.Settings;
import ghidra.program.model.data.BuiltIn;
import ghidra.program.model.data.CategoryPath;
import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeManager;
import ghidra.program.model.lang.ProgramArchitecture;
import ghidra.program.model.mem.MemBuffer;

/**
 * One FlipJump data word — a single op ({@code opBytes} long), used as the element type of a merged
 * data-run array. The mnemonic is {@code data} so a run renders as {@code data[n]}, and references
 * landing inside the run render as {@code DATA_xxx[opIndex]} (Ghidra's native array offcut markup).
 * The element renders its data value {@code k} (= jump / dw). The aggregate
 * {@code data n, bit=X, hex=Y, str=Z} summary is attached by the analyzer as an EOL comment.
 *
 * <p>It is a {@link BuiltIn} (persisted by class, reconstructed via the no-arg constructor), so it
 * carries no per-run state: its length and value are derived from the owning program / the bytes.
 */
public class FlipJumpDataWord extends BuiltIn {

	public FlipJumpDataWord() {
		this(null);
	}

	public FlipJumpDataWord(DataTypeManager dtm) {
		super(CategoryPath.ROOT, "FjData", dtm);
	}

	@Override
	public DataType clone(DataTypeManager dtm) {
		if (dtm == getDataTypeManager()) {
			return this;
		}
		return new FlipJumpDataWord(dtm);
	}

	@Override
	public String getMnemonic(Settings settings) {
		return "data";
	}

	@Override
	public String getDescription() {
		return "FlipJump data word (one op); array element of a merged data run";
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
	public String getRepresentation(MemBuffer buf, Settings settings, int length) {
		int w = buf.getAddress().getAddressSpace().getPointerSize() * 8;
		int wordBytes = w / 8;
		long dw = 2L * w;
		long jump = readWordLE(buf, wordBytes, wordBytes); // the op's jump word (second word)
		long k = (dw == 0) ? 0 : jump / dw;
		return Long.toString(k);
	}

	@Override
	public boolean isEquivalent(DataType dt) {
		return dt instanceof FlipJumpDataWord;
	}

	/** op size in bytes (dw/8 = 2 * wordBytes) for the owning program, or -1 if unknown. */
	private int opBytes() {
		DataTypeManager dtm = getDataTypeManager();
		if (dtm != null) {
			ProgramArchitecture arch = dtm.getProgramArchitecture();
			if (arch != null && arch.getAddressFactory() != null) {
				int wordBytes = arch.getAddressFactory().getDefaultAddressSpace().getPointerSize();
				if (wordBytes > 0) {
					return 2 * wordBytes;
				}
			}
		}
		return -1;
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

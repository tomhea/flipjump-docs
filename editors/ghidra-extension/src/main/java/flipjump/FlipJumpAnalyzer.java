/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.util.ArrayList;
import java.util.List;

import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.services.AbstractAnalyzer;
import ghidra.app.services.AnalyzerType;
import ghidra.app.util.importer.MessageLog;
import ghidra.program.model.address.Address;
import ghidra.program.model.address.AddressSetView;
import ghidra.program.model.address.AddressSpace;
import ghidra.program.model.data.ArrayDataType;
import ghidra.program.model.data.DataType;
import ghidra.program.model.data.DataTypeConflictHandler;
import ghidra.program.model.data.DataTypeManager;
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.listing.Program;
import ghidra.program.model.mem.Memory;
import ghidra.program.model.mem.MemoryAccessException;
import ghidra.program.model.mem.MemoryBlock;
import ghidra.program.model.symbol.RefType;
import ghidra.program.model.symbol.Reference;
import ghidra.program.model.symbol.ReferenceManager;
import ghidra.program.model.symbol.SourceType;
import ghidra.program.model.symbol.Symbol;
import ghidra.program.model.symbol.SymbolTable;
import ghidra.util.exception.CancelledException;
import ghidra.util.exception.InvalidInputException;
import ghidra.util.task.TaskMonitor;

/**
 * Post-load markup for FlipJump programs. Sweeps the loaded image in {@code dw}-aligned op-pairs
 * and applies the heuristics from the project spec:
 * <ul>
 *   <li>classifies each op as Data, Variable, Input jump, or Instruction (Variable/Input get EOL
 *       comments; the "data &lt;k&gt;" form is rendered by the SLEIGH spec, not commented here);</li>
 *   <li>per instruction, adds a WRITE reference to the flip target byte (the jump reference to the
 *       target's label is produced by the SLEIGH {@code goto JT}, not here);</li>
 *   <li>bookmarks self-loops (jump target == own address);</li>
 *   <li>bookmarks self-modifying ops (a flip target landing inside any identified instruction);</li>
 *   <li>labels the IO region and annotates {@code IO + (x-dw)} operand offsets;</li>
 *   <li>annotates {@code label + dbit + x} flip offsets.</li>
 * </ul>
 * Note: FlipJump addresses are bit-granular while Ghidra references/labels are byte-granular, so
 * the bit-level {@code IO + n} and {@code label + dbit + x} offsets are emitted as EOL comments
 * (the byte-granular WRITE reference is a real Ghidra reference).
 */
public class FlipJumpAnalyzer extends AbstractAnalyzer {

	private static final String NAME = "FlipJump Markup";
	private static final String DESCRIPTION =
			"Classifies FlipJump ops and adds flip/jump references, IO and dbit annotations, "
			+ "self-loop and self-modifying-code bookmarks.";
	private static final String BM_ANALYSIS = "Analysis";
	private static final String BM_WARNING = "Warning";
	private static final String BM_CATEGORY = "FlipJump";

	private enum Kind { DATA, VARIABLE, INPUT, INSTRUCTION }

	/** One decoded op-pair. */
	private static final class Op {
		final long byteAddr;   // byte address of the op (= word*wordBytes)
		final long flip;       // flip operand (bit address)
		final long jump;       // jump operand (bit address)
		Kind kind;
		Op(long byteAddr, long flip, long jump) {
			this.byteAddr = byteAddr;
			this.flip = flip;
			this.jump = jump;
		}
	}

	public FlipJumpAnalyzer() {
		super(NAME, DESCRIPTION, AnalyzerType.BYTE_ANALYZER);
		setDefaultEnablement(true);
		setSupportsOneTimeAnalysis();
	}

	@Override
	public boolean canAnalyze(Program program) {
		return program.getLanguage().getProcessor().toString().equalsIgnoreCase("FlipJump");
	}

	@Override
	public boolean getDefaultEnablement(Program program) {
		return true;
	}

	@Override
	public boolean added(Program program, AddressSetView set, TaskMonitor monitor, MessageLog log)
			throws CancelledException {
		int w = wordSizeOf(program);
		if (w <= 0) {
			return false;
		}
		int wordBytes = w / 8;
		int opBytes = 2 * wordBytes;
		long dw = 2L * w;
		long wordMask = (w == 64) ? -1L : (1L << w) - 1L;
		long dataMask = ~(0xfL * dw) & wordMask; // data jump = k*dw for k in 0..0xf (inclusive)
		int dbit = w + Integer.numberOfTrailingZeros(w) + 1; // w + ceil(log2(2w))

		Memory mem = program.getMemory();
		AddressSpace ram = program.getAddressFactory().getDefaultAddressSpace();

		// --- Pass 1: decode every dw-aligned op-pair in initialized memory and classify it. ---
		List<Op> ops = new ArrayList<>();
		for (MemoryBlock block : mem.getBlocks()) {
			if (!block.isInitialized()) {
				continue;
			}
			long start = block.getStart().getOffset();
			long end = block.getEnd().getOffset(); // inclusive
			long p = ((start + opBytes - 1) / opBytes) * opBytes; // align up to an op boundary
			long prevFlip = -1;
			for (; p + opBytes - 1 <= end; p += opBytes) {
				monitor.checkCancelled();
				long flip, jump;
				try {
					flip = readWord(mem, ram.getAddress(p), wordBytes);
					jump = readWord(mem, ram.getAddress(p + wordBytes), wordBytes);
				} catch (MemoryAccessException e) {
					prevFlip = -1;
					continue;
				}
				Op op = new Op(p, flip, jump);
				op.kind = classify(flip, jump, prevFlip, w, dw, dataMask, p * 8L);
				ops.add(op);
				prevFlip = flip;
			}
		}

		// --- Pass 2: markup. Collect instruction extents first (needed for the SMC check). ---
		List<long[]> insnExtents = new ArrayList<>(); // {startByte, endByteExclusive}
		for (Op op : ops) {
			if (op.kind == Kind.INSTRUCTION) {
				insnExtents.add(new long[] { op.byteAddr, op.byteAddr + opBytes });
			}
		}

		Listing listing = program.getListing();
		ReferenceManager refs = program.getReferenceManager();
		SymbolTable symbols = program.getSymbolTable();
		ensureIoLabel(symbols, ram, dw);

		// Every FlipJump op is disassembled as an instruction (so the whole image reads in dw-bit
		// op cells and the instruction count equals the op count). Classification only drives the
		// per-kind markup below.
		for (Op op : ops) {
			monitor.checkCancelled();
			Address at = ram.getAddress(op.byteAddr);
			if (listing.getInstructionAt(at) == null) {
				try {
					listing.clearCodeUnits(at, at.add(opBytes - 1), false);
				} catch (Exception e) {
					// ignore
				}
				new DisassembleCommand(at, null, false).applyTo(program, monitor);
			}
			// Label every op with its BIT-address (op.byteAddr*8), prefixed by kind, so the listing
			// uses these instead of Ghidra's byte-address LAB_ labels. E.g. byte 0x880 -> OP_4400.
			String bitHex = String.format("%x", op.byteAddr * 8L);
			switch (op.kind) {
				case DATA:
					// Display "data <k>" comes from the SLEIGH spec; no EOL comment. Label real data
					// only (at/above the 32*dw region); the IO cell is left to ensureIoLabel.
					if (op.byteAddr * 8L >= 32L * dw) {
						createLabel(symbols, at, "DATA_" + bitHex);
					}
					break;
				case VARIABLE:
					createLabel(symbols, at, "VAR_" + bitHex);
					setComment(listing, at, "FlipJump: variable");
					break;
				case INPUT:
					createLabel(symbols, at, "IN_" + bitHex);
					setComment(listing, at, "FlipJump: input jump");
					break;
				case INSTRUCTION:
					createLabel(symbols, at, "OP_" + bitHex);
					markupInstruction(program, listing, refs, symbols, ram, op, opBytes, w, dw, dbit,
							insnExtents, monitor);
					break;
			}
			// A flip is a WRITE — for EVERY op that flips a real bit (incl. IO/variable/input ops),
			// not just instructions — so the flipped variable shows a "W" xref, never a bare "*".
			markupFlipRef(refs, ram, at, op, dw);
		}

		// --- Pass 3: merge maximal runs of >=2 consecutive data ops into one "data n, ..." unit. ---
		mergeDataRuns(program, listing, symbols, ram, ops, opBytes, dw);
		return true;
	}

	// ------------------------------------------------------------- data-run merge

	/**
	 * Collapse each maximal run of >= 2 adjacent {@link Kind#DATA} ops (each at/above 32*dw) into a
	 * single array of {@link FlipJumpDataWord} elements, so a flip/jump landing inside the run renders
	 * as {@code DATA_xxx[opIndex]}; the {@code data n, bit=X, hex=Y, str=Z} summary is attached as an
	 * EOL comment on the run.
	 */
	private void mergeDataRuns(Program program, Listing listing, SymbolTable symbols, AddressSpace ram,
			List<Op> ops, int opBytes, long dw) {
		DataTypeManager dtm = program.getDataTypeManager();
		int i = 0;
		while (i < ops.size()) {
			if (!isMergeableData(ops.get(i), dw)) {
				i++;
				continue;
			}
			// Extend the run over adjacent mergeable data ops.
			int j = i;
			while (j + 1 < ops.size() && isMergeableData(ops.get(j + 1), dw)
					&& ops.get(j + 1).byteAddr == ops.get(j).byteAddr + opBytes) {
				j++;
			}
			int n = j - i + 1;
			if (n >= 2) {
				long[] values = new long[n];
				for (int t = 0; t < n; t++) {
					values[t] = ops.get(i + t).jump / dw; // data value k (jump = k*dw)
				}
				applyDataRun(program, listing, symbols, ram, dtm, ops.get(i).byteAddr, opBytes, values);
			}
			i = j + 1;
		}
	}

	private static boolean isMergeableData(Op op, long dw) {
		return op.kind == Kind.DATA && op.byteAddr * 8L >= 32L * dw;
	}

	private void applyDataRun(Program program, Listing listing, SymbolTable symbols, AddressSpace ram,
			DataTypeManager dtm, long startByte, int opBytes, long[] values) {
		int n = values.length;
		Address start = ram.getAddress(startByte);
		int lengthBytes = n * opBytes;

		// Drop the interior auto DATA_ labels (keep the run start's) so an unlabelled op shows
		// DATA_<run>[opIndex]; a label the user places on an op overrides that with their label.
		for (int t = 1; t < n; t++) {
			Address interior = ram.getAddress(startByte + (long) t * opBytes);
			Symbol prim = symbols.getPrimarySymbol(interior);
			if (prim != null && prim.getName().startsWith("DATA_") && !prim.isPinned()) {
				prim.delete();
			}
		}
		try {
			// An ARRAY of one-op bit/hex/str elements (auto-classified): split/retype/label it in the
			// GUI. The combined value goes in the EOL comment (a built-in field that renders cleanly on
			// the data line, unlike a custom field which floats above an array's header).
			FlipJumpDataBase elem = pickElementType(dtm, values);
			String value = "= " + elem.combinedValue(values);
			DataType resolved = dtm.resolve(elem, DataTypeConflictHandler.DEFAULT_HANDLER);
			ArrayDataType arr = new ArrayDataType(resolved, n, opBytes);
			listing.clearCodeUnits(start, start.add(lengthBytes - 1), false);
			listing.createData(start, arr);
			setComment(listing, start, value);
		} catch (Exception e) {
			program.getBookmarkManager().setBookmark(start, BM_WARNING, BM_CATEGORY,
					"data-run merge failed: " + e.getMessage());
		}
	}

	/** Auto-classify a run: str (printable, all-0/1, multiple of 8) > bit (all-0/1) > hex. */
	private static FlipJumpDataBase pickElementType(DataTypeManager dtm, long[] values) {
		boolean allBits = true;
		for (long v : values) {
			if (v > 1) {
				allBits = false;
				break;
			}
		}
		if (allBits && values.length % 8 == 0 && isPrintableString(values)) {
			return new FlipJumpStrDataType(dtm);
		}
		if (allBits) {
			return new FlipJumpBitDataType(dtm);
		}
		return new FlipJumpHexDataType(dtm);
	}

	/** True if the all-0/1 run decodes to at least one printable char and no unprintable (non-NUL) one. */
	private static boolean isPrintableString(long[] values) {
		boolean anyPrintable = false;
		for (int c = 0; c < values.length / 8; c++) {
			int ch = 0;
			for (int b = 0; b < 8; b++) {
				ch |= (int) (values[c * 8 + b] & 1) << b;
			}
			if (ch == 0) {
				continue; // NUL allowed (terminator / padding)
			}
			if (ch < 0x20 || ch >= 0x7f) {
				return false;
			}
			anyPrintable = true;
		}
		return anyPrintable;
	}

	// ------------------------------------------------------------- classification

	private static Kind classify(long flip, long jump, long prevFlip, int w, long dw, long dataMask,
			long opBitAddr) {
		// The IO cell (bit dw) is always data.
		if (opBitAddr == dw) {
			return Kind.DATA;
		}
		// Low region (< 32*dw) is all ops, regardless of token pattern (besides IO above).
		if (opBitAddr < 32L * dw) {
			return Kind.INSTRUCTION;
		}
		// Data: flip == 0 and jump is k*dw for k in 0..0xf (its bits stay within the 0xf*dw field).
		if (flip == 0 && (jump & dataMask) == 0) {
			return Kind.DATA;
		}
		// Variable / Input: a jump straight to dw.
		if (jump == dw) {
			if (prevFlip >= 0 && prevFlip >= 3L * w && prevFlip < 4L * w) {
				return Kind.INPUT;
			}
			return Kind.VARIABLE;
		}
		return Kind.INSTRUCTION;
	}

	// --------------------------------------------------------------- instruction markup

	/**
	 * A flip writes the flipped bit's word, so give the flip operand (op 0) a single primary WRITE
	 * reference to that word's base op — for every op that flips a real bit, including IO / variable /
	 * input ops, not just instructions. Replaces the SLEIGH export's DATA ("*") ref and the
	 * read-modify-write pcode's READ/READ_WRITE refs so the variable shows a clean "W" xref.
	 */
	private static void markupFlipRef(ReferenceManager refs, AddressSpace ram, Address at, Op op,
			long dw) {
		if (op.flip == 0 || op.flip == dw || op.flip == dw + 1) {
			return; // no flip operand (or the IO output bits, shown as ";" / "IO" / "IO+1")
		}
		for (Reference r : refs.getReferencesFrom(at, 0)) {
			RefType t = r.getReferenceType();
			if (t == RefType.READ || t == RefType.READ_WRITE || t == RefType.DATA) {
				refs.delete(r);
			}
		}
		long base = (op.flip / dw) * dw;
		Reference wref = refs.addMemoryReference(at, ram.getAddress(base >> 3), RefType.WRITE,
				SourceType.ANALYSIS, 0);
		refs.setPrimary(wref, true);
		// Drop any READ_WRITE the flipbit pcode left on another operand (sub-byte noise).
		for (Reference r : refs.getReferencesFrom(at)) {
			if (r.getReferenceType() == RefType.READ_WRITE) {
				refs.delete(r);
			}
		}
	}

	private void markupInstruction(Program program, Listing listing, ReferenceManager refs,
			SymbolTable symbols, AddressSpace ram, Op op, int opBytes, int w, long dw, int dbit,
			List<long[]> insnExtents, TaskMonitor monitor) {
		Address at = ram.getAddress(op.byteAddr);

		// Make sure it is disassembled so the references attach to the FJ operands.
		if (listing.getInstructionAt(at) == null) {
			DisassembleCommand cmd = new DisassembleCommand(at, null, false);
			cmd.applyTo(program, monitor);
		}

		long flipByte = op.flip >> 3;
		long jumpByte = op.jump >> 3;

		// (The flip WRITE reference is set for every op by markupFlipRef in the main pass.)

		// Self-loop: jump target byte == this op's byte address. Display "self-loop" comes from the
		// SLEIGH spec (loader-set selfloop context); here we just bookmark it.
		if (jumpByte == op.byteAddr) {
			program.getBookmarkManager().setBookmark(at, BM_ANALYSIS, BM_CATEGORY, "self-loop");
		}

		// Self-modifying op: a flip target landing inside any identified instruction's bytes.
		for (long[] ext : insnExtents) {
			if (flipByte >= ext[0] && flipByte < ext[1]) {
				program.getBookmarkManager().setBookmark(ram.getAddress(flipByte), BM_WARNING,
						BM_CATEGORY, "self-modified op (flip from " + at + ")");
				break;
			}
		}

		// IO operand annotation for the jump side. (Flip-to-IO is shown directly in the opcode as
		// IO / IO+1 by the SLEIGH spec, so it needs no comment.)
		annotateIo(listing, at, "jump", op.jump, dw);
	}

	private void annotateIo(Listing listing, Address at, String which, long value, long dw) {
		if (value >= dw && value < 2 * dw) {
			appendComment(listing, at, which + " -> IO + " + (value - dw));
		}
	}

	private void ensureIoLabel(SymbolTable symbols, AddressSpace ram, long dw) {
		Address ioStart = ram.getAddress(dw >> 3); // byte address of bit-address dw
		// Ensure the IO cell is named "IO". A plain "create only if unlabeled" check is not enough:
		// when an op sits at the IO address and is itself a jump target, the SLEIGH `goto JT` causes
		// Ghidra's reference analysis to auto-create a default LAB_ symbol there before this analyzer
		// runs, which would otherwise suppress the IO label. So add "IO" unless it already exists,
		// and make it primary so the cell reads as "IO".
		for (Symbol s : symbols.getSymbols(ioStart)) {
			if ("IO".equals(s.getName())) {
				return;
			}
		}
		try {
			Symbol io = symbols.createLabel(ioStart, "IO", SourceType.ANALYSIS);
			if (io != null) {
				io.setPrimary();
			}
		} catch (InvalidInputException e) {
			// ignore — a bad/duplicate name is not fatal to analysis
		}
	}

	// ------------------------------------------------------------------- helpers

	private static int wordSizeOf(Program program) {
		// language id looks like "flipjump:LE:<w>:default"
		String[] parts = program.getLanguageID().getIdAsString().split(":");
		try {
			return Integer.parseInt(parts[2]);
		} catch (RuntimeException e) {
			return -1;
		}
	}

	private static long readWord(Memory mem, Address a, int wordBytes) throws MemoryAccessException {
		switch (wordBytes) {
			case 1:
				return mem.getByte(a) & 0xFFL;
			case 2:
				return mem.getShort(a, false) & 0xFFFFL;
			case 4:
				return mem.getInt(a, false) & 0xFFFFFFFFL;
			default:
				return mem.getLong(a, false);
		}
	}

	private static void createLabel(SymbolTable symbols, Address at, String name) {
		try {
			symbols.createLabel(at, name, SourceType.ANALYSIS);
		} catch (InvalidInputException e) {
			// ignore — a bad/duplicate name is not fatal to analysis
		}
	}

	@SuppressWarnings("deprecation")
	private static void setComment(Listing listing, Address at, String text) {
		listing.setComment(at, CodeUnit.EOL_COMMENT, text);
	}

	@SuppressWarnings("deprecation")
	private static void appendComment(Listing listing, Address at, String text) {
		String existing = listing.getComment(CodeUnit.EOL_COMMENT, at);
		listing.setComment(at, CodeUnit.EOL_COMMENT, existing == null ? text : existing + "; " + text);
	}
}

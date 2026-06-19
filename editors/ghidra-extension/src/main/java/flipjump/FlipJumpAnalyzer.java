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
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Listing;
import ghidra.program.model.listing.Program;
import ghidra.program.model.mem.Memory;
import ghidra.program.model.mem.MemoryAccessException;
import ghidra.program.model.mem.MemoryBlock;
import ghidra.program.model.symbol.Equate;
import ghidra.program.model.symbol.EquateTable;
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
 *   <li>classifies each op as Data, Variable, Input jump, or Instruction (EOL comments);</li>
 *   <li>per instruction, adds a WRITE reference to the flip target byte and a COMPUTED_JUMP
 *       reference to the jump target byte;</li>
 *   <li>bookmarks self-loops (jump target == own address);</li>
 *   <li>bookmarks self-modifying ops (a flip target landing inside any identified instruction);</li>
 *   <li>labels the IO region and annotates {@code IO + (x-dw)} operand offsets;</li>
 *   <li>annotates {@code label + dbit + x} flip offsets.</li>
 * </ul>
 * Note: FlipJump addresses are bit-granular while Ghidra references/labels are byte-granular, so
 * the bit-level {@code IO + n} and {@code label + dbit + x} offsets are emitted as EOL comments
 * (the byte-granular WRITE/COMPUTED_JUMP references are real Ghidra references).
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
				op.kind = classify(flip, jump, prevFlip, w, dw, dataMask);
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
			switch (op.kind) {
				case DATA:
					setComment(listing, at, "FlipJump: data");
					// Label real data (above the 16*dw reserved/low region). The suffix is the
					// BYTE address (the same address Ghidra uses for LAB_/the address column), so
					// data_<addr> and LAB_<addr> name the same location.
					if (op.byteAddr * 8L > 16L * dw) {
						createLabel(symbols, at, "data_" + at.toString());
					}
					break;
				case VARIABLE:
					createLabel(symbols, at, "var_" + at.toString());
					setComment(listing, at, "FlipJump: variable");
					break;
				case INPUT:
					setComment(listing, at, "FlipJump: input jump");
					break;
				case INSTRUCTION:
					markupInstruction(program, listing, refs, symbols, ram, op, opBytes, w, dw, dbit,
							insnExtents, monitor);
					break;
			}
		}
		return true;
	}

	// ------------------------------------------------------------- classification

	private static Kind classify(long flip, long jump, long prevFlip, int w, long dw, long dataMask) {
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
		Address flipTarget = ram.getAddress(flipByte);
		Address jumpTarget = ram.getAddress(jumpByte);

		// WRITE reference to the flipped byte (flip is operand 0), kept NON-primary so it appears in
		// the xref list without driving the operand display — the bit-granular "label + offset"
		// equate (added below) renders instead of Ghidra's byte-granular "offset label+N".
		Reference wref = refs.addMemoryReference(at, flipTarget, RefType.WRITE, SourceType.ANALYSIS, 0);
		refs.setPrimary(wref, false);
		// COMPUTED_JUMP to the jump target (operand 1), omitted on fall-through to the next op.
		if (jumpByte != op.byteAddr + opBytes) {
			refs.addMemoryReference(at, jumpTarget, RefType.COMPUTED_JUMP, SourceType.ANALYSIS, 1);
		}

		// Self-loop: jump target byte == this op's byte address.
		if (jumpByte == op.byteAddr) {
			program.getBookmarkManager().setBookmark(at, BM_ANALYSIS, BM_CATEGORY, "self-loop");
			appendComment(listing, at, "self-loop");
		}

		// Self-modifying op: a flip target landing inside any identified instruction's bytes.
		for (long[] ext : insnExtents) {
			if (flipByte >= ext[0] && flipByte < ext[1]) {
				program.getBookmarkManager().setBookmark(flipTarget, BM_WARNING, BM_CATEGORY,
						"self-modified op (flip from " + at + ")");
				break;
			}
		}

		// IO operand annotation for the jump side. (Flip-to-IO is shown directly in the opcode as
		// IO / IO+1 by the SLEIGH spec, so it needs no comment.)
		annotateIo(listing, at, "jump", op.jump, dw);

		// Flip operand shown as "label + offset" (or "label + dbit + x") via an equate.
		annotateFlipEquate(program, symbols, ram, at, op.flip, dw, dbit);
	}

	private void annotateIo(Listing listing, Address at, String which, long value, long dw) {
		if (value >= dw && value < 2 * dw) {
			appendComment(listing, at, which + " -> IO + " + (value - dw));
		}
	}

	/** Show the flip operand as "label + offset" (offset &lt; dw, in bits), special-casing the
	 *  variable-access pattern as "label + dbit + x". Implemented with an equate keyed on the flip
	 *  bit-value (which uniquely identifies the target), since Ghidra references are byte-granular
	 *  and cannot express a sub-byte offset. Skips the values the SLEIGH spec already renders
	 *  specially (0, the two IO bits). */
	private void annotateFlipEquate(Program program, SymbolTable symbols, AddressSpace ram,
			Address at, long flip, long dw, int dbit) {
		if (flip == 0 || flip == dw || flip == dw + 1) {
			return;
		}
		long base = (flip / dw) * dw;          // dw-aligned start of the target's op/variable
		long offset = flip - base;             // 0 <= offset < dw  (bits)
		Symbol sym = symbols.getPrimarySymbol(ram.getAddress(base >> 3));
		if (sym == null) {
			return;
		}
		String text = (offset >= dbit && offset < dbit + 8)
				? sym.getName() + " + dbit + " + (offset - dbit)
				: sym.getName() + " + " + offset;
		try {
			EquateTable et = program.getEquateTable();
			Equate eq = et.getEquate(text);
			if (eq == null) {
				eq = et.createEquate(text, flip);
			}
			eq.addReference(at, 0); // flip is operand 0
		} catch (Exception e) {
			// ignore — markup is best-effort and must not abort analysis
		}
	}

	private void ensureIoLabel(SymbolTable symbols, AddressSpace ram, long dw) {
		Address ioStart = ram.getAddress(dw >> 3); // byte address of bit-address dw
		if (symbols.getPrimarySymbol(ioStart) == null) {
			createLabel(symbols, ioStart, "IO");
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

/* FlipJump Ghidra extension — see README.md. */
package flipjump;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.util.MemoryBlockUtils;
import ghidra.app.util.bin.ByteProvider;
import ghidra.app.util.opinion.AbstractProgramWrapperLoader;
import ghidra.app.util.opinion.Loader;
import ghidra.app.util.opinion.LoadSpec;
import ghidra.program.model.address.Address;
import ghidra.program.model.address.AddressOverflowException;
import ghidra.program.model.address.AddressSet;
import ghidra.program.model.address.AddressSpace;
import ghidra.program.model.lang.LanguageCompilerSpecPair;
import ghidra.program.model.lang.Register;
import ghidra.program.model.listing.ContextChangeException;
import ghidra.program.model.listing.Program;
import ghidra.program.model.listing.ProgramContext;
import ghidra.util.exception.CancelledException;

/**
 * Loader for FlipJump Memory ({@code .fjm}) files. Parsing lives in the Ghidra-free {@link FjmFile};
 * this class is the thin Ghidra adapter: it selects the {@code flipjump:LE:<w>:default} language
 * from the header's word size and maps each segment's word-addressable data into byte-addressable
 * Ghidra memory blocks (an initialized block for the data words, a separate uninitialized block for
 * the zero-fill tail so that huge tails are not materialised).
 */
public class FlipJumpLoader extends AbstractProgramWrapperLoader {

	private static final String LOADER_NAME = "FlipJump Memory (.fjm)";

	/** A segment's zero-fill reserve is analyzed (mapped initialized + disassembled) only when it
	 *  is at most this many ops; larger reserves are left uninitialized and unanalyzed. */
	private static final long RESERVE_OP_LIMIT = 1000;

	@Override
	public String getName() {
		return LOADER_NAME;
	}

	@Override
	public Collection<LoadSpec> findSupportedLoadSpecs(ByteProvider provider) throws IOException {
		List<LoadSpec> loadSpecs = new ArrayList<>();
		if (provider.length() < 4) {
			return loadSpecs;
		}
		byte[] head = provider.readBytes(0, 4);
		int magic = (head[0] & 0xFF) | ((head[1] & 0xFF) << 8);
		int wordSize = (head[2] & 0xFF) | ((head[3] & 0xFF) << 8);
		if (magic != FjmFile.FJ_MAGIC) {
			return loadSpecs;
		}
		if (wordSize != 8 && wordSize != 16 && wordSize != 32 && wordSize != 64) {
			return loadSpecs;
		}
		LanguageCompilerSpecPair pair =
				new LanguageCompilerSpecPair("flipjump:LE:" + wordSize + ":default", "default");
		loadSpecs.add(new LoadSpec(this, 0, pair, true));
		return loadSpecs;
	}

	@Override
	protected void load(Program program, Loader.ImporterSettings settings)
			throws CancelledException, IOException {
		ByteProvider provider = settings.provider();
		FjmFile fjm;
		try {
			fjm = FjmFile.parse(provider.readBytes(0, provider.length()));
		} catch (FjmException e) {
			throw new IOException("Not a valid .fjm file: " + e.getMessage(), e);
		}

		int wordBytes = fjm.getWordBytes();
		int opBytes = 2 * wordBytes;
		AddressSpace ram = program.getAddressFactory().getDefaultAddressSpace();
		ProgramContext programContext = program.getProgramContext();
		Register jnext = programContext.getRegister("jnext");
		Register selfloop = programContext.getRegister("selfloop");
		Register datactx = programContext.getRegister("datactx");

		// Op-aligned addresses to disassemble at load time (so the import summary's instruction
		// count is correct and every op is analyzed). Excludes big reserves (see below).
		AddressSet toDisassemble = new AddressSet();

		int index = 0;
		for (FjmFile.Segment seg : fjm.getSegments()) {
			String base = "seg" + index++;
			long startByte = seg.segmentStart * wordBytes;

			// Initialized block for the data words.
			if (seg.dataLength > 0) {
				byte[] data = fjm.dataBytes(seg);
				Address start = ram.getAddress(startByte);
				try {
					MemoryBlockUtils.createInitializedBlock(program, false, base, start,
							new ByteArrayInputStream(data), data.length,
							"FlipJump segment data", LOADER_NAME,
							true, true, true, settings.log(), settings.monitor());
				} catch (AddressOverflowException e) {
					throw new IOException("segment " + base + " does not fit in the address space", e);
				}
			}

			// Reserve = the zero-fill tail (segment_length - data_length words). A small reserve is
			// mapped as initialized zeros so it can be analyzed as ops too; a big reserve (> 1000
			// ops) is left uninitialized and is not analyzed.
			long reserveWords = seg.segmentLength - seg.dataLength;
			long reserveOps = reserveWords / 2;
			boolean reserveInitialized = reserveWords > 0 && reserveOps <= RESERVE_OP_LIMIT;
			if (reserveWords > 0) {
				long tailStartByte = startByte + seg.dataLength * wordBytes;
				Address tailStart = ram.getAddress(tailStartByte);
				if (reserveInitialized) {
					MemoryBlockUtils.createInitializedBlock(program, false, base + "_reserve",
							tailStart, reserveWords * wordBytes, "FlipJump zero-fill reserve",
							LOADER_NAME, true, true, true, settings.log());
				} else {
					MemoryBlockUtils.createUninitializedBlock(program, false, base + "_reserve",
							tailStart, reserveWords * wordBytes, "FlipJump zero-fill reserve (large)",
							LOADER_NAME, true, true, true, settings.log());
				}
			}

			// The initialized words of this segment (data + small reserve) are all ops to disassemble.
			long initWords = seg.dataLength + (reserveInitialized ? reserveWords : 0);
			for (long w = 0; w + 1 < initWords; w += 2) {
				toDisassemble.add(ram.getAddress(startByte + (w / 2) * opBytes));
			}

			// Per op, set a context bit so the SLEIGH spec can render it specially:
			//   datactx=1   for a true data word (flip 0, jump = k*dw, k <= 0xf) AT/ABOVE 32*dw, so
			//               the "data <k>" constructor wins; below 32*dw the bit stays clear and the
			//               low region renders as ordinary ops (see design doc).
			//   selfloop=1  when the jump targets this op itself ("self-loop"),
			//   jnext=1     when the jump targets the immediately-following op ("flip ;").
			long dw = 2L * fjm.getWordSize();
			for (int k = 0; k + 1 < seg.dataWords.length; k += 2) {
				long flip = seg.dataWords[k];
				long jump = seg.dataWords[k + 1];
				long opByte = (seg.segmentStart + k) * wordBytes;
				boolean isData = flip == 0 && (jump % dw) == 0 && (jump / dw) <= 0xf;
				if (isData) {
					if (datactx != null && opByte * 8L >= 32L * dw) {
						setContext(programContext, datactx, ram.getAddress(opByte), settings);
					}
					continue;
				}
				long jumpByte = jump >>> 3;
				Register ctxBit = (jumpByte == opByte) ? selfloop
						: (jumpByte == opByte + opBytes) ? jnext : null;
				if (ctxBit != null) {
					setContext(programContext, ctxBit, ram.getAddress(opByte), settings);
				}
			}
		}

		// Disassemble every op now (after the jnext context is set), so the import summary reflects
		// the op count and the analyzer only has to apply markup.
		if (!toDisassemble.isEmpty()) {
			DisassembleCommand cmd = new DisassembleCommand(toDisassemble, toDisassemble, false);
			cmd.applyTo(program, settings.monitor());
		}
		// Execution starts at bit-address 0 (byte 0); the entry symbol is declared in the pspec.
	}

	/** Set a one-op-wide context register value of 1, logging (not throwing) on failure. */
	private static void setContext(ProgramContext ctx, Register reg, Address opAddr,
			Loader.ImporterSettings settings) {
		try {
			ctx.setValue(reg, opAddr, opAddr, BigInteger.ONE);
		} catch (ContextChangeException e) {
			settings.log().appendException(e);
		}
	}
}

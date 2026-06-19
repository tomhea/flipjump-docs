/* Headless display check for the FlipJump SLEIGH module. Run via analyzeHeadless -postScript.
 *
 * Disassembles every dw-aligned op slot in the first block and prints each instruction's display
 * text, so the disassembly format (f;j, IO/IO+1, missing flip, omitted jump) can be inspected.
 * Output lines are prefixed "FJCHK "; ends with "FJCHK PASS" if the entry disassembles. */
import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.address.AddressSet;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.mem.MemoryBlock;

public class FjmHeadlessCheck extends GhidraScript {

	@Override
	public void run() throws Exception {
		println("FJCHK LANG=" + currentProgram.getLanguageID());
		int w = Integer.parseInt(currentProgram.getLanguageID().getIdAsString().split(":")[2]);
		int opBytes = w / 4; // 2w bits

		MemoryBlock block = currentProgram.getMemory().getBlocks()[0];
		long start = block.getStart().getOffset();
		long end = block.getEnd().getOffset();

		// Disassemble each op slot explicitly (flow alone won't reach self-looping ops).
		AddressSet set = new AddressSet();
		for (long p = start; p + opBytes - 1 <= end; p += opBytes) {
			set.add(currentProgram.getAddressFactory().getDefaultAddressSpace().getAddress(p));
		}
		new DisassembleCommand(set, set, false).applyTo(currentProgram, monitor);

		for (long p = start; p + opBytes - 1 <= end; p += opBytes) {
			Address a = currentProgram.getAddressFactory().getDefaultAddressSpace().getAddress(p);
			Instruction ins = getInstructionAt(a);
			if (ins != null) {
				println("FJCHK INSN @" + a + " : \"" + ins.toString() + "\""
						+ "  mnem=\"" + ins.getMnemonicString() + "\" nops=" + ins.getNumOperands());
			}
		}

		Address entry = currentProgram.getAddressFactory().getDefaultAddressSpace().getAddress(start);
		if (getInstructionAt(entry) == null) {
			println("FJCHK FAIL no-instruction-at-entry");
			return;
		}
		println("FJCHK PASS (w=" + w + ")");
	}
}

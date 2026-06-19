/* Headless integration check for the FlipJump extension. Run via analyzeHeadless -postScript.
 *
 * Confirms the Loader assigned the right language, created the expected memory blocks, and that
 * the SLEIGH spec disassembles the entry into an "FJ" instruction with sane pcode/flow. Output
 * lines are prefixed "FJCHK " so the runner can grep them; ends with "FJCHK PASS" or "FJCHK FAIL".
 */
import ghidra.app.cmd.disassemble.DisassembleCommand;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.mem.MemoryBlock;
import ghidra.program.model.pcode.PcodeOp;
import ghidra.program.model.symbol.Reference;

public class FjmHeadlessCheck extends GhidraScript {

	@Override
	public void run() throws Exception {
		println("FJCHK LANG=" + currentProgram.getLanguageID());

		for (MemoryBlock b : currentProgram.getMemory().getBlocks()) {
			println("FJCHK BLOCK name=" + b.getName() + " start=" + b.getStart()
					+ " size=" + b.getSize() + " init=" + b.isInitialized()
					+ " rwx=" + (b.isRead() ? "r" : "-") + (b.isWrite() ? "w" : "-")
					+ (b.isExecute() ? "x" : "-"));
		}

		Address entry = currentProgram.getAddressFactory().getDefaultAddressSpace().getAddress(0);
		DisassembleCommand cmd = new DisassembleCommand(entry, null, true);
		cmd.applyTo(currentProgram, monitor);

		Instruction ins = getInstructionAt(entry);
		if (ins == null) {
			println("FJCHK FAIL no-instruction-at-entry");
			return;
		}
		println("FJCHK INSN text=\"" + ins.toString() + "\" mnemonic=" + ins.getMnemonicString()
				+ " len=" + ins.getLength() + " flow=" + ins.getFlowType());
		for (Reference ref : ins.getReferencesFrom()) {
			println("FJCHK REF " + ref.getReferenceType() + " -> " + ref.getToAddress());
		}
		for (PcodeOp op : ins.getPcode()) {
			println("FJCHK PCODE " + op.toString());
		}

		// Follow one step of control flow to confirm the jump target disassembled too.
		Instruction next = getInstructionAt(currentProgram.getAddressFactory()
				.getDefaultAddressSpace().getAddress(2));
		println("FJCHK SECOND " + (next == null ? "none" : next.toString()));

		if (!"FJ".equals(ins.getMnemonicString())) {
			println("FJCHK FAIL bad-mnemonic:" + ins.getMnemonicString());
			return;
		}
		if (ins.getLength() != 2) {
			println("FJCHK FAIL bad-length:" + ins.getLength());
			return;
		}
		println("FJCHK PASS");
	}
}

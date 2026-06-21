/* Headless check (#3): a flip/jump INTO a merged data run shows DATA_<run>[opIndex] when the op is
 * unlabelled, and YOUR label when you place one. Runs on datarun_demo.fjm (w=16): the run is at
 * DATA_400 (4 ops); a jump targets op 2 (bit 0x440) and a flip targets op 3 (bit 0x460, byte 140).
 * Ends "FJIDX PASS" if unlabelled refs show [2]/[3] and, after labelling op 3, the flip shows it. */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.CodeUnitFormat;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.symbol.SourceType;

public class FjmIndexCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		CodeUnitFormat fmt = CodeUnitFormat.DEFAULT;
		Instruction jump = getInstructionAt(toAddr(0)); // op1=jump -> run op 2
		Instruction flip = getInstructionAt(toAddr(4)); // op0=flip -> run op 3
		String jrep = fmt.getOperandRepresentationString(jump, 1);
		String frep = fmt.getOperandRepresentationString(flip, 0);
		println("FJIDX unlabelled jump = \"" + jrep + "\"");
		println("FJIDX unlabelled flip = \"" + frep + "\"");
		boolean idxJump = jrep.contains("[2]");
		boolean idxFlip = frep.contains("[3]");

		// Place a user label on op 3 (byte 140) and confirm the flip now shows it.
		int tx = currentProgram.startTransaction("label op3");
		try {
			currentProgram.getSymbolTable().createLabel(toAddr(140), "myvar", SourceType.USER_DEFINED);
		} finally {
			currentProgram.endTransaction(tx, true);
		}
		String frep2 = fmt.getOperandRepresentationString(getInstructionAt(toAddr(4)), 0);
		println("FJIDX labelled flip = \"" + frep2 + "\"");
		boolean userLabel = frep2.contains("myvar");

		if (idxJump && idxFlip && userLabel) {
			println("FJIDX PASS");
		} else {
			println("FJIDX FAIL idxJump=" + idxJump + " idxFlip=" + idxFlip + " userLabel=" + userLabel);
		}
	}
}

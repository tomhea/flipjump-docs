/* Headless check (#3/#4): every op in a merged run keeps its own DATA_<bit> label, so a flip/jump
 * into the run resolves to the exact op it hit (and the names survive split/retype), and renaming an
 * op's label shows the new name at the reference. Runs on datarun_demo.fjm (w=16): the run is at
 * DATA_400 (4 ops); a jump targets op 2 (bit 0x440) and a flip targets op 3 (bit 0x460, byte 140).
 * Ends "FJIDX PASS" if the refs show DATA_440 / DATA_460 and, after renaming op 3, the flip shows it. */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.CodeUnitFormat;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.symbol.SourceType;
import ghidra.program.model.symbol.Symbol;

public class FjmIndexCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		CodeUnitFormat fmt = CodeUnitFormat.DEFAULT;
		Instruction jump = getInstructionAt(toAddr(0)); // op1=jump -> run op 2 (DATA_440)
		Instruction flip = getInstructionAt(toAddr(4)); // op0=flip -> run op 3 (DATA_460)
		String jrep = fmt.getOperandRepresentationString(jump, 1);
		String frep = fmt.getOperandRepresentationString(flip, 0);
		println("FJIDX jump = \"" + jrep + "\"");
		println("FJIDX flip = \"" + frep + "\"");
		boolean opJump = jrep.contains("DATA_440");
		boolean opFlip = frep.contains("DATA_460");

		// Rename op 3's label and confirm the flip now shows the new name.
		Symbol s = currentProgram.getSymbolTable().getPrimarySymbol(toAddr(140));
		int tx = currentProgram.startTransaction("rename op3");
		try {
			s.setName("myvar", SourceType.USER_DEFINED);
		} finally {
			currentProgram.endTransaction(tx, true);
		}
		String frep2 = fmt.getOperandRepresentationString(getInstructionAt(toAddr(4)), 0);
		println("FJIDX renamed flip = \"" + frep2 + "\"");
		boolean renamed = frep2.contains("myvar");

		if (opJump && opFlip && renamed) {
			println("FJIDX PASS");
		} else {
			println("FJIDX FAIL opJump=" + opJump + " opFlip=" + opFlip + " renamed=" + renamed);
		}
	}
}

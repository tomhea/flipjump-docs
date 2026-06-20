/* Headless check (new req): references INTO a merged data run must render as DATA_<run>[opIndex].
 * Runs on datarun_demo.fjm (w=16) as an analyzeHeadless -postScript. Output lines are prefixed
 * "FJIDX "; ends with "FJIDX PASS" if a jump renders "...[2]" and a flip renders "...[3]". */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.CodeUnitFormat;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;

public class FjmIndexCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		CodeUnitFormat fmt = CodeUnitFormat.DEFAULT;
		boolean sawJumpIndex = false; // "; DATA_400[2]"
		boolean sawFlipIndex = false; // "DATA_400[3] + dbit+..."
		InstructionIterator ii = currentProgram.getListing().getInstructions(true);
		while (ii.hasNext()) {
			Instruction ins = ii.next();
			for (int op = 0; op < ins.getNumOperands(); op++) {
				String rep = fmt.getOperandRepresentationString(ins, op);
				println("FJIDX @" + ins.getAddress() + " op" + op + " = \"" + rep + "\"");
				if (rep.contains("[2]")) {
					sawJumpIndex = true;
				}
				if (rep.contains("[3]")) {
					sawFlipIndex = true;
				}
			}
		}
		if (sawJumpIndex && sawFlipIndex) {
			println("FJIDX PASS");
		} else {
			println("FJIDX FAIL jump[2]=" + sawJumpIndex + " flip[3]=" + sawFlipIndex);
		}
	}
}

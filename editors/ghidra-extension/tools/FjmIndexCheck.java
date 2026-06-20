/* Headless check (new req): a flip/jump INTO a merged data run must resolve to the exact op it hit,
 * i.e. that op's own DATA_<bit> label (not "<run>+0xNN"). Runs on datarun_demo.fjm (w=16) as an
 * analyzeHeadless -postScript. The run is DATA_400 (4 ops); a jump targets op 2 (bit 0x440) and a
 * flip targets op 3 (bit 0x460). Ends with "FJIDX PASS" if both resolve to DATA_440 / DATA_460. */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.CodeUnitFormat;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;

public class FjmIndexCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		CodeUnitFormat fmt = CodeUnitFormat.DEFAULT;
		boolean sawJumpOp = false; // jump into run -> DATA_440 (op 2)
		boolean sawFlipOp = false; // flip into run -> DATA_460 (op 3)
		InstructionIterator ii = currentProgram.getListing().getInstructions(true);
		while (ii.hasNext()) {
			Instruction ins = ii.next();
			for (int op = 0; op < ins.getNumOperands(); op++) {
				String rep = fmt.getOperandRepresentationString(ins, op);
				println("FJIDX @" + ins.getAddress() + " op" + op + " = \"" + rep + "\"");
				if (rep.contains("DATA_440")) {
					sawJumpOp = true;
				}
				if (rep.contains("DATA_460")) {
					sawFlipOp = true;
				}
			}
		}
		if (sawJumpOp && sawFlipOp) {
			println("FJIDX PASS");
		} else {
			println("FJIDX FAIL jumpOp(DATA_440)=" + sawJumpOp + " flipOp(DATA_460)=" + sawFlipOp);
		}
	}
}

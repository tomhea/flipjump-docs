/* Lists equates + their references after analysis, and the scalar at each instruction's operands,
 * to debug flip-operand equate application. Run via analyzeHeadless -postScript. */
import java.util.Iterator;

import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.CodeUnitFormat;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;
import ghidra.program.model.scalar.Scalar;
import ghidra.program.model.symbol.Equate;
import ghidra.program.model.symbol.EquateReference;

public class FjmEquateCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		CodeUnitFormat fmt = CodeUnitFormat.DEFAULT;
		Iterator<Equate> it = currentProgram.getEquateTable().getEquates();
		int n = 0;
		while (it.hasNext()) {
			Equate e = it.next();
			n++;
			StringBuilder rs = new StringBuilder();
			for (EquateReference r : e.getReferences()) {
				rs.append(" @").append(r.getAddress()).append(":op").append(r.getOpIndex());
			}
			println("FJEQ name=\"" + e.getName() + "\" value=" + e.getValue() + " refs=" + rs);
		}
		println("FJEQ totalEquates=" + n);

		// Show each instruction's operands as the listing renders them (equates applied).
		boolean sawDbit = false;
		boolean sawLabelOffset = false;
		InstructionIterator ii = currentProgram.getListing().getInstructions(true);
		while (ii.hasNext()) {
			Instruction ins = ii.next();
			for (int op = 0; op < ins.getNumOperands(); op++) {
				Scalar s = ins.getScalar(op);
				String rep = fmt.getOperandRepresentationString(ins, op);
				println("FJEQ INSN @" + ins.getAddress() + " op" + op
						+ " scalar=" + (s == null ? "none" : s.getUnsignedValue())
						+ " listing=\"" + rep + "\"");
				if (rep.contains("dbit")) {
					sawDbit = true;
				}
				// The flip operand now renders "<base-label> + dbit+x" (item 2): a kind-label base
				// (OP_/VAR_/DATA_/IN_) followed by an offset, instead of the old "k*dw + ...".
				if (rep.matches(".*\\b(OP|VAR|DATA|IN)_[0-9a-fA-F]+ \\+ .*")) {
					sawLabelOffset = true;
				}
			}
		}
		if (sawDbit && sawLabelOffset) {
			println("FJEQ PASS");
		} else {
			println("FJEQ FAIL sawDbit=" + sawDbit + " sawLabelOffset=" + sawLabelOffset);
		}
	}
}

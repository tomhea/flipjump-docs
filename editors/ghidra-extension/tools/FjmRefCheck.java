/* Debug: dump every reference each instruction creates (type, target, primary) and the program's
 * instruction count. Run via analyzeHeadless -postScript. */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;
import ghidra.program.model.symbol.Reference;

public class FjmRefCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		println("FJREF numInstructions=" + currentProgram.getListing().getNumInstructions());
		InstructionIterator it = currentProgram.getListing().getInstructions(true);
		while (it.hasNext()) {
			Instruction ins = it.next();
			ghidra.program.model.symbol.Symbol s =
					currentProgram.getSymbolTable().getPrimarySymbol(ins.getAddress());
			println("FJREF LABEL @" + ins.getAddress() + " = " + (s == null ? "(none)" : s.getName()));
			for (Reference r : ins.getReferencesFrom()) {
				println("FJREF @" + ins.getAddress() + " op" + r.getOperandIndex()
						+ " " + r.getReferenceType() + " -> " + r.getToAddress()
						+ (r.isPrimary() ? " [primary]" : ""));
			}
		}
	}
}

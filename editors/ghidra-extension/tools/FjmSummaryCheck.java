/* Prints program-info numbers (address size, byte count, instruction count) so we can reason about
 * the "Import Results Summary" fields. Run via analyzeHeadless -postScript. */
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.AddressSpace;

public class FjmSummaryCheck extends GhidraScript {
	@Override
	public void run() throws Exception {
		AddressSpace sp = currentProgram.getAddressFactory().getDefaultAddressSpace();
		long bytes = currentProgram.getMemory().getNumAddresses();
		println("FJSUM lang=" + currentProgram.getLanguageID());
		println("FJSUM addrSpace.size(bits)=" + sp.getSize()
				+ " addressableUnitSize=" + sp.getAddressableUnitSize()
				+ " pointerSize(bytes)=" + sp.getPointerSize());
		println("FJSUM numBytes(addresses)=" + bytes);
		println("FJSUM numInstructions=" + currentProgram.getListing().getNumInstructions());
		println("FJSUM numDefinedData=" + currentProgram.getListing().getNumDefinedData());
	}
}

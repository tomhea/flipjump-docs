/* Headless check for FlipJumpAnalyzer. Runs as an analyzeHeadless -postScript (after auto-analysis)
 * on tools/golden/analyzer_demo.fjm, which is crafted to trigger every markup feature.
 * Output lines are prefixed "FJANALYZE "; ends with "FJANALYZE PASS" or "FJANALYZE FAIL ...". */
import java.util.Iterator;

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Bookmark;
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.InstructionIterator;
import ghidra.program.model.symbol.RefType;
import ghidra.program.model.symbol.Reference;

public class FjmAnalyzeCheck extends GhidraScript {

	@Override
	@SuppressWarnings("deprecation")
	public void run() throws Exception {
		int writeRefs = 0;
		int computedJumpRefs = 0;
		InstructionIterator insns = currentProgram.getListing().getInstructions(true);
		while (insns.hasNext()) {
			Instruction ins = insns.next();
			for (Reference r : ins.getReferencesFrom()) {
				RefType t = r.getReferenceType();
				if (t == RefType.WRITE) {
					writeRefs++;
					println("FJANALYZE REF WRITE " + ins.getAddress() + " -> " + r.getToAddress());
				} else if (t == RefType.COMPUTED_JUMP) {
					computedJumpRefs++;
					println("FJANALYZE REF CJUMP " + ins.getAddress() + " -> " + r.getToAddress());
				}
			}
		}

		int selfLoops = 0;
		int smc = 0;
		Iterator<Bookmark> bms = currentProgram.getBookmarkManager().getBookmarksIterator();
		while (bms.hasNext()) {
			Bookmark bm = bms.next();
			String c = bm.getComment();
			println("FJANALYZE BM cat=" + bm.getCategory() + " @" + bm.getAddress() + " : " + c);
			if (c != null && c.contains("self-loop")) {
				selfLoops++;
			}
			if (c != null && c.contains("self-modified")) {
				smc++;
			}
		}

		StringBuilder comments = new StringBuilder();
		for (long i = 0; i < 12; i++) {
			Address a = currentProgram.getAddressFactory().getDefaultAddressSpace().getAddress(i);
			String cmt = currentProgram.getListing().getComment(CodeUnit.EOL_COMMENT, a);
			if (cmt != null) {
				println("FJANALYZE CMT @" + a + " : " + cmt);
				comments.append(cmt).append('|');
			}
		}

		boolean io = !currentProgram.getSymbolTable().getGlobalSymbols("IO").isEmpty();
		println("FJANALYZE IO_LABEL=" + io);

		String all = comments.toString();
		StringBuilder fail = new StringBuilder();
		if (writeRefs < 1) fail.append("no-WRITE-ref;");
		if (computedJumpRefs < 1) fail.append("no-COMPUTED_JUMP-ref;");
		if (selfLoops < 1) fail.append("no-self-loop;");
		if (smc < 1) fail.append("no-SMC;");
		if (!io) fail.append("no-IO-label;");
		if (!all.contains("data")) fail.append("no-data-class;");
		if (!all.contains("variable")) fail.append("no-variable-class;");
		if (!all.contains("input")) fail.append("no-input-class;");

		println("FJANALYZE COUNTS writeRefs=" + writeRefs + " cjump=" + computedJumpRefs
				+ " selfLoops=" + selfLoops + " smc=" + smc);
		if (fail.length() == 0) {
			println("FJANALYZE PASS");
		} else {
			println("FJANALYZE FAIL " + fail);
		}
	}
}

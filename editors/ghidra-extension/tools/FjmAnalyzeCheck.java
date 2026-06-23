/* Headless check for FlipJumpAnalyzer. Runs as an analyzeHeadless -postScript (after auto-analysis)
 * on tools/golden/analyzer_demo.fjm, which is crafted to trigger every markup feature.
 * Output lines are prefixed "FJANALYZE "; ends with "FJANALYZE PASS" or "FJANALYZE FAIL ...". */
import java.util.Iterator;

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Bookmark;
import ghidra.program.model.listing.CodeUnit;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.DataIterator;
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

		// EOL comments across the whole image (variable/input classification comments).
		StringBuilder comments = new StringBuilder();
		InstructionIterator ci = currentProgram.getListing().getInstructions(true);
		while (ci.hasNext()) {
			Instruction ins = ci.next();
			String cmt = currentProgram.getListing().getComment(CodeUnit.EOL_COMMENT, ins.getAddress());
			if (cmt != null) {
				println("FJANALYZE CMT @" + ins.getAddress() + " : " + cmt);
				comments.append(cmt).append('|');
			}
		}

		// Merged data runs are an ARRAY of one-op bit.data/hex.data/str.data elements (auto-classified);
		// the combined value is the run's EOL comment (renders on the data line, keeps [index]).
		java.util.List<String> runs = new java.util.ArrayList<>();
		DataIterator di = currentProgram.getListing().getDefinedData(true);
		while (di.hasNext()) {
			Data d = di.next();
			if (d.isArray()) {
				String elem = ((ghidra.program.model.data.Array) d.getDataType()).getDataType().getName();
				String cmt = currentProgram.getListing().getComment(CodeUnit.EOL_COMMENT, d.getAddress());
				println("FJANALYZE DATARUN @" + d.getAddress() + " " + d.getMnemonicString()
						+ " elem=" + elem + " cmt=" + cmt);
				runs.add(elem + "|" + cmt);
			}
		}
		// run1 = [1,1,0,0,0,0,1,0] (8 ops, char 0x43) -> str.data "C"; run2 = [5,2,0] -> hex.data 0x25
		boolean runStr = false;
		boolean runHex = false;
		for (String s : runs) {
			if (s.startsWith("str.data|") && s.contains("\"C\"")) {
				runStr = true;
			}
			if (s.startsWith("hex.data|") && s.contains("0x25")) {
				runHex = true;
			}
		}

		boolean io = !currentProgram.getSymbolTable().getGlobalSymbols("IO").isEmpty();
		println("FJANALYZE IO_LABEL=" + io);

		String all = comments.toString();
		StringBuilder fail = new StringBuilder();
		if (writeRefs < 1) fail.append("no-WRITE-ref;");
		// The jump reference and the "data <k>" display are now produced by the SLEIGH spec
		// (goto JT / the data constructor), not by analyzer markup, so this check no longer asserts
		// a COMPUTED_JUMP ref or a "data" EOL comment — those are covered by the FjmHeadlessCheck
		// display-rules and FjmEquateCheck runs. computedJumpRefs stays in COUNTS for visibility.
		if (selfLoops < 1) fail.append("no-self-loop;");
		if (smc < 1) fail.append("no-SMC;");
		if (!io) fail.append("no-IO-label;");
		if (!all.contains("variable")) fail.append("no-variable-class;");
		if (!all.contains("input")) fail.append("no-input-class;");
		if (!runStr) fail.append("no-str.data;");     // [1,1,0,0,0,0,1,0] -> str.data "C"
		if (!runHex) fail.append("no-hex.data;");     // [5,2,0] -> hex.data 0x25

		println("FJANALYZE COUNTS writeRefs=" + writeRefs + " cjump=" + computedJumpRefs
				+ " selfLoops=" + selfLoops + " smc=" + smc + " dataRuns=" + runs.size());
		if (fail.length() == 0) {
			println("FJANALYZE PASS");
		} else {
			println("FJANALYZE FAIL " + fail);
		}
	}
}

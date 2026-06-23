/* FlipJump Ghidra extension — see README.md.
 *
 * Dependency-free test harness for FjmFile. Runs with a plain `java` invocation (no JUnit, no
 * network): for every golden `*.expected` dump produced by tools/gen_golden.py it parses the
 * matching `*.fjm`, rebuilds the word memory, and asserts an exact match against the reference
 * reader's output. Exits non-zero if any case fails.
 *
 * Usage:  java -cp <out>:<xz.jar> flipjump.FjmFileTest <golden-dir>
 */
package flipjump;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class FjmFileTest {

	public static void main(String[] args) throws Exception {
		Path goldenDir = Paths.get(args.length > 0 ? args[0]
				: "editors/ghidra-extension/tools/golden");

		List<Path> expectedFiles;
		try (Stream<Path> s = Files.list(goldenDir)) {
			expectedFiles = s.filter(p -> p.getFileName().toString().endsWith(".expected"))
					.sorted().collect(Collectors.toList());
		}
		if (expectedFiles.isEmpty()) {
			fail("no .expected golden files found in " + goldenDir.toAbsolutePath()
					+ " — run tools/gen_golden.py first");
		}

		int passed = 0;
		List<String> failures = new ArrayList<>();
		for (Path exp : expectedFiles) {
			String stem = exp.getFileName().toString().replace(".expected", "");
			Path fjm = goldenDir.resolve(stem + ".fjm");
			try {
				runCase(fjm, exp, stem);
				passed++;
				System.out.println("  PASS  " + stem);
			} catch (AssertionError e) {
				failures.add(stem + ": " + e.getMessage());
				System.out.println("  FAIL  " + stem + " — " + e.getMessage());
			}
		}

		System.out.println();
		System.out.println(passed + "/" + expectedFiles.size() + " golden cases passed");
		if (!failures.isEmpty()) {
			System.out.println("FAILURES:");
			failures.forEach(f -> System.out.println("  - " + f));
			System.exit(1);
		}
		System.out.println("OK");
	}

	private static void runCase(Path fjm, Path expected, String stem) throws IOException {
		List<String> lines = Files.readAllLines(expected);
		String[] header = lines.get(0).trim().split("\\s+");
		int expWordSize = Integer.parseInt(header[0]);
		int expVersion = Integer.parseInt(header[1]);
		String mode = header.length > 2 ? header[2] : "exact"; // "exact" = full ranges; "data" = data words only

		Map<Long, String> expectedMem = new LinkedHashMap<>();
		for (int i = 1; i < lines.size(); i++) {
			String line = lines.get(i).trim();
			if (line.isEmpty()) {
				continue;
			}
			int sp = line.indexOf(' ');
			expectedMem.put(Long.parseLong(line.substring(0, sp)), line.substring(sp + 1).trim());
		}

		FjmFile fjmFile;
		try {
			fjmFile = FjmFile.parse(Files.readAllBytes(fjm));
		} catch (FjmException e) {
			throw new AssertionError("parse threw: " + e.getMessage());
		}

		assertEquals(expWordSize, fjmFile.getWordSize(), "word size");
		assertEquals(expVersion, fjmFile.getVersion(), "version");

		// Compare the effective memory over the addresses the reference dumped.
		Map<Long, Long> actualMem = mode.equals("data") ? fjmFile.buildDataMemory() : fjmFile.buildMemory();
		for (Map.Entry<Long, String> e : expectedMem.entrySet()) {
			long addr = e.getKey();
			if (!actualMem.containsKey(addr)) {
				throw new AssertionError("missing word at addr " + addr);
			}
			String actual = Long.toUnsignedString(actualMem.get(addr));
			if (!actual.equals(e.getValue())) {
				throw new AssertionError("addr " + addr + ": expected " + e.getValue() + " got " + actual);
			}
		}
		// And no extra addresses beyond what the reference reported.
		if (actualMem.size() != expectedMem.size()) {
			throw new AssertionError("word count mismatch: expected " + expectedMem.size()
					+ " got " + actualMem.size());
		}
	}

	private static void assertEquals(int expected, int actual, String what) {
		if (expected != actual) {
			throw new AssertionError(what + ": expected " + expected + " got " + actual);
		}
	}

	private static void fail(String msg) {
		System.out.println("ERROR: " + msg);
		System.exit(2);
	}
}

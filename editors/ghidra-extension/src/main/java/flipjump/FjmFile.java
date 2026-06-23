/* FlipJump Ghidra extension — see README.md.
 *
 * Pure, dependency-light parser for the .fjm (FlipJump Memory) binary format. Holds NO Ghidra
 * imports so it can be unit-tested with a plain `java` run. The behaviour mirrors the reference
 * reader exactly (vendor/flip-jump/flipjump/fjm/fjm_reader.py); where this code and the project
 * prose disagree, the reference reader is ground truth (see README "Spec deviations").
 *
 * The only third-party dependency is org.tukaani.xz (raw LZMA2) used for version-3 files; that
 * jar ships inside Ghidra (Framework/Project/lib/xz-1.9.jar) and is on the extension classpath.
 */
package flipjump;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.tukaani.xz.LZMA2InputStream;

/** Parsed representation of a {@code .fjm} file: header fields plus reconstructed segment data. */
public final class FjmFile {

	/** 'F' + ('J' &lt;&lt; 8). */
	public static final int FJ_MAGIC = 'F' + ('J' << 8);

	public static final int VERSION_BASE = 0;        // no flags/reserved fields
	public static final int VERSION_NORMAL = 1;      // adds flags + reserved
	public static final int VERSION_RELJUMP = 2;     // jump words stored relative to their address
	public static final int VERSION_COMPRESSED = 3;  // version 2 + raw-LZMA2-compressed data

	/** 64 MiB — the dictionary size of LZMA preset 9, the largest the FlipJump writer can use.
	 *  A raw-LZMA2 decoder works with any dictionary at least as large as the one used to
	 *  compress, and the .fjm format does not store the preset, so we size for the maximum. */
	private static final int LZMA2_DICT_SIZE = 64 << 20;

	/** One memory segment. Address fields are in memory-words (w bits), as in the file. */
	public static final class Segment {
		public final long segmentStart;   // first word address in memory
		public final long segmentLength;  // total words occupied in memory (data + zero fill)
		public final long dataStart;      // index into the data-word pool
		public final long dataLength;     // number of words backed by file data
		/** Reconstructed data words (length == dataLength), already de-relativised for v2/v3. */
		public final long[] dataWords;

		Segment(long segmentStart, long segmentLength, long dataStart, long dataLength, long[] dataWords) {
			this.segmentStart = segmentStart;
			this.segmentLength = segmentLength;
			this.dataStart = dataStart;
			this.dataLength = dataLength;
			this.dataWords = dataWords;
		}
	}

	private final int wordSize;          // w: bits per memory word (8/16/32/64)
	private final int version;
	private final long flags;
	private final long segmentNum;
	private final List<Segment> segments;

	private FjmFile(int wordSize, int version, long flags, long segmentNum, List<Segment> segments) {
		this.wordSize = wordSize;
		this.version = version;
		this.flags = flags;
		this.segmentNum = segmentNum;
		this.segments = segments;
	}

	public int getWordSize() { return wordSize; }
	public int getVersion() { return version; }
	public long getFlags() { return flags; }
	public long getSegmentNum() { return segmentNum; }
	public List<Segment> getSegments() { return segments; }

	/** Bytes per memory word, i.e. {@code w / 8}. */
	public int getWordBytes() { return wordSize / 8; }

	/** Mask of the low {@code w} bits ({@code -1} for w==64, all bits set). */
	public long wordMask() { return wordSize == 64 ? -1L : (1L << wordSize) - 1L; }

	// ----------------------------------------------------------------- parsing

	/** Parse a whole {@code .fjm} image. */
	public static FjmFile parse(byte[] file) throws FjmException {
		Cursor c = new Cursor(file);

		int magic = c.u16();
		int wordSize = c.u16();
		long version = c.u64();
		long segmentNum = c.u64();

		if (magic != FJ_MAGIC) {
			throw new FjmException(String.format("bad magic 0x%04x, expected 0x%04x", magic, FJ_MAGIC));
		}
		if (version < 0 || version > 3) {
			throw new FjmException("unsupported version " + version + " (supported: 0..3)");
		}
		if (wordSize != 8 && wordSize != 16 && wordSize != 32 && wordSize != 64) {
			throw new FjmException("unsupported word size " + wordSize + " (supported: 8,16,32,64)");
		}
		if (segmentNum < 0 || segmentNum > Integer.MAX_VALUE) {
			throw new FjmException("unreasonable segment count " + Long.toUnsignedString(segmentNum));
		}

		long flags = 0;
		if (version != VERSION_BASE) {
			flags = c.u64();
			long reserved = c.u32();
			if (reserved != 0) {
				throw new FjmException("bad reserved value " + reserved + " (should be 0)");
			}
		}

		// Raw segment descriptors first; data words are resolved afterwards.
		long[][] raw = new long[(int) segmentNum][4];
		for (int s = 0; s < segmentNum; s++) {
			raw[s][0] = c.u64(); // segment_start
			raw[s][1] = c.u64(); // segment_length
			raw[s][2] = c.u64(); // data_start
			raw[s][3] = c.u64(); // data_length
		}

		byte[] blob = c.rest();
		if (version == VERSION_COMPRESSED) {
			blob = lzma2RawDecompress(blob);
		}

		int wordBytes = wordSize / 8;
		if (blob.length % wordBytes != 0) {
			throw new FjmException("data length " + blob.length + " is not a multiple of word size " + wordBytes);
		}
		long numWords = blob.length / wordBytes;

		List<Segment> segs = new ArrayList<>((int) segmentNum);
		for (int s = 0; s < segmentNum; s++) {
			long segStart = raw[s][0];
			long segLen = raw[s][1];
			long dataStart = raw[s][2];
			long dataLen = raw[s][3];

			if ((dataLen & 1L) != 0) {
				throw new FjmException("segment " + s + " data-length must be even (whole ops), got " + dataLen);
			}
			if (dataStart + dataLen > numWords || dataStart < 0 || dataLen < 0) {
				throw new FjmException("segment " + s + " data range [" + dataStart + ", " + (dataStart + dataLen)
						+ ") exceeds data pool length " + numWords);
			}

			long[] words = new long[(int) dataLen];
			boolean relative = (version == VERSION_RELJUMP || version == VERSION_COMPRESSED);
			long mask = wordSize == 64 ? -1L : (1L << wordSize) - 1L;
			for (int i = 0; i < dataLen; i++) {
				long raw_word = readWordLE(blob, (int) ((dataStart + i) * wordBytes), wordBytes);
				if (relative && (i & 1) == 1) {
					// jump word: stored relative to its own bit-address (word_index * w).
					words[i] = (raw_word + (segStart + i) * wordSize) & mask;
				} else {
					words[i] = raw_word;
				}
			}
			segs.add(new Segment(segStart, segLen, dataStart, dataLen, words));
		}

		return new FjmFile(wordSize, (int) version, flags, segmentNum, segs);
	}

	// ------------------------------------------------------------- derived views

	/** Effective word memory over every segment range: data words plus zero-filled tails.
	 *  Mirrors the reference reader's {@code get_memory()} (uninitialised reads as 0).
	 *  WARNING: materialises the full zero-fill tail — only safe for small segments (tests).
	 *  The Loader uses {@link #dataBytes(Segment)} for data and a separate block for the tail. */
	public Map<Long, Long> buildMemory() {
		Map<Long, Long> mem = new LinkedHashMap<>();
		for (Segment seg : segments) {
			for (long i = 0; i < seg.dataLength; i++) {
				mem.put(seg.segmentStart + i, seg.dataWords[(int) i]);
			}
			for (long i = seg.dataLength; i < seg.segmentLength; i++) {
				mem.put(seg.segmentStart + i, 0L);
			}
		}
		return mem;
	}

	/** Effective word memory over the data words only (no zero-fill tail). Safe for any file,
	 *  since the data-word count is bounded by the file size. */
	public Map<Long, Long> buildDataMemory() {
		Map<Long, Long> mem = new LinkedHashMap<>();
		for (Segment seg : segments) {
			for (long i = 0; i < seg.dataLength; i++) {
				mem.put(seg.segmentStart + i, seg.dataWords[(int) i]);
			}
		}
		return mem;
	}

	/** Serialise a segment's reconstructed data words to a little-endian byte block of
	 *  {@code dataLength * wordBytes} bytes. The zero-fill tail is NOT included — the Loader
	 *  maps it as a separate (uninitialised) block to avoid materialising huge regions. */
	public byte[] dataBytes(Segment seg) {
		int wordBytes = getWordBytes();
		byte[] out = new byte[(int) (seg.dataLength * wordBytes)];
		for (int i = 0; i < seg.dataLength; i++) {
			writeWordLE(out, i * wordBytes, seg.dataWords[i], wordBytes);
		}
		return out;
	}

	// ------------------------------------------------------------------ helpers

	private static byte[] lzma2RawDecompress(byte[] in) throws FjmException {
		try (ByteArrayInputStream bis = new ByteArrayInputStream(in);
				LZMA2InputStream lz = new LZMA2InputStream(bis, LZMA2_DICT_SIZE);
				ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(64, in.length * 4))) {
			byte[] buf = new byte[8192];
			int n;
			while ((n = lz.read(buf)) != -1) {
				bos.write(buf, 0, n);
			}
			return bos.toByteArray();
		} catch (IOException e) {
			throw new FjmException("the compressed data is damaged; unable to decompress", e);
		}
	}

	static long readWordLE(byte[] b, int off, int wordBytes) {
		long v = 0;
		for (int i = 0; i < wordBytes; i++) {
			v |= (b[off + i] & 0xFFL) << (8 * i);
		}
		return v;
	}

	static void writeWordLE(byte[] b, int off, long value, int wordBytes) {
		for (int i = 0; i < wordBytes; i++) {
			b[off + i] = (byte) ((value >>> (8 * i)) & 0xFF);
		}
	}

	/** Little-endian cursor over the file image. */
	private static final class Cursor {
		private final byte[] b;
		private int pos;

		Cursor(byte[] b) { this.b = b; }

		private void need(int n) throws FjmException {
			if (pos + n > b.length) {
				throw new FjmException("truncated .fjm file (need " + n + " more bytes at offset " + pos + ")");
			}
		}

		int u16() throws FjmException { need(2); int v = (int) readWordLE(b, pos, 2); pos += 2; return v; }
		long u32() throws FjmException { need(4); long v = readWordLE(b, pos, 4); pos += 4; return v; }
		long u64() throws FjmException { need(8); long v = readWordLE(b, pos, 8); pos += 8; return v; }

		byte[] rest() {
			byte[] r = new byte[b.length - pos];
			System.arraycopy(b, pos, r, 0, r.length);
			pos = b.length;
			return r;
		}
	}
}

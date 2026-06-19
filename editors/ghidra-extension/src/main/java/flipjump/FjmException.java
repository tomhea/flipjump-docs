/* FlipJump Ghidra extension — see README.md. */
package flipjump;

/** Thrown when a {@code .fjm} file cannot be parsed (bad magic, version, width, ranges, ...). */
public class FjmException extends Exception {
	private static final long serialVersionUID = 1L;

	public FjmException(String message) {
		super(message);
	}

	public FjmException(String message, Throwable cause) {
		super(message, cause);
	}
}

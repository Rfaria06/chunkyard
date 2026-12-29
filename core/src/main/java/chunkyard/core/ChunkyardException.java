package chunkyard.core;

public final class ChunkyardException extends RuntimeException {

    private final ErrorCode code;

    public ChunkyardException(ErrorCode code) {
        super(code.name());
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}

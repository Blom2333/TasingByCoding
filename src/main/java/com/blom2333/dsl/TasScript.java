package com.blom2333.dsl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A single, immutable source snapshot. Each run gets fresh state and budgets. */
public final class TasScript {
    private static final int MAX_BYTES = 256 * 1024;
    private final String file;
    private final Syntax program;

    public static final class Error extends RuntimeException {
        Error(String message) {
            super(message);
        }
    }

    public static final class Result {
        public final int assertions;
        public final int steps;

        Result(int assertions, int steps) {
            this.assertions = assertions;
            this.steps = steps;
        }
    }

    public static TasScript load(Path path) throws IOException {
        // Bound the read itself, even if the file grows while being read.
        byte[] bytes = new byte[MAX_BYTES + 1];
        int size = 0;
        try (InputStream in = Files.newInputStream(path)) {
            int count;
            while ((count = in.read(bytes, size, bytes.length - size)) != -1) {
                size += count;
                if (size > MAX_BYTES) throw new Error(path + ":1:1: source exceeds 256 KiB");
            }
        }
        String source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString();
        return new TasScript(path.getFileName().toString(), source);
    }

    public TasScript(String file, String source) {
        this.file = file;
        if (source.length() > MAX_BYTES) throw new Error(file + ":1:1: source too long");
        program = new Parser(file, source).parse();
    }

    public Result run() {
        return new Interpreter(file, program).run();
    }
}

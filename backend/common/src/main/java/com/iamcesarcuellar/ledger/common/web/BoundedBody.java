package com.iamcesarcuellar.ledger.common.web;

import java.io.IOException;
import java.io.InputStream;

/**
 * Reads the body of an answer from another service up to a limit (ADR 165): what passes the limit is never held, and the
 * read fails as if no answer had come. A message of the rail and the answers to it are small; a file of the rail or of
 * the bank carries at most a day's lines or a batch of 10,000 payouts.
 */
public final class BoundedBody {

    /** The most a message of the rail, or an answer to one, may carry. */
    public static final int MESSAGE = 1024 * 1024;

    /** The most a file of the rail or of the bank may carry. */
    public static final int FILE = 32 * 1024 * 1024;

    private BoundedBody() {}

    /** A body that passed its limit: the reader stopped at it. */
    public static final class TooLarge extends IOException {

        private static final long serialVersionUID = 1L;

        TooLarge(int limit) {
            super("The answer is longer than " + limit + " bytes.");
        }
    }

    /** The whole body, when it holds at most {@code limit} bytes. */
    public static byte[] read(InputStream body, int limit) throws IOException {
        byte[] read = body.readNBytes(limit + 1);
        if (read.length > limit) {
            throw new TooLarge(limit);
        }
        return read;
    }
}

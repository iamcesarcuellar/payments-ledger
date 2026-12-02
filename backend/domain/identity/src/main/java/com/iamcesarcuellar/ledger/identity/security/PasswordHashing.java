package com.iamcesarcuellar.ledger.identity.security;

import java.util.Map;
import java.util.concurrent.Semaphore;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * How passwords are hashed (ADR 157). New ones with Argon2id (19 MiB of memory, two passes, one lane: the minimum
 * OWASP's guidance sets); bcrypt hashes written before are still verified, and replaced with Argon2id at the person's
 * next sign-in. No other format is accepted, not even one marked as plain text. Each hash takes its memory while it
 * runs, so only so many run at once: the rest wait their turn instead of exhausting the container's memory.
 */
public final class PasswordHashing implements PasswordEncoder {

    static final String ARGON2ID = "argon2id";
    static final String BCRYPT = "bcrypt";

    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final int LANES = 1;
    private static final int MEMORY_KIB = 19 * 1024;
    private static final int PASSES = 2;

    private final PasswordEncoder delegate;
    private final Semaphore running;

    public PasswordHashing(int atOnce) {
        if (atOnce < 1) {
            throw new IllegalArgumentException("At least one hash must be allowed to run");
        }
        this.delegate = new DelegatingPasswordEncoder(
                ARGON2ID,
                Map.of(
                        ARGON2ID,
                        new Argon2PasswordEncoder(SALT_BYTES, HASH_BYTES, LANES, MEMORY_KIB, PASSES),
                        BCRYPT,
                        new BCryptPasswordEncoder()));
        this.running = new Semaphore(atOnce, true);
    }

    @Override
    public String encode(CharSequence rawPassword) {
        acquire();
        try {
            return delegate.encode(rawPassword);
        } finally {
            running.release();
        }
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        acquire();
        try {
            return delegate.matches(rawPassword, encodedPassword);
        } finally {
            running.release();
        }
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private void acquire() {
        try {
            running.acquire();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to hash a password", interrupted);
        }
    }
}

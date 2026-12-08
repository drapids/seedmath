package dev.intrapersonal.seedmath.crack;

import java.security.DigestException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class SeedHash {
    private final MessageDigest digest;
    private final byte[] input = new byte[8];
    private final byte[] output = new byte[32];

    public SeedHash() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static long of(long seed) {
        return new SeedHash().hash(seed);
    }

    public long hash(long seed) {
        for (int i = 0; i < 8; i++) {
            input[i] = (byte) (seed >>> (8 * i));
        }
        digest.update(input);
        try {
            digest.digest(output, 0, 32);
        } catch (DigestException e) {
            throw new IllegalStateException(e);
        }
        long result = 0;
        for (int i = 7; i >= 0; i--) {
            result = result << 8 | (output[i] & 0xFF);
        }
        return result;
    }
}

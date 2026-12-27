package com.drehverschluss.tradescope.sale;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Dice that always fall the same way for the same question. Nothing has to be saved for them, and nothing a player does throws them again. The secret of the world is a part of
 * every question, so nobody can work out what comes tomorrow.
 */
final class SaleDice {
    /** @param secret of the world, never sent to anybody */
    static long roll(long secret, Object... question) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(ByteBuffer.allocate(Long.BYTES).putLong(secret).array());
            for (Object part : question) {
                digest.update(part.toString().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0); // "1" and "23" are not "12" and "3"
            }
            return ByteBuffer.wrap(digest.digest()).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True in so many percent of all cases. */
    static boolean hits(double percent, long roll) {
        return (roll >>> 11) * 0x1.0p-53 * 100 < percent;
    }

    /** From 0 to one below the number. */
    static int pick(int number, long roll) {
        return (int) Long.remainderUnsigned(roll, number);
    }

    private SaleDice() {}
}

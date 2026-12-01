package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.UUID;

/** The opaque cursor of the payout and batch lists: the identifier of the last item of a page, in URL-safe Base64. */
final class PayoutCursor {

    private PayoutCursor() {}

    static String encode(UUID id) {
        if (id == null) {
            return null;
        }
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    static UUID decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(cursor.strip());
        } catch (IllegalArgumentException malformed) {
            bytes = new byte[0];
        }
        if (bytes.length != 16) {
            throw CommonProblems.invalidParameter(
                    "cursor", "The cursor is not valid: pass the nextCursor of a previous page.");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}

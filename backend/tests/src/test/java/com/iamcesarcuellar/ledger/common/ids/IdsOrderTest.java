package com.iamcesarcuellar.ledger.common.ids;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Identifiers made in one millisecond sort in the order they were made, as PostgreSQL orders them (ADR 293), even when
 * identifiers of other milliseconds are made in between; and each keeps its millisecond, its version and its variant.
 * Before, the bits after the millisecond were random, so a list ordered by identifier showed two rows of the same
 * millisecond either way.
 */
@Tag("unit")
class IdsOrderTest {

    @Test
    void identifiersOfOneMillisecondSortInTheOrderTheyWereMade() {
        Instant at = Instant.parse("2026-11-20T15:00:00.123Z");
        Instant other = at.plusMillis(1);
        List<UUID> made = new ArrayList<>();
        for (int index = 0; index < 20_000; index++) {
            made.add(Ids.newId(at));
            if (index % 7 == 0) {
                // Another request, another millisecond, in between.
                Ids.newId(other);
            }
        }
        for (int index = 1; index < made.size(); index++) {
            assertThat(compareAsPostgres(made.get(index - 1), made.get(index)))
                    .as("identifier %d sorts after the one made before it", index)
                    .isNegative();
        }
        for (UUID id : made) {
            assertThat(id.version()).isEqualTo(7);
            assertThat(id.variant()).isEqualTo(2);
            assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(at.toEpochMilli());
            assertThat(compareAsPostgres(Ids.lowestAt(at), id)).isNegative();
            assertThat(compareAsPostgres(id, Ids.lowestAt(other))).isNegative();
        }
    }

    /** PostgreSQL compares identifiers byte by byte, unsigned; Java's own comparison is signed. */
    private static int compareAsPostgres(UUID left, UUID right) {
        int high = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
        return high != 0 ? high : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
    }
}

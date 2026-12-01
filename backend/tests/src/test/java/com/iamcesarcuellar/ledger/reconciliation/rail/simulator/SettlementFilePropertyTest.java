package com.iamcesarcuellar.ledger.reconciliation.rail.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import com.iamcesarcuellar.ledger.testing.Property;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The settlement file (ADR 88, 90): for any day of a participant, the file the rail writes (camt.053) is read by the
 * ledger as the same statement, line by line; any malformed file is read as nothing, never as an exception.
 */
@Tag("unit")
@Tag("properties")
class SettlementFilePropertyTest {

    record Day(StatementMessages.Header header, List<StatementMessages.Line> lines) {}

    @Test
    void aSettlementFileIsReadAsTheRailWroteIt() {
        Property.of("camt.053 written by the rail, read by the ledger", SettlementFilePropertyTest::day)
                .cases(300, 3000)
                .check(day -> {
                    SettlementFiles.Statement read =
                            Camt053.read(StatementMessages.statement(day.header(), day.lines()));
                    assertThat(read).isNotNull();
                    StatementMessages.Header header = day.header();
                    assertThat(read.messageId()).isEqualTo(header.messageId());
                    assertThat(read.participantId()).isEqualTo(header.participantId());
                    assertThat(read.currency()).isEqualTo("COP");
                    assertThat(read.sequence()).isEqualTo(header.sequence());
                    assertThat(read.settlementDate()).isEqualTo(header.settlementDate());
                    assertThat(read.periodFrom()).isEqualTo(header.periodFrom());
                    assertThat(read.periodTo()).isEqualTo(header.periodTo());
                    assertThat(read.openingBalance()).isEqualTo(header.openingBalance());
                    assertThat(read.closingBalance()).isEqualTo(header.closingBalance());
                    assertThat(read.statedCredits()).isEqualTo(header.creditCount());
                    assertThat(read.statedCreditSum()).isEqualTo(header.creditSum());
                    assertThat(read.statedDebits()).isEqualTo(header.debitCount());
                    assertThat(read.statedDebitSum()).isEqualTo(header.debitSum());
                    assertThat(read.allInCurrency()).isTrue();
                    assertThat(read.lines()).hasSize(day.lines().size());
                    for (int index = 0; index < day.lines().size(); index++) {
                        StatementMessages.Line line = day.lines().get(index);
                        SettlementFiles.Line got = read.lines().get(index);
                        assertThat(got.number()).isEqualTo(line.number());
                        assertThat(got.direction()).isEqualTo(line.direction());
                        assertThat(got.kind()).isEqualTo(line.kind());
                        assertThat(got.amount()).isEqualTo(line.amount());
                        assertThat(got.reference()).isEqualTo(line.reference());
                        assertThat(got.endToEndId()).isEqualTo(line.endToEndId());
                        assertThat(got.originalTransactionId()).isEqualTo(line.originalTransactionId());
                        assertThat(got.settlementDate()).isEqualTo(line.settlementDate());
                        assertThat(got.bookedAt()).isEqualTo(line.settledAt());
                    }
                });
    }

    @Test
    void aMalformedSettlementFileIsReadAsNothingNeverAsAnException() {
        Property.of("malformed settlement files", random -> {
                    Day day = day(random);
                    byte[] valid = StatementMessages.statement(day.header(), day.lines());
                    String text = new String(valid, StandardCharsets.UTF_8);
                    return switch (random.nextInt(5)) {
                        case 0 -> java.util.Arrays.copyOf(valid, random.nextInt(valid.length));
                        case 1 ->
                            text.replace("ElctrncSeqNb>", "ElctrncSeqNb>x").getBytes(StandardCharsets.UTF_8);
                        case 2 ->
                            ("<?xml version=\"1.0\"?><!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                                            + text.substring(text.indexOf("<Document")))
                                    .getBytes(StandardCharsets.UTF_8);
                        case 3 -> text.replace("Ccy=\"COP\"", "Ccy=\"\"").getBytes(StandardCharsets.UTF_8);
                        default -> {
                            byte[] garbage = new byte[1 + random.nextInt(300)];
                            random.nextBytes(garbage);
                            yield garbage;
                        }
                    };
                })
                .cases(300, 3000)
                .invalidWhen(bytes -> true)
                .check(bytes -> assertThatCode(() -> Camt053.read(bytes)).doesNotThrowAnyException());
    }

    private static Day day(SplittableRandom random) {
        LocalDate date = LocalDate.of(2026, 1 + random.nextInt(12), 1 + random.nextInt(28));
        Instant from = Instant.ofEpochMilli(1_700_000_000_000L + random.nextLong(100_000_000_000L));
        Instant to = from.plusMillis(1 + random.nextLong(86_400_000L));
        List<StatementMessages.Line> lines = new ArrayList<>();
        long credits = 0;
        long debits = 0;
        int creditCount = 0;
        int debitCount = 0;
        for (int number = 1; number <= random.nextInt(30); number++) {
            boolean transfer = random.nextInt(3) > 0;
            long amount = Property.between(random, 1L, 999_999_999_999L);
            String reference =
                    "TX" + UUID.randomUUID().toString().replace("-", "").substring(0, 30);
            if (transfer) {
                credits += amount;
                creditCount++;
            } else {
                debits += amount;
                debitCount++;
            }
            lines.add(new StatementMessages.Line(
                    number,
                    transfer ? "transfer" : "return",
                    transfer ? "credit" : "debit",
                    amount,
                    date,
                    from.plusMillis(random.nextLong(Math.max(1, to.toEpochMilli() - from.toEpochMilli()))),
                    reference,
                    transfer ? "E2E" + reference.substring(2, 31) : null,
                    transfer
                            ? null
                            : "TX"
                                    + UUID.randomUUID()
                                            .toString()
                                            .replace("-", "")
                                            .substring(0, 30)));
        }
        long opening = Property.between(random, -999_999_999L, 999_999_999L);
        return new Day(
                new StatementMessages.Header(
                        "STMT" + UUID.randomUUID().toString().replace("-", "").substring(0, 28),
                        Long.toString(100_000 + random.nextInt(800_000)),
                        1 + random.nextInt(9999),
                        date,
                        from,
                        to,
                        opening,
                        opening + credits - debits,
                        creditCount,
                        credits,
                        debitCount,
                        debits),
                lines);
    }
}

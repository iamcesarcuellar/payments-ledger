package com.iamcesarcuellar.ledger.payouts.bank.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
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
 * The bank's files (ADR 61, 62, 64): for any batch, the file the ledger writes (pain.001) is read by the bank as
 * the same batch, the same batch always gives the same bytes, and the bank's status report (pain.002) and return notice
 * (camt.054) are read by the ledger as what the bank wrote; any malformed file is read as nothing, never as an exception.
 */
@Tag("unit")
@Tag("properties")
class BankFilesPropertyTest {

    private static final List<String> NAMES = List.of(
            "Camila Muñoz", "Ferretería & Hijos", "<Tienda> \"Uno\"", "O'Neill", "Peña Ölçer", "Café Demo Manila");

    @Test
    void aBatchIsReadByTheBankAsTheLedgerWroteItAndAlwaysGivesTheSameBytes() {
        Property.of("pain.001 written by the ledger, read by the bank", BankFilesPropertyTest::batch)
                .cases(300, 3000)
                .check(batch -> {
                    PayoutBank.BatchFile file = BankFiles.batch(batch);
                    assertThat(BankFiles.batch(batch).content())
                            .as("the same batch gives the same bytes")
                            .isEqualTo(file.content());
                    BankMessages.Batch read = BankMessages.readBatch(file.content());
                    assertThat(read).isNotNull();
                    assertThat(read.messageId()).isEqualTo(batch.messageId());
                    assertThat(read.declaredCount()).isEqualTo(batch.payouts().size());
                    assertThat(read.declaredSum()).isEqualTo(batch.controlSum());
                    assertThat(read.currency()).isEqualTo("COP");
                    assertThat(read.transactions()).hasSize(batch.payouts().size());
                    for (int index = 0; index < batch.payouts().size(); index++) {
                        PayoutBank.PayoutToPay payout = batch.payouts().get(index);
                        BankMessages.Transaction transaction =
                                read.transactions().get(index);
                        assertThat(transaction.position()).isEqualTo(payout.position());
                        assertThat(transaction.endToEndId()).isEqualTo(BankFiles.endToEndId(payout));
                        assertThat(transaction.amount()).isEqualTo(payout.amount());
                        assertThat(transaction.bankCode()).isEqualTo(payout.bankCode());
                        assertThat(transaction.accountNumber()).isEqualTo(payout.accountNumber());
                        assertThat(transaction.creditorName()).isEqualTo(payout.holderName());
                    }
                });
    }

    @Test
    void theBanksReportAndReturnNoticeAreReadByTheLedgerAsTheBankWroteThem() {
        Property.of("pain.002 and camt.054 written by the bank, read by the ledger", BankFilesPropertyTest::batch)
                .cases(300, 3000)
                .check(batch -> {
                    List<BankMessages.Decision> decisions = new ArrayList<>();
                    List<BankMessages.Returned> returned = new ArrayList<>();
                    int index = 0;
                    for (PayoutBank.PayoutToPay payout : batch.payouts()) {
                        boolean paid = index++ % 3 != 1;
                        decisions.add(new BankMessages.Decision(
                                "INSTR" + payout.position(),
                                BankFiles.endToEndId(payout),
                                paid,
                                paid ? null : "AC0" + (1 + index % 2 * 3),
                                payout.amount()));
                        if (paid && index % 2 == 0) {
                            returned.add(new BankMessages.Returned(
                                    "INSTR" + payout.position(),
                                    BankFiles.endToEndId(payout),
                                    payout.amount(),
                                    "AC04"));
                        }
                    }
                    byte[] report = BankMessages.statusReport(
                            "RPT" + batch.messageId(),
                            batch.closedAt(),
                            batch.messageId(),
                            BankFiles.paymentInformationId(batch.number()),
                            batch.payouts().size(),
                            batch.controlSum(),
                            decisions);
                    PayoutBank.BankAnswers answers = BankFiles.read(BankMessages.PAIN_002, report);
                    assertThat(answers.kind()).isEqualTo(PayoutBank.BankAnswers.Kind.STATUS_REPORT);
                    assertThat(answers.messageId()).isEqualTo("RPT" + batch.messageId());
                    assertThat(answers.originalMessageId()).isEqualTo(batch.messageId());
                    assertThat(answers.transactions()).hasSize(decisions.size());
                    for (int position = 0; position < decisions.size(); position++) {
                        BankMessages.Decision decision = decisions.get(position);
                        PayoutBank.TransactionAnswer answer =
                                answers.transactions().get(position);
                        assertThat(answer.endToEndId()).isEqualTo(decision.endToEndId());
                        assertThat(answer.answer())
                                .isEqualTo(
                                        decision.paid()
                                                ? PayoutBank.TransactionAnswer.Answer.PAID
                                                : PayoutBank.TransactionAnswer.Answer.REJECTED);
                        assertThat(answer.reason())
                                .isEqualTo(decision.paid() ? null : BankReason.valueOf(decision.reason()));
                    }
                    if (!returned.isEmpty()) {
                        PayoutBank.BankAnswers notice = BankFiles.read(
                                BankMessages.CAMT_054,
                                BankMessages.returnNotice(
                                        "RTN" + batch.messageId(),
                                        batch.closedAt(),
                                        "8000010001",
                                        LocalDate.of(2026, 11, 27),
                                        returned));
                        assertThat(notice.kind()).isEqualTo(PayoutBank.BankAnswers.Kind.RETURN_NOTICE);
                        assertThat(notice.transactions())
                                .extracting(PayoutBank.TransactionAnswer::endToEndId)
                                .containsExactlyElementsOf(returned.stream()
                                        .map(BankMessages.Returned::endToEndId)
                                        .toList());
                        assertThat(notice.transactions())
                                .allMatch(answer -> answer.answer() == PayoutBank.TransactionAnswer.Answer.RETURNED
                                        && answer.reason() == BankReason.AC04);
                        assertThat(notice.transactions())
                                .extracting(PayoutBank.TransactionAnswer::amount)
                                .containsExactlyElementsOf(returned.stream()
                                        .map(BankMessages.Returned::amount)
                                        .toList());
                    }
                });
    }

    @Test
    void aMalformedFileIsReadAsNothingNeverAsAnException() {
        Property.of("malformed files of the bank", random -> {
                    byte[] valid = BankFiles.batch(batch(random)).content();
                    String text = new String(valid, StandardCharsets.UTF_8);
                    return switch (random.nextInt(5)) {
                        case 0 -> java.util.Arrays.copyOf(valid, random.nextInt(valid.length));
                        case 1 -> text.replace("pain.001", "pain.999").getBytes(StandardCharsets.UTF_8);
                        case 2 ->
                            ("<?xml version=\"1.0\"?><!DOCTYPE d [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                                            + text.substring(text.indexOf("<Document")))
                                    .getBytes(StandardCharsets.UTF_8);
                        case 3 -> text.replace("<Amt", "<Amount").getBytes(StandardCharsets.UTF_8);
                        default -> {
                            byte[] garbage = new byte[1 + random.nextInt(300)];
                            random.nextBytes(garbage);
                            yield garbage;
                        }
                    };
                })
                .cases(300, 3000)
                .invalidWhen(bytes -> true)
                .check(bytes -> {
                    assertThatCode(() -> BankMessages.readBatch(bytes)).doesNotThrowAnyException();
                    assertThatCode(() -> BankFiles.read(BankMessages.PAIN_002, bytes))
                            .doesNotThrowAnyException();
                    assertThatCode(() -> BankFiles.read(BankMessages.CAMT_054, bytes))
                            .doesNotThrowAnyException();
                    assertThatCode(() -> BankFiles.read("unknown.type", bytes)).doesNotThrowAnyException();
                });
    }

    private static PayoutBank.BatchToPay batch(SplittableRandom random) {
        List<PayoutBank.PayoutToPay> payouts = new ArrayList<>();
        long sum = 0;
        for (int position = 1; position <= 1 + random.nextInt(25); position++) {
            long amount = Property.between(random, 1L, 99_999_999_999L);
            sum += amount;
            payouts.add(new PayoutBank.PayoutToPay(
                    UUID.randomUUID(),
                    position,
                    amount,
                    Property.pick(random, List.of("9001", "9002", "9003", "1234")),
                    Property.pick(random, List.of(BankAccountType.values())),
                    Long.toString(100_000 + random.nextLong(900_000_000_000L)),
                    Property.pick(random, NAMES),
                    DocumentType.CC,
                    // An identity number of the block that ADR 151 keeps for drawn values, never one of a person's.
                    Long.toString(9_992_000_000L + random.nextLong(8_000_000L))));
        }
        Instant closed = Instant.ofEpochMilli(1_700_000_000_000L + random.nextLong(100_000_000_000L));
        return new PayoutBank.BatchToPay(
                "MSG" + UUID.randomUUID().toString().replace("-", "").substring(0, 28),
                1 + random.nextInt(999_999),
                "100042",
                closed,
                LocalDate.of(2026, 1 + random.nextInt(12), 1 + random.nextInt(28)),
                "COP",
                sum,
                payouts);
    }
}

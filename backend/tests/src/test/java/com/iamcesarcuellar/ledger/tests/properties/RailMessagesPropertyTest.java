package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailMessages;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.testing.Property;
import java.time.Instant;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The rail's messages (ADR 39): for any valid data, what one side writes the other reads back as the same data —
 * the transfer the rail delivers (pacs.008), the ledger's answer and the rail's notice (pacs.002), the ledger's return
 * (pacs.004) and its status query (pacs.028); and any malformed input is read as nothing, never as an exception.
 */
@Tag("unit")
@Tag("properties")
class RailMessagesPropertyTest {

    record Transfer(
            String messageId,
            String transactionId,
            String endToEndId,
            long amount,
            Instant acceptedAt,
            String debtorName,
            String debtorAccount,
            String creditorName,
            String creditorAccount,
            String keyType,
            String keyValue,
            String reference) {}

    @Test
    void aTransferTheRailDeliversIsReadAsItWasWritten() {
        Property.of("pacs.008 written by the rail, read by the ledger", RailMessagesPropertyTest::transfer)
                .cases(500, 5000)
                .check(transfer -> {
                    byte[] bytes = Messages.transfer(
                            new Messages.Delivery(
                                    transfer.messageId(),
                                    transfer.transactionId(),
                                    transfer.endToEndId(),
                                    transfer.amount(),
                                    "COP",
                                    transfer.acceptedAt(),
                                    transfer.debtorName(),
                                    transfer.debtorAccount(),
                                    "900001",
                                    "100042",
                                    transfer.creditorName(),
                                    transfer.creditorAccount(),
                                    transfer.keyType(),
                                    transfer.keyValue(),
                                    transfer.reference()),
                            transfer.acceptedAt());
                    RailMessages.Transfer read = RailMessages.readTransfer(bytes);
                    assertThat(read).isNotNull();
                    assertThat(read.messageId()).isEqualTo(transfer.messageId());
                    assertThat(read.transactionId()).isEqualTo(transfer.transactionId());
                    assertThat(read.endToEndId()).isEqualTo(transfer.endToEndId());
                    assertThat(RailMessages.minorUnits(read.amount())).isEqualTo(transfer.amount());
                    assertThat(read.currency()).isEqualTo("COP");
                    assertThat(read.acceptedAt()).isEqualTo(transfer.acceptedAt());
                    assertThat(read.debtorName()).isEqualTo(transfer.debtorName());
                    assertThat(read.debtorAccount()).isEqualTo(transfer.debtorAccount());
                    assertThat(read.debtorAgent()).isEqualTo("900001");
                    assertThat(read.creditorAgent()).isEqualTo("100042");
                    assertThat(read.creditorAccount()).isEqualTo(transfer.creditorAccount());
                    assertThat(read.keyType()).isEqualTo(transfer.keyType());
                    assertThat(read.keyValue()).isEqualTo(transfer.keyValue());
                    assertThat(read.reference()).isEqualTo(transfer.reference());
                    assertThat(RailMessages.readTransfer(Messages.transfer(
                                            new Messages.Delivery(
                                                    transfer.messageId(),
                                                    transfer.transactionId(),
                                                    transfer.endToEndId(),
                                                    transfer.amount(),
                                                    "COP",
                                                    transfer.acceptedAt(),
                                                    transfer.debtorName(),
                                                    transfer.debtorAccount(),
                                                    "900001",
                                                    "100042",
                                                    transfer.creditorName(),
                                                    transfer.creditorAccount(),
                                                    transfer.keyType(),
                                                    transfer.keyValue(),
                                                    transfer.reference()),
                                            transfer.acceptedAt().plusSeconds(1)))
                                    .fingerprint())
                            .as("the fingerprint leaves out the message's own instant")
                            .isEqualTo(read.fingerprint());
                });
    }

    @Test
    void theLedgersAnswerAndTheRailsNoticeAreReadAsTheyWereWritten() {
        Property.of("pacs.002 both ways", random -> new Object[] {
                    transfer(random),
                    random.nextBoolean(),
                    Property.pick(random, List.of("AC03", "AC04", "AM02", "AM03", "AM05", "MS03")),
                    Property.pick(random, List.of("ACSC", "RJCT", "PDNG")),
                    MessageText.instant(random)
                })
                .cases(500, 5000)
                .check(values -> {
                    Transfer transfer = (Transfer) values[0];
                    boolean accepted = (boolean) values[1];
                    String reason = (String) values[2];
                    RailMessages.Transfer read = RailMessages.readTransfer(Messages.transfer(
                            new Messages.Delivery(
                                    transfer.messageId(),
                                    transfer.transactionId(),
                                    transfer.endToEndId(),
                                    transfer.amount(),
                                    "COP",
                                    transfer.acceptedAt(),
                                    transfer.debtorName(),
                                    transfer.debtorAccount(),
                                    "900001",
                                    "100042",
                                    transfer.creditorName(),
                                    transfer.creditorAccount(),
                                    transfer.keyType(),
                                    transfer.keyValue(),
                                    transfer.reference()),
                            transfer.acceptedAt()));
                    Messages.Status answer = Messages.readStatus(RailMessages.transferAnswer(
                            "ANS" + transfer.messageId(), transfer.acceptedAt(), read, accepted, reason));
                    assertThat(answer.originalMessageId()).isEqualTo(transfer.messageId());
                    assertThat(answer.transactionId()).isEqualTo(transfer.transactionId());
                    assertThat(answer.status()).isEqualTo(accepted ? "ACCP" : "RJCT");
                    assertThat(answer.reason()).isEqualTo(accepted ? null : reason);
                    String status = (String) values[3];
                    Instant settledAt = (Instant) values[4];
                    RailMessages.StatusReport notice = RailMessages.readStatusReport(Messages.status(
                            "STS" + transfer.messageId(),
                            settledAt,
                            transfer.messageId(),
                            "pacs.008.001.08",
                            transfer.endToEndId(),
                            transfer.transactionId(),
                            status,
                            status.equals("RJCT") ? reason : null,
                            status.equals("ACSC") ? settledAt : null));
                    assertThat(notice.originalMessageId()).isEqualTo(transfer.messageId());
                    assertThat(notice.originalMessageName()).isEqualTo("pacs.008.001.08");
                    assertThat(notice.transactionId()).isEqualTo(transfer.transactionId());
                    assertThat(notice.status()).isEqualTo(status);
                    assertThat(notice.reason()).isEqualTo(status.equals("RJCT") ? reason : null);
                    assertThat(notice.settledAt()).isEqualTo(status.equals("ACSC") ? settledAt : null);
                });
    }

    @Test
    void theLedgersReturnAndStatusQueryAreReadAsTheyWereWritten() {
        Property.of(
                        "pacs.004 and pacs.028 written by the ledger, read by the rail",
                        random -> new ReturnOrder(
                                MessageText.id(random),
                                MessageText.id(random),
                                MessageText.id(random),
                                MessageText.id(random),
                                MessageText.id(random),
                                Property.between(random, 1L, 999_999_999_999_999L),
                                "COP",
                                Property.pick(random, List.of("MD06", "FOCR", "DUPL", "FRAD", "AC04", "CUST"))))
                .cases(500, 5000)
                .check(order -> {
                    Messages.Return read = Messages.readReturn(RailMessages.paymentReturn(Instant.EPOCH, order));
                    assertThat(read.messageId()).isEqualTo(order.messageId());
                    assertThat(read.returnId()).isEqualTo(order.returnId());
                    assertThat(read.originalMessageId()).isEqualTo(order.transferMessageId());
                    assertThat(read.originalTransactionId()).isEqualTo(order.transactionId());
                    assertThat(read.endToEndId()).isEqualTo(order.endToEndId());
                    assertThat(Messages.minorUnits(read.amount())).isEqualTo(order.amount());
                    assertThat(read.currency()).isEqualTo(order.currency());
                    assertThat(read.reason()).isEqualTo(order.reason());
                    Messages.StatusQuery query = Messages.readStatusQuery(RailMessages.statusRequest(
                            "Q" + order.messageId(),
                            Instant.EPOCH,
                            order.messageId(),
                            "pacs.004.001.09",
                            order.transactionId()));
                    assertThat(query.messageId()).isEqualTo("Q" + order.messageId());
                    assertThat(query.originalMessageId()).isEqualTo(order.messageId());
                    assertThat(query.originalMessageName()).isEqualTo("pacs.004.001.09");
                    assertThat(query.transactionId()).isEqualTo(order.transactionId());
                });
    }

    @Test
    void aMalformedMessageIsReadAsNothingNeverAsAnException() {
        Property.of("malformed messages of the rail", random -> {
                    Transfer transfer = transfer(random);
                    byte[] valid = Messages.transfer(
                            new Messages.Delivery(
                                    transfer.messageId(),
                                    transfer.transactionId(),
                                    transfer.endToEndId(),
                                    transfer.amount(),
                                    "COP",
                                    transfer.acceptedAt(),
                                    transfer.debtorName(),
                                    transfer.debtorAccount(),
                                    "900001",
                                    "100042",
                                    transfer.creditorName(),
                                    transfer.creditorAccount(),
                                    transfer.keyType(),
                                    transfer.keyValue(),
                                    transfer.reference()),
                            transfer.acceptedAt());
                    return MessageText.malformed(random, valid);
                })
                .cases(500, 5000)
                .invalidWhen(bytes -> true)
                .check(bytes -> {
                    assertThatCode(() -> RailMessages.readTransfer(bytes)).doesNotThrowAnyException();
                    assertThatCode(() -> RailMessages.readStatusReport(bytes)).doesNotThrowAnyException();
                    assertThatCode(() -> Messages.readStatus(bytes)).doesNotThrowAnyException();
                    assertThatCode(() -> Messages.readReturn(bytes)).doesNotThrowAnyException();
                    assertThatCode(() -> Messages.readStatusQuery(bytes)).doesNotThrowAnyException();
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    if (text.contains("<!DOCTYPE")) {
                        assertThat(RailMessages.readTransfer(bytes))
                                .as("a document type is refused, never expanded")
                                .isNull();
                    }
                });
    }

    private static Transfer transfer(SplittableRandom random) {
        return new Transfer(
                MessageText.id(random),
                MessageText.id(random),
                MessageText.id(random),
                Property.between(random, 1L, 999_999_999_999_999L),
                MessageText.instant(random),
                MessageText.name(random),
                MessageText.digits(random, 1 + random.nextInt(22)),
                MessageText.name(random),
                MessageText.digits(random, 1 + random.nextInt(22)),
                Property.pick(random, List.of("document", "mobile", "email", "alphanumeric", "merchant_code")),
                "399" + MessageText.digits(random, 7),
                random.nextBoolean() ? null : MessageText.id(random));
    }
}

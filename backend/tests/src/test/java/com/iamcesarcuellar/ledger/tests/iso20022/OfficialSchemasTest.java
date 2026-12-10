package com.iamcesarcuellar.ledger.tests.iso20022;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailMessages;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.payouts.bank.simulator.BatchFileExample;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * The messages of the simulated rail and the bank's and settlement's files against the official ISO 20022 schemas (ADR
 * 145): one example of each, written by the code that writes it in the services (and one more where a writer has
 * another branch), validated with the JDK's validator against the schema of its exact version. The schemas are not in
 * the repository: a person downloads them, since the official archive refuses automated downloads, and make
 * test-iso20022 takes them from that folder (ISO20022_SCHEMAS, ADR 153); this test reads them from the folder it is
 * given. Every example is left in target/iso20022/examples.
 */
@Tag("iso20022")
class OfficialSchemasTest {

    private static final Path SCHEMAS =
            Path.of(System.getProperty("ledger.tests.iso20022.schemas", "target/iso20022/schemas"));
    private static final Path OUT = Path.of("target/iso20022");
    private static final Instant NOW = Instant.parse("2026-11-27T15:04:05.123Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 27);

    /** One example: the message's exact version, who writes it, and its bytes. */
    record Example(String message, String writer, byte[] bytes) {}

    @Test
    void everyMessageTheLedgerTheRailAndTheBankWriteIsValidAgainstItsOfficialSchema() throws IOException {
        Map<String, Example> examples = examples();
        Files.createDirectories(OUT.resolve("examples"));
        List<String> summary = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        Map<String, Schema> schemas = new LinkedHashMap<>();
        for (Map.Entry<String, Example> entry : examples.entrySet()) {
            Example example = entry.getValue();
            Files.write(OUT.resolve("examples").resolve(entry.getKey() + ".xml"), example.bytes());
            Schema schema = schemas.computeIfAbsent(example.message(), OfficialSchemasTest::schema);
            List<String> errors = validate(schema, example.bytes());
            if (errors.isEmpty()) {
                summary.add("  " + entry.getKey() + " (" + example.message() + ", " + example.writer() + "): valid");
            } else {
                summary.add("  " + entry.getKey() + " (" + example.message() + ", " + example.writer() + "): "
                        + errors.size() + " errors");
                errors.forEach(error -> failures.add(entry.getKey() + ": " + error));
            }
        }
        summary.addFirst("ISO 20022: " + examples.size() + " examples of " + schemas.size()
                + " messages validated against their official schemas, from " + SCHEMAS);
        Files.write(OUT.resolve("summary.txt"), summary);
        summary.forEach(System.out::println);
        assertThat(failures)
                .as("what the official schemas refuse in the examples (target/iso20022/examples)")
                .isEmpty();
    }

    /** One example of each message, by the services' own writers, with synthetic values. */
    private static Map<String, Example> examples() {
        Map<String, Example> examples = new LinkedHashMap<>();
        Messages.Delivery delivery = new Messages.Delivery(
                "MSG20261127A1B2C3D4E5F6",
                "TX20261127A1B2C3D4E5F6",
                "E2E20261127A1B2C3D4E5F6",
                1_234_567,
                "COP",
                NOW,
                "Synthetic payer",
                "0000000001",
                "900001",
                "100042",
                "Synthetic merchant",
                "0000000002",
                "mobile",
                "3995550201",
                "Order 42");
        byte[] transfer = Messages.transfer(delivery, NOW);
        examples.put("transfer", new Example(Messages.PACS_008, "the rail", transfer));
        RailMessages.Transfer read = RailMessages.readTransfer(transfer);
        assertThat(read)
                .as("the ledger reads the transfer it validates the answer of")
                .isNotNull();
        examples.put(
                "transfer-accepted",
                new Example(
                        Messages.PACS_002,
                        "the ledger",
                        RailMessages.transferAnswer("ANS20261127A1B2C3D4E5F6", NOW, read, true, null)));
        examples.put(
                "transfer-rejected",
                new Example(
                        Messages.PACS_002,
                        "the ledger",
                        RailMessages.transferAnswer("ANS20261127A1B2C3D4E5F7", NOW, read, false, "AC04")));
        examples.put(
                "transfer-settled",
                new Example(
                        Messages.PACS_002,
                        "the rail",
                        Messages.status(
                                "STS20261127A1B2C3D4E5F6",
                                NOW,
                                delivery.messageId(),
                                Messages.PACS_008,
                                delivery.endToEndId(),
                                delivery.transactionId(),
                                "ACSC",
                                null,
                                NOW)));
        examples.put(
                "transfer-refused",
                new Example(
                        Messages.PACS_002,
                        "the rail",
                        Messages.status(
                                "STS20261127A1B2C3D4E5F7",
                                NOW,
                                delivery.messageId(),
                                Messages.PACS_008,
                                delivery.endToEndId(),
                                delivery.transactionId(),
                                "RJCT",
                                "AM05",
                                null)));
        ReturnOrder order = new ReturnOrder(
                "RTR20261127A1B2C3D4E5F6",
                "RID20261127A1B2C3D4E5F6",
                delivery.transactionId(),
                delivery.messageId(),
                delivery.endToEndId(),
                1_234_567,
                "COP",
                ReturnReason.REQUESTED_BY_HOLDER.code());
        examples.put("return", new Example(Messages.PACS_004, "the ledger", RailMessages.paymentReturn(NOW, order)));
        examples.put(
                "status-request",
                new Example(
                        Messages.PACS_028,
                        "the ledger",
                        RailMessages.statusRequest(
                                "REQ20261127A1B2C3D4E5F6",
                                NOW,
                                delivery.messageId(),
                                Messages.PACS_008,
                                delivery.transactionId())));

        PayoutBank.BatchToPay batch = new PayoutBank.BatchToPay(
                "BAT20261127A1B2C3D4E5F6",
                7,
                "100042",
                NOW,
                DAY,
                "COP",
                350_000,
                List.of(
                        new PayoutBank.PayoutToPay(
                                UUID.fromString("01a23348-8cc1-75e4-8051-ebbe461052f1"),
                                1,
                                150_000,
                                "9001",
                                BankAccountType.SAVINGS,
                                "123456789",
                                "Synthetic holder one",
                                DocumentType.CC,
                                "9990001001"),
                        new PayoutBank.PayoutToPay(
                                UUID.fromString("01a23348-8cc3-7150-bbe2-bf477b55d522"),
                                2,
                                200_000,
                                "9002",
                                BankAccountType.CHECKING,
                                "987654321",
                                "Synthetic holder two",
                                DocumentType.CC,
                                "9990001002")));
        byte[] batchFile = BatchFileExample.write(batch);
        examples.put("batch", new Example(BankMessages.PAIN_001, "the ledger", batchFile));
        BankMessages.Batch received = BankMessages.readBatch(batchFile);
        assertThat(received).as("the bank reads the batch it answers").isNotNull();
        examples.put(
                "batch-status",
                new Example(
                        BankMessages.PAIN_002,
                        "the bank",
                        BankMessages.statusReport(
                                "PSR20261127A1B2C3D4E5F6",
                                NOW,
                                received.messageId(),
                                received.paymentInfoId(),
                                2,
                                350_000,
                                List.of(
                                        new BankMessages.Decision(
                                                received.transactions().get(0).instructionId(),
                                                received.transactions().get(0).endToEndId(),
                                                true,
                                                null,
                                                150_000),
                                        new BankMessages.Decision(
                                                received.transactions().get(1).instructionId(),
                                                received.transactions().get(1).endToEndId(),
                                                false,
                                                "AC01",
                                                200_000)))));
        examples.put(
                "batch-returns",
                new Example(
                        BankMessages.CAMT_054,
                        "the bank",
                        BankMessages.returnNotice(
                                "NTF20261127A1B2C3D4E5F6",
                                NOW,
                                "0000000100042",
                                DAY,
                                List.of(new BankMessages.Returned(
                                        received.transactions().get(0).instructionId(),
                                        received.transactions().get(0).endToEndId(),
                                        150_000,
                                        "AC04")))));

        examples.put(
                "settlement",
                new Example(
                        StatementMessages.CAMT_053,
                        "the rail",
                        StatementMessages.statement(
                                new StatementMessages.Header(
                                        "STM20261127A1B2C3D4E5F6",
                                        "100042",
                                        3,
                                        DAY,
                                        NOW.minusSeconds(86_400),
                                        NOW,
                                        5_000_000,
                                        6_234_567 - 300_000,
                                        1,
                                        1_234_567,
                                        1,
                                        300_000),
                                List.of(
                                        new StatementMessages.Line(
                                                1,
                                                "transfer",
                                                "credit",
                                                1_234_567,
                                                DAY,
                                                NOW,
                                                "TX20261127A1B2C3D4E5F6",
                                                delivery.endToEndId(),
                                                null),
                                        new StatementMessages.Line(
                                                2,
                                                "return",
                                                "debit",
                                                300_000,
                                                DAY,
                                                NOW,
                                                "RID20261127A1B2C3D4E5F8",
                                                "E2E20261127A1B2C3D4E5F8",
                                                "TX20261127A1B2C3D4E5F8")))));
        return examples;
    }

    /** The official schema of one message, found by its file name in the folder of schemas. */
    private static Schema schema(String message) {
        Path file;
        try (Stream<Path> files = Files.exists(SCHEMAS) ? Files.walk(SCHEMAS) : Stream.empty()) {
            file = files.filter(path -> path.getFileName()
                            .toString()
                            .toLowerCase(Locale.ROOT)
                            .equals(message + ".xsd"))
                    .findFirst()
                    .orElse(null);
        } catch (IOException unreadable) {
            throw new IllegalStateException("The folder of schemas " + SCHEMAS + " could not be read", unreadable);
        }
        assertThat(file)
                .as("the official schema " + message + ".xsd in " + SCHEMAS
                        + " (make test-iso20022 downloads it, or takes it from ISO20022_SCHEMAS: docs/testing.md)")
                .isNotNull();
        try {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file");
            return factory.newSchema(file.toFile());
        } catch (SAXException unreadable) {
            throw new IllegalStateException("The schema " + file + " could not be read as a schema", unreadable);
        }
    }

    /** What the schema refuses in a message, with its line and column; empty when it is valid. */
    private static List<String> validate(Schema schema, byte[] message) throws IOException {
        List<String> errors = new ArrayList<>();
        Validator validator = schema.newValidator();
        try {
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            validator.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(SAXParseException warning) {
                    // A warning of the validator is not a refusal of the schema.
                }

                @Override
                public void error(SAXParseException error) {
                    errors.add("line " + error.getLineNumber() + ", column " + error.getColumnNumber() + ": "
                            + error.getMessage());
                }

                @Override
                public void fatalError(SAXParseException error) {
                    error(error);
                }
            });
            validator.validate(new StreamSource(new ByteArrayInputStream(message)));
        } catch (SAXException refused) {
            if (errors.isEmpty()) {
                errors.add(refused.getMessage());
            }
        }
        return errors;
    }
}

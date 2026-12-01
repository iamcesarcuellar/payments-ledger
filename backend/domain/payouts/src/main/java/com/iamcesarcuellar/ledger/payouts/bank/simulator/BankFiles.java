package com.iamcesarcuellar.ledger.payouts.bank.simulator;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payments.rail.simulator.Xml;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BankAnswers;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BatchFile;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BatchToPay;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.PayoutToPay;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.TransactionAnswer;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The files the ledger exchanges with the simulated bank, in XML with the structure of ISO 20022, written and read by
 * this repository's own code from the public definitions, without a schema file (ADR 39, 67): the batch is a
 * pain.001.001.09 (CustomerCreditTransferInitiation), the bank's status report a pain.002.001.10
 * (CustomerPaymentStatusReport) and the return of a payout already paid a camt.054.001.08
 * (BankToCustomerDebitCreditNotification). In the reports ACSC is paid and RJCT is rejected. Amounts travel in major
 * units with two decimals, the minor unit of COP. The ledger writes only the batch and reads only what it needs of the
 * other two; the parser refuses document type declarations and external entities.
 */
final class BankFiles {

    static final String PAIN_001 = "pain.001.001.09";
    static final String PAIN_002 = "pain.002.001.10";
    static final String CAMT_054 = "camt.054.001.08";
    static final String MEDIA_TYPE = "application/xml";
    /** The scheme of the simulator's own identifiers for its clients and for itself. */
    static final String CLIENT_SCHEME = "SIMULATED-BANK-CLIENT";

    static final String BANK_ID = "SIMULATED-BANK";

    private BankFiles() {}

    static String namespace(String message) {
        return "urn:iso:std:iso:20022:tech:xsd:" + message;
    }

    /**
     * The pain.001 of a batch: one payment information block with the batch's count and control sum and, per payout in
     * order, its identifier (the end-to-end identifier is the payout's, without hyphens), its amount, the destination
     * bank, the holder and the account. Nothing in it depends on when it is written.
     */
    static BatchFile batch(BatchToPay batch) {
        String count = Integer.toString(batch.payouts().size());
        String sum = amount(batch.controlSum());
        Xml.Writer xml = new Xml.Writer(namespace(PAIN_001))
                .open("CstmrCdtTrfInitn")
                .open("GrpHdr")
                .leaf("MsgId", batch.messageId())
                .leaf("CreDtTm", dateTime(batch.closedAt()))
                .leaf("NbOfTxs", count)
                .leaf("CtrlSum", sum)
                .open("InitgPty");
        client(xml, batch.participantId());
        xml.close()
                .close()
                .open("PmtInf")
                .leaf("PmtInfId", paymentInformationId(batch.number()))
                .leaf("PmtMtd", "TRF")
                .leaf("NbOfTxs", count)
                .leaf("CtrlSum", sum)
                .open("ReqdExctnDt")
                .leaf("Dt", batch.requestedDate().toString())
                .close()
                .open("Dbtr");
        client(xml, batch.participantId());
        xml.close()
                .open("DbtrAcct")
                .open("Id")
                .open("Othr")
                .leaf("Id", batch.participantId())
                .open("SchmeNm")
                .leaf("Prtry", CLIENT_SCHEME)
                .close()
                .close()
                .close()
                .close()
                .open("DbtrAgt")
                .open("FinInstnId")
                .open("Othr")
                .leaf("Id", BANK_ID)
                .close()
                .close()
                .close();
        for (PayoutToPay payout : batch.payouts()) {
            String endToEnd = endToEndId(payout);
            xml.open("CdtTrfTxInf")
                    .open("PmtId")
                    .leaf("InstrId", batch.number() + "-" + payout.position())
                    .leaf("EndToEndId", endToEnd)
                    .close()
                    .open("Amt")
                    .leaf("InstdAmt", "Ccy", batch.currency(), amount(payout.amount()))
                    .close()
                    .open("CdtrAgt")
                    .open("FinInstnId")
                    .open("ClrSysMmbId")
                    .leaf("MmbId", payout.bankCode())
                    .close()
                    .close()
                    .close()
                    .open("Cdtr")
                    .leaf("Nm", payout.holderName())
                    .open("Id");
            boolean organization = payout.documentType() == DocumentType.NIT;
            xml.open(organization ? "OrgId" : "PrvtId")
                    .open("Othr")
                    .leaf("Id", payout.documentNumber())
                    .open("SchmeNm")
                    .leaf("Prtry", payout.documentType().name())
                    .close()
                    .close()
                    .close();
            xml.close()
                    .close()
                    .open("CdtrAcct")
                    .open("Id")
                    .open("Othr")
                    .leaf("Id", payout.accountNumber())
                    .close()
                    .close()
                    .open("Tp")
                    .leaf("Cd", payout.accountType() == BankAccountType.SAVINGS ? "SVGS" : "CACC")
                    .close()
                    .close()
                    .open("RmtInf")
                    .leaf("Ustrd", "Payout " + endToEnd)
                    .close()
                    .close();
        }
        return new BatchFile(batch.messageId(), fileName(batch), PAIN_001, xml.bytes());
    }

    /** A status report or a return notice, or null when the bytes are neither. */
    static BankAnswers read(String type, byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null) {
            return null;
        }
        if (PAIN_002.equals(type) && namespace(PAIN_002).equals(document.getNamespaceURI())) {
            return report(document);
        }
        if (CAMT_054.equals(type) && namespace(CAMT_054).equals(document.getNamespaceURI())) {
            return notice(document);
        }
        return null;
    }

    private static BankAnswers report(Element document) {
        Element message = Xml.child(document, "CstmrPmtStsRpt");
        String messageId = Xml.text(message, "GrpHdr", "MsgId");
        String original = Xml.text(message, "OrgnlGrpInfAndSts", "OrgnlMsgId");
        if (messageId == null || original == null) {
            return null;
        }
        List<TransactionAnswer> answers = new ArrayList<>();
        for (Element information : children(message, "OrgnlPmtInfAndSts")) {
            for (Element transaction : children(information, "TxInfAndSts")) {
                String endToEnd = Xml.text(transaction, "OrgnlEndToEndId");
                String status = Xml.text(transaction, "TxSts");
                if (endToEnd == null || !("ACSC".equals(status) || "RJCT".equals(status))) {
                    return null;
                }
                boolean paid = "ACSC".equals(status);
                String reason = Xml.text(transaction, "StsRsnInf", "Rsn", "Cd");
                answers.add(new TransactionAnswer(
                        answers.size() + 1,
                        endToEnd,
                        paid ? TransactionAnswer.Answer.PAID : TransactionAnswer.Answer.REJECTED,
                        paid ? null : BankReason.fromCodeOrOther(reason),
                        null));
            }
        }
        return new BankAnswers(BankAnswers.Kind.STATUS_REPORT, messageId, original, answers);
    }

    private static BankAnswers notice(Element document) {
        Element message = Xml.child(document, "BkToCstmrDbtCdtNtfctn");
        String messageId = Xml.text(message, "GrpHdr", "MsgId");
        if (messageId == null) {
            return null;
        }
        List<TransactionAnswer> answers = new ArrayList<>();
        for (Element notification : children(message, "Ntfctn")) {
            for (Element entry : children(notification, "Ntry")) {
                for (Element details : children(entry, "NtryDtls")) {
                    for (Element transaction : children(details, "TxDtls")) {
                        String endToEnd = Xml.text(transaction, "Refs", "EndToEndId");
                        if (endToEnd == null) {
                            return null;
                        }
                        String reason = Xml.text(transaction, "RtrInf", "Rsn", "Cd");
                        answers.add(new TransactionAnswer(
                                answers.size() + 1,
                                endToEnd,
                                TransactionAnswer.Answer.RETURNED,
                                BankReason.fromCodeOrOther(reason),
                                minorUnits(Xml.text(transaction, "Amt"))));
                    }
                }
            }
        }
        return new BankAnswers(BankAnswers.Kind.RETURN_NOTICE, messageId, null, answers);
    }

    /** The end-to-end identifier of a payout: its identifier without hyphens, 32 characters. */
    static String endToEndId(PayoutToPay payout) {
        return payout.payoutId().toString().replace("-", "");
    }

    static String paymentInformationId(int number) {
        return String.format(Locale.ROOT, "BATCH-%06d", number);
    }

    static String fileName(BatchToPay batch) {
        return String.format(
                Locale.ROOT,
                "payouts-%06d-%s.xml",
                batch.number(),
                batch.requestedDate().toString().replace("-", ""));
    }

    /** The bank's client, identified by its participant of the simulator. */
    private static void client(Xml.Writer xml, String participantId) {
        xml.open("Id")
                .open("OrgId")
                .open("Othr")
                .leaf("Id", participantId)
                .open("SchmeNm")
                .leaf("Prtry", CLIENT_SCHEME)
                .close()
                .close()
                .close()
                .close();
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> found = new ArrayList<>();
        if (parent == null) {
            return found;
        }
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && name.equals(element.getLocalName())) {
                found.add(element);
            }
        }
        return found;
    }

    static String amount(long minor) {
        return BigDecimal.valueOf(minor, 2).toPlainString();
    }

    private static Long minorUnits(String amount) {
        if (amount == null || !amount.matches("[0-9]{1,18}(\\.[0-9]{1,2})?")) {
            return null;
        }
        try {
            return new BigDecimal(amount).movePointRight(2).longValueExact();
        } catch (ArithmeticException tooLarge) {
            return null;
        }
    }

    private static String dateTime(Instant instant) {
        return DateTimeFormatter.ISO_INSTANT.format(instant.truncatedTo(ChronoUnit.MILLIS));
    }
}

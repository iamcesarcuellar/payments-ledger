package com.iamcesarcuellar.ledger.simulator.bank;

import com.iamcesarcuellar.ledger.simulator.messages.Xml;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The simulated bank's files, in XML with the structure of ISO 20022, written and read by the simulator's own code
 * from the public definitions, without a schema file (ADR 39, 67): it reads the client's batch, a pain.001.001.09
 * (CustomerCreditTransferInitiation), and writes the batch's status report, a pain.002.001.10
 * (CustomerPaymentStatusReport), and the notice of payouts it returns after paying them, a camt.054.001.08
 * (BankToCustomerDebitCreditNotification). In the reports ACSC is paid and RJCT is rejected. Amounts travel in major
 * units with two decimals, the minor unit of COP. Parsing refuses document type declarations and external entities.
 */
public final class BankMessages {

    public static final String PAIN_001 = "pain.001.001.09";
    public static final String PAIN_002 = "pain.002.001.10";
    public static final String CAMT_054 = "camt.054.001.08";
    public static final String MEDIA_TYPE = "application/xml";

    /** A batch as the bank reads it: its message, its payment information, its declared figures and its transactions. */
    public record Batch(
            String messageId,
            String paymentInfoId,
            int declaredCount,
            long declaredSum,
            String currency,
            List<Transaction> transactions) {}

    /** One transaction of a batch, in the order of the file. */
    public record Transaction(
            int position,
            String instructionId,
            String endToEndId,
            long amount,
            String currency,
            String bankCode,
            String accountType,
            String accountNumber,
            String creditorName,
            String creditorId) {}

    /** One decided transaction, for a status report: ACSC (paid) or RJCT with its reason. */
    public record Decision(String instructionId, String endToEndId, boolean paid, String reason, long amount) {}

    /** One returned transaction, for a notice. */
    public record Returned(String instructionId, String endToEndId, long amount, String reason) {}

    private BankMessages() {}

    static String namespace(String message) {
        return "urn:iso:std:iso:20022:tech:xsd:" + message;
    }

    /**
     * A batch, or null when the bytes are not a pain.001 the bank can read: one or more transactions in COP with a
     * positive amount of at most two decimals, a creditor bank, an account and a name, no end-to-end identifier twice,
     * and a declared count and control sum that match its transactions.
     */
    public static Batch readBatch(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PAIN_001).equals(document.getNamespaceURI())) {
            return null;
        }
        Element message = Xml.child(document, "CstmrCdtTrfInitn");
        String messageId = Xml.text(message, "GrpHdr", "MsgId");
        Long declaredSum = minorUnits(Xml.text(message, "GrpHdr", "CtrlSum"));
        Integer declaredCount = integer(Xml.text(message, "GrpHdr", "NbOfTxs"));
        if (messageId == null || messageId.length() > 35 || declaredSum == null || declaredCount == null) {
            return null;
        }
        List<Transaction> transactions = new ArrayList<>();
        Set<String> endToEnds = new HashSet<>();
        String paymentInfoId = null;
        for (Element information : children(message, "PmtInf")) {
            paymentInfoId = paymentInfoId == null ? Xml.text(information, "PmtInfId") : paymentInfoId;
            for (Element transaction : children(information, "CdtTrfTxInf")) {
                Element amountElement = Xml.at(transaction, "Amt", "InstdAmt");
                Long amount = amountElement == null
                        ? null
                        : minorUnits(amountElement.getTextContent().strip());
                String currency = amountElement == null ? null : amountElement.getAttribute("Ccy");
                String endToEnd = Xml.text(transaction, "PmtId", "EndToEndId");
                String bankCode = Xml.text(transaction, "CdtrAgt", "FinInstnId", "ClrSysMmbId", "MmbId");
                String accountNumber = Xml.text(transaction, "CdtrAcct", "Id", "Othr", "Id");
                String name = Xml.text(transaction, "Cdtr", "Nm");
                if (amount == null
                        || amount < 1
                        || !"COP".equals(currency)
                        || endToEnd == null
                        || !endToEnds.add(endToEnd)
                        || bankCode == null
                        || accountNumber == null
                        || name == null) {
                    return null;
                }
                String creditorId = Xml.text(transaction, "Cdtr", "Id", "PrvtId", "Othr", "Id");
                if (creditorId == null) {
                    creditorId = Xml.text(transaction, "Cdtr", "Id", "OrgId", "Othr", "Id");
                }
                transactions.add(new Transaction(
                        transactions.size() + 1,
                        Xml.text(transaction, "PmtId", "InstrId"),
                        endToEnd,
                        amount,
                        currency,
                        bankCode,
                        Xml.text(transaction, "CdtrAcct", "Tp", "Cd"),
                        accountNumber,
                        name,
                        creditorId));
            }
        }
        long sum = 0;
        for (Transaction transaction : transactions) {
            sum = Math.addExact(sum, transaction.amount());
        }
        if (transactions.isEmpty()
                || transactions.size() != declaredCount
                || sum != declaredSum
                || paymentInfoId == null) {
            return null;
        }
        return new Batch(messageId, paymentInfoId, declaredCount, declaredSum, "COP", transactions);
    }

    /** The pain.002 of a decided batch: one status per transaction, in the order of the batch. */
    public static byte[] statusReport(
            String messageId,
            Instant now,
            String originalMessageId,
            String paymentInfoId,
            int count,
            long controlSum,
            List<Decision> decisions) {
        Xml.Writer xml = new Xml.Writer(namespace(PAIN_002))
                .open("CstmrPmtStsRpt")
                .open("GrpHdr")
                .leaf("MsgId", messageId)
                .leaf("CreDtTm", dateTime(now))
                .close()
                .open("OrgnlGrpInfAndSts")
                .leaf("OrgnlMsgId", originalMessageId)
                .leaf("OrgnlMsgNmId", PAIN_001)
                .leaf("OrgnlNbOfTxs", Integer.toString(count))
                .leaf("OrgnlCtrlSum", amount(controlSum))
                .close()
                .open("OrgnlPmtInfAndSts")
                .leaf("OrgnlPmtInfId", paymentInfoId);
        for (Decision decision : decisions) {
            xml.open("TxInfAndSts")
                    .leaf("OrgnlInstrId", decision.instructionId())
                    .leaf("OrgnlEndToEndId", decision.endToEndId())
                    .leaf("TxSts", decision.paid() ? "ACSC" : "RJCT");
            if (!decision.paid()) {
                xml.open("StsRsnInf")
                        .open("Rsn")
                        .leaf("Cd", decision.reason())
                        .close()
                        .close();
            }
            xml.leaf("AccptncDtTm", dateTime(now))
                    .open("OrgnlTxRef")
                    .open("Amt")
                    .leaf("InstdAmt", "Ccy", "COP", amount(decision.amount()))
                    .close()
                    .close()
                    .close();
        }
        return xml.bytes();
    }

    /** The camt.054 of the payouts returned to one client at a close: one credit entry per returned transaction. */
    public static byte[] returnNotice(
            String messageId, Instant now, String accountNumber, LocalDate bookingDate, List<Returned> returned) {
        Xml.Writer xml = new Xml.Writer(namespace(CAMT_054))
                .open("BkToCstmrDbtCdtNtfctn")
                .open("GrpHdr")
                .leaf("MsgId", messageId)
                .leaf("CreDtTm", dateTime(now))
                .close()
                .open("Ntfctn")
                .leaf("Id", messageId)
                .leaf("CreDtTm", dateTime(now))
                .open("Acct")
                .open("Id")
                .open("Othr")
                .leaf("Id", accountNumber)
                .close()
                .close()
                .leaf("Ccy", "COP")
                .close();
        for (Returned item : returned) {
            xml.open("Ntry")
                    .leaf("Amt", "Ccy", "COP", amount(item.amount()))
                    .leaf("CdtDbtInd", "CRDT")
                    .open("Sts")
                    .leaf("Cd", "BOOK")
                    .close()
                    .open("BookgDt")
                    .leaf("Dt", bookingDate.toString())
                    .close()
                    .open("BkTxCd")
                    .open("Prtry")
                    .leaf("Cd", "PAYOUT-RETURN")
                    .leaf("Issr", "SIMULATED-BANK")
                    .close()
                    .close()
                    .open("NtryDtls")
                    .open("TxDtls")
                    .open("Refs")
                    .leaf("InstrId", item.instructionId())
                    .leaf("EndToEndId", item.endToEndId())
                    .close()
                    .leaf("Amt", "Ccy", "COP", amount(item.amount()))
                    .leaf("CdtDbtInd", "CRDT")
                    .open("RtrInf")
                    .open("Rsn")
                    .leaf("Cd", item.reason())
                    .close()
                    .close()
                    .close()
                    .close()
                    .close();
        }
        return xml.bytes();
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

    static Long minorUnits(String amount) {
        if (amount == null || !amount.matches("[0-9]{1,18}(\\.[0-9]{1,2})?")) {
            return null;
        }
        try {
            return new BigDecimal(amount).movePointRight(2).longValueExact();
        } catch (ArithmeticException tooLarge) {
            return null;
        }
    }

    private static Integer integer(String text) {
        if (text == null || !text.matches("[0-9]{1,9}")) {
            return null;
        }
        return Integer.parseInt(text);
    }

    private static String dateTime(Instant instant) {
        return DateTimeFormatter.ISO_INSTANT.format(instant.truncatedTo(ChronoUnit.MILLIS));
    }
}

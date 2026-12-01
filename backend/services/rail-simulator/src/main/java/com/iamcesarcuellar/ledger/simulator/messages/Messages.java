package com.iamcesarcuellar.ledger.simulator.messages;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.w3c.dom.Element;

/**
 * The simulator's messages, in XML with the structure of ISO 20022 in versions the simulator chose (ADR 39):
 * the transfer it delivers (pacs.008.001.08), its settlement notices and its answers (pacs.002.001.10), and what
 * it reads: a participant's answer to a transfer (pacs.002.001.10), a return (pacs.004.001.09) and a status query
 * (pacs.028.001.03). Written and read with the simulator's own code; no schema file is part of the repository.
 * Amounts travel in major units with two decimals, the minor unit of COP.
 */
public final class Messages {

    public static final String PACS_008 = "pacs.008.001.08";
    public static final String PACS_002 = "pacs.002.001.10";
    public static final String PACS_004 = "pacs.004.001.09";
    public static final String PACS_028 = "pacs.028.001.03";
    public static final String MEDIA_TYPE = "application/xml";
    /** The simulator's own name for its clearing system, in the settlement information of what it sends. */
    public static final String CLEARING_SYSTEM = "SIMULATED-RAIL";

    /** What a transfer carries to its creditor. */
    public record Delivery(
            String messageId,
            String transactionId,
            String endToEndId,
            long amount,
            String currency,
            Instant acceptedAt,
            String debtorName,
            String debtorAccount,
            String debtorParticipant,
            String creditorParticipant,
            String creditorName,
            String creditorAccount,
            String keyType,
            String keyValue,
            String reference) {}

    /** A participant's answer to a transfer, or the rail's word on an operation: its status and reason. */
    public record Status(String originalMessageId, String transactionId, String status, String reason) {}

    /** What the simulator reads of a return (pacs.004). */
    public record Return(
            String messageId,
            String returnId,
            String originalMessageId,
            String originalTransactionId,
            String endToEndId,
            String amount,
            String currency,
            String reason) {}

    /** What the simulator reads of a status query (pacs.028): which message (and transaction) it asks about. */
    public record StatusQuery(
            String messageId, String originalMessageId, String originalMessageName, String transactionId) {}

    private Messages() {}

    static String namespace(String message) {
        return "urn:iso:std:iso:20022:tech:xsd:" + message;
    }

    /** The pacs.008 of one transfer, as the rail delivers it to the creditor participant. */
    public static byte[] transfer(Delivery delivery, Instant now) {
        Xml.Writer xml = new Xml.Writer(namespace(PACS_008))
                .open("FIToFICstmrCdtTrf")
                .open("GrpHdr")
                .leaf("MsgId", delivery.messageId())
                .leaf("CreDtTm", dateTime(now))
                .leaf("NbOfTxs", "1")
                .open("SttlmInf")
                .leaf("SttlmMtd", "CLRG")
                .open("ClrSys")
                .leaf("Prtry", CLEARING_SYSTEM)
                .close()
                .close()
                .close()
                .open("CdtTrfTxInf")
                .open("PmtId")
                .leaf("EndToEndId", delivery.endToEndId())
                .leaf("TxId", delivery.transactionId())
                .close()
                .leaf("IntrBkSttlmAmt", "Ccy", delivery.currency(), amount(delivery.amount()))
                .leaf(
                        "IntrBkSttlmDt",
                        LocalDate.ofInstant(delivery.acceptedAt(), ZoneOffset.UTC)
                                .toString())
                .leaf("AccptncDtTm", dateTime(delivery.acceptedAt()))
                .leaf("ChrgBr", "SLEV")
                .open("Dbtr")
                .leaf("Nm", delivery.debtorName())
                .close()
                .open("DbtrAcct")
                .open("Id")
                .open("Othr")
                .leaf("Id", delivery.debtorAccount())
                .close()
                .close()
                .close()
                .open("DbtrAgt")
                .open("FinInstnId")
                .open("ClrSysMmbId")
                .leaf("MmbId", delivery.debtorParticipant())
                .close()
                .close()
                .close()
                .open("CdtrAgt")
                .open("FinInstnId")
                .open("ClrSysMmbId")
                .leaf("MmbId", delivery.creditorParticipant())
                .close()
                .close()
                .close()
                .open("Cdtr")
                .leaf("Nm", delivery.creditorName())
                .close()
                .open("CdtrAcct")
                .open("Id")
                .open("Othr")
                .leaf("Id", delivery.creditorAccount())
                .close()
                .close()
                .open("Prxy")
                .open("Tp")
                .leaf("Prtry", delivery.keyType())
                .close()
                .leaf("Id", delivery.keyValue())
                .close()
                .close();
        if (delivery.reference() != null) {
            xml.open("RmtInf")
                    .open("Strd")
                    .open("CdtrRefInf")
                    .leaf("Ref", delivery.reference())
                    .close()
                    .close()
                    .close();
        }
        return xml.bytes();
    }

    /**
     * A pacs.002 about one message: the transfer delivered ({@code original} pacs.008, with its transaction) or a
     * return received (pacs.004). Settled is ACSC with the instant of settlement; rejected is RJCT with its reason;
     * pending is PDNG.
     */
    public static byte[] status(
            String messageId,
            Instant now,
            String originalMessageId,
            String originalMessageName,
            String endToEndId,
            String transactionId,
            String status,
            String reason,
            Instant settledAt) {
        Xml.Writer xml = new Xml.Writer(namespace(PACS_002))
                .open("FIToFIPmtStsRpt")
                .open("GrpHdr")
                .leaf("MsgId", messageId)
                .leaf("CreDtTm", dateTime(now))
                .close()
                .open("TxInfAndSts")
                .open("OrgnlGrpInf")
                .leaf("OrgnlMsgId", originalMessageId)
                .leaf("OrgnlMsgNmId", originalMessageName)
                .close()
                .leaf("OrgnlEndToEndId", endToEndId)
                .leaf("OrgnlTxId", transactionId)
                .leaf("TxSts", status);
        if (reason != null) {
            xml.open("StsRsnInf").open("Rsn").leaf("Cd", reason).close().close();
        }
        if (settledAt != null) {
            xml.open("FctvIntrBkSttlmDt").leaf("DtTm", dateTime(settledAt)).close();
        }
        return xml.bytes();
    }

    /** A participant's answer to a transfer, or null when the bytes are not a pacs.002. */
    public static Status readStatus(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PACS_002).equals(document.getNamespaceURI())) {
            return null;
        }
        Element transaction = Xml.at(document, "FIToFIPmtStsRpt", "TxInfAndSts");
        String status = Xml.text(transaction, "TxSts");
        return status == null
                ? null
                : new Status(
                        Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgId"),
                        Xml.text(transaction, "OrgnlTxId"),
                        status,
                        Xml.text(transaction, "StsRsnInf", "Rsn", "Cd"));
    }

    /** A return of one transaction, or null when the bytes are not a pacs.004 with what a return needs. */
    public static Return readReturn(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PACS_004).equals(document.getNamespaceURI())) {
            return null;
        }
        Element message = Xml.child(document, "PmtRtr");
        Element transaction = Xml.child(message, "TxInf");
        Element amount = Xml.child(transaction, "RtrdIntrBkSttlmAmt");
        String messageId = Xml.text(message, "GrpHdr", "MsgId");
        if (messageId == null || amount == null) {
            return null;
        }
        String reason = Xml.text(transaction, "RtrRsnInf", "Rsn", "Prtry");
        return new Return(
                messageId,
                Xml.text(transaction, "RtrId"),
                Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgId"),
                Xml.text(transaction, "OrgnlTxId"),
                Xml.text(transaction, "OrgnlEndToEndId"),
                amount.getTextContent().strip(),
                amount.getAttribute("Ccy"),
                reason == null ? Xml.text(transaction, "RtrRsnInf", "Rsn", "Cd") : reason);
    }

    /** A status query about one message, or null when the bytes are not a pacs.028. */
    public static StatusQuery readStatusQuery(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PACS_028).equals(document.getNamespaceURI())) {
            return null;
        }
        Element message = Xml.child(document, "FIToFIPmtStsReq");
        Element transaction = Xml.child(message, "TxInf");
        String original = Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgId");
        return original == null
                ? null
                : new StatusQuery(
                        Xml.text(message, "GrpHdr", "MsgId"),
                        original,
                        Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgNmId"),
                        Xml.text(transaction, "OrgnlTxId"));
    }

    static String amount(long minor) {
        return BigDecimal.valueOf(minor, 2).toPlainString();
    }

    /** Decimal text in major units as minor units of COP, or null when it is not a number with at most two decimals. */
    public static Long minorUnits(String amount) {
        if (amount == null || !amount.matches("[0-9]{1,18}(\\.[0-9]{1,2})?")) {
            return null;
        }
        try {
            return new BigDecimal(amount).movePointRight(2).longValueExact();
        } catch (ArithmeticException tooLarge) {
            return null;
        }
    }

    /** ISO_INSTANT always writes the seconds, as xs:dateTime requires. */
    static String dateTime(Instant instant) {
        return DateTimeFormatter.ISO_INSTANT.format(instant.truncatedTo(ChronoUnit.MILLIS));
    }
}

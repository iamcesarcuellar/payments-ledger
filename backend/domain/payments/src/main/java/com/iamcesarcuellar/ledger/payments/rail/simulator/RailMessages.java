package com.iamcesarcuellar.ledger.payments.rail.simulator;

import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import org.w3c.dom.Element;

/**
 * The messages the ledger exchanges with the simulated rail, in XML with the structure of ISO 20022 in versions
 * the simulator chose (ADR 39): the transfer it delivers (pacs.008.001.08), the ledger's answer to it, the rail's
 * settlement notices and the answers to returns and queries (pacs.002.001.10), the return the ledger sends
 * (pacs.004.001.09) and its status queries (pacs.028.001.03). Written and read with the ledger's own code: it
 * reads only what it needs, writes only what the rail needs, and no schema file is part of the repository.
 * Amounts travel in major units with two decimals, as the currency's minor unit has.
 */
public final class RailMessages {

    public static final String PACS_008 = "pacs.008.001.08";
    public static final String PACS_002 = "pacs.002.001.10";
    public static final String PACS_004 = "pacs.004.001.09";
    public static final String PACS_028 = "pacs.028.001.03";
    public static final String MEDIA_TYPE = "application/xml";
    private static final int MINOR_UNITS = 2;

    /** A transfer the rail delivered: what the ledger reads of a pacs.008. */
    public record Transfer(
            String messageId,
            String transactionId,
            String endToEndId,
            String amount,
            String currency,
            Instant acceptedAt,
            String debtorName,
            String debtorAccount,
            String debtorAgent,
            String creditorAgent,
            String creditorAccount,
            String keyType,
            String keyValue,
            String reference) {

        /** SHA-256 of everything the transfer says, but not of its message's own identifier or instant. */
        public byte[] fingerprint() {
            String canonical = String.join(
                    "\u001f",
                    nullable(transactionId),
                    nullable(endToEndId),
                    nullable(amount),
                    nullable(currency),
                    nullable(acceptedAt == null ? null : acceptedAt.toString()),
                    nullable(debtorName),
                    nullable(debtorAccount),
                    nullable(debtorAgent),
                    nullable(creditorAgent),
                    nullable(creditorAccount),
                    nullable(keyType),
                    nullable(keyValue),
                    nullable(reference));
            try {
                return MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            } catch (GeneralSecurityException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }

    /** What the ledger reads of a pacs.002: which message and transaction it is about, and how they stand. */
    public record StatusReport(
            String originalMessageId,
            String originalMessageName,
            String transactionId,
            String status,
            String reason,
            Instant settledAt) {}

    private RailMessages() {}

    static String namespace(String message) {
        return "urn:iso:std:iso:20022:tech:xsd:" + message;
    }

    /** The transfer in a pacs.008.001.08 of one transaction, or null when the bytes are not one. */
    public static Transfer readTransfer(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PACS_008).equals(document.getNamespaceURI())) {
            return null;
        }
        Element message = Xml.child(document, "FIToFICstmrCdtTrf");
        Element transaction = Xml.child(message, "CdtTrfTxInf");
        Element amount = Xml.child(transaction, "IntrBkSttlmAmt");
        String messageId = Xml.text(message, "GrpHdr", "MsgId");
        String transactionId = Xml.text(transaction, "PmtId", "TxId");
        if (messageId == null || transactionId == null || amount == null) {
            return null;
        }
        return new Transfer(
                messageId,
                transactionId,
                Xml.text(transaction, "PmtId", "EndToEndId"),
                amount.getTextContent().strip(),
                amount.getAttribute("Ccy"),
                instant(Xml.text(transaction, "AccptncDtTm")),
                Xml.text(transaction, "Dbtr", "Nm"),
                Xml.text(transaction, "DbtrAcct", "Id", "Othr", "Id"),
                Xml.text(transaction, "DbtrAgt", "FinInstnId", "ClrSysMmbId", "MmbId"),
                Xml.text(transaction, "CdtrAgt", "FinInstnId", "ClrSysMmbId", "MmbId"),
                Xml.text(transaction, "CdtrAcct", "Id", "Othr", "Id"),
                Xml.text(transaction, "CdtrAcct", "Prxy", "Tp", "Prtry"),
                Xml.text(transaction, "CdtrAcct", "Prxy", "Id"),
                Xml.text(transaction, "RmtInf", "Strd", "CdtrRefInf", "Ref"));
    }

    /** The status of the first transaction of a pacs.002.001.10, or null when the bytes are not one. */
    public static StatusReport readStatusReport(byte[] bytes) {
        Element document = Xml.read(bytes);
        if (document == null || !namespace(PACS_002).equals(document.getNamespaceURI())) {
            return null;
        }
        Element transaction = Xml.at(document, "FIToFIPmtStsRpt", "TxInfAndSts");
        String status = Xml.text(transaction, "TxSts");
        if (status == null) {
            return null;
        }
        return new StatusReport(
                Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgId"),
                Xml.text(transaction, "OrgnlGrpInf", "OrgnlMsgNmId"),
                Xml.text(transaction, "OrgnlTxId"),
                status,
                Xml.text(transaction, "StsRsnInf", "Rsn", "Cd"),
                instant(Xml.text(transaction, "FctvIntrBkSttlmDt", "DtTm")));
    }

    /** The ledger's answer to a delivered transfer (pacs.002): accepted (ACCP) or rejected (RJCT) with its reason. */
    public static byte[] transferAnswer(
            String messageId, Instant now, Transfer transfer, boolean accepted, String reason) {
        Xml.Writer xml = new Xml.Writer(namespace(PACS_002))
                .open("FIToFIPmtStsRpt")
                .open("GrpHdr")
                .leaf("MsgId", messageId)
                .leaf("CreDtTm", dateTime(now))
                .close()
                .open("TxInfAndSts")
                .open("OrgnlGrpInf")
                .leaf("OrgnlMsgId", transfer.messageId())
                .leaf("OrgnlMsgNmId", PACS_008)
                .close()
                .leaf("OrgnlEndToEndId", transfer.endToEndId())
                .leaf("OrgnlTxId", transfer.transactionId())
                .leaf("TxSts", accepted ? "ACCP" : "RJCT");
        if (!accepted) {
            xml.open("StsRsnInf").open("Rsn").leaf("Cd", reason).close().close();
        }
        return xml.bytes();
    }

    /** The return of a whole settled transfer (pacs.004), with its reason as a proprietary code of the simulated rail. */
    public static byte[] paymentReturn(Instant now, ReturnOrder order) {
        String amount = amount(order.amount());
        return new Xml.Writer(namespace(PACS_004))
                .open("PmtRtr")
                .open("GrpHdr")
                .leaf("MsgId", order.messageId())
                .leaf("CreDtTm", dateTime(now))
                .leaf("NbOfTxs", "1")
                .open("SttlmInf")
                .leaf("SttlmMtd", "CLRG")
                .close()
                .close()
                .open("TxInf")
                .leaf("RtrId", order.returnId())
                .open("OrgnlGrpInf")
                .leaf("OrgnlMsgId", order.transferMessageId())
                .leaf("OrgnlMsgNmId", PACS_008)
                .close()
                .leaf("OrgnlEndToEndId", order.endToEndId())
                .leaf("OrgnlTxId", order.transactionId())
                .leaf("OrgnlIntrBkSttlmAmt", "Ccy", order.currency(), amount)
                .leaf("RtrdIntrBkSttlmAmt", "Ccy", order.currency(), amount)
                .open("RtrRsnInf")
                .open("Rsn")
                .leaf("Prtry", order.reason())
                .close()
                .close()
                .close()
                .bytes();
    }

    /** A status query (pacs.028) about a message the ledger received (a transfer) or sent (a return). */
    public static byte[] statusRequest(
            String messageId, Instant now, String originalMessageId, String originalMessageName, String transactionId) {
        return new Xml.Writer(namespace(PACS_028))
                .open("FIToFIPmtStsReq")
                .open("GrpHdr")
                .leaf("MsgId", messageId)
                .leaf("CreDtTm", dateTime(now))
                .close()
                .open("TxInf")
                .leaf("StsReqId", messageId)
                .open("OrgnlGrpInf")
                .leaf("OrgnlMsgId", originalMessageId)
                .leaf("OrgnlMsgNmId", originalMessageName)
                .close()
                .leaf("OrgnlTxId", transactionId)
                .close()
                .bytes();
    }

    /** Minor units of a two-decimal currency as the decimal text of a message. */
    static String amount(long minor) {
        return BigDecimal.valueOf(minor, MINOR_UNITS).toPlainString();
    }

    /**
     * The decimal text of a message as minor units of a two-decimal currency, or null when it is not a number,
     * has more decimals than the minor unit, or does not fit.
     */
    public static Long minorUnits(String amount) {
        if (amount == null || !amount.matches("-?[0-9]{1,18}(\\.[0-9]{1,5})?")) {
            return null;
        }
        try {
            return new BigDecimal(amount).movePointRight(MINOR_UNITS).longValueExact();
        } catch (ArithmeticException notWhole) {
            return null;
        }
    }

    static String dateTime(Instant instant) {
        // ISO_INSTANT always writes the seconds, as xs:dateTime requires.
        return DateTimeFormatter.ISO_INSTANT.format(instant.truncatedTo(ChronoUnit.MILLIS));
    }

    private static Instant instant(String text) {
        if (text == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    private static String nullable(String value) {
        return value == null ? "" : value;
    }
}

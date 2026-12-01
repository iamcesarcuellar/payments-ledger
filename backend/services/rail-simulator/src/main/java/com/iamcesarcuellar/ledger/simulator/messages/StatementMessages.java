package com.iamcesarcuellar.ledger.simulator.messages;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The settlement file the simulated rail publishes to a participant at each close: a camt.053.001.08
 * (BankToCustomerStatement) written by the simulator's own code from the public definitions, with no schema file and
 * never validated against the official schemas (ADR 39, 88). It is the statement of the participant's position at the
 * rail for one settlement date: its period as instants, its opening and closing balances, the totals of its lines, and
 * one entry for each transfer the participant received (a credit) and each return it sent (a debit). It carries no
 * name, document, payment key or account number: only amounts, dates and the references both sides know. Amounts
 * travel in major units with two decimals, the minor unit of COP. Nothing in it depends on when it is written.
 */
public final class StatementMessages {

    public static final String CAMT_053 = "camt.053.001.08";
    /** The scheme of the rail's identifiers for its participants. */
    public static final String PARTICIPANT_SCHEME = "SIMULATED-RAIL-PARTICIPANT";
    /** The proprietary transaction codes of the entries: a transfer received and a return sent. */
    public static final String TRANSFER_CODE = "TRANSFER";

    public static final String RETURN_CODE = "RETURN";

    /** The header of a file: who it is for, its numbers and its totals. */
    public record Header(
            String messageId,
            String participantId,
            int sequence,
            LocalDate settlementDate,
            Instant periodFrom,
            Instant periodTo,
            long openingBalance,
            long closingBalance,
            int creditCount,
            long creditSum,
            int debitCount,
            long debitSum) {}

    /** One entry: a transfer (its transaction and end-to-end identifiers) or a return (the participant's identifier of it and the transfer it returns). */
    public record Line(
            int number,
            String kind,
            String direction,
            long amount,
            LocalDate settlementDate,
            Instant settledAt,
            String reference,
            String endToEndId,
            String originalTransactionId) {}

    private StatementMessages() {}

    public static byte[] statement(Header header, List<Line> lines) {
        String date = header.settlementDate().toString();
        Xml.Writer xml = new Xml.Writer(Messages.namespace(CAMT_053))
                .open("BkToCstmrStmt")
                .open("GrpHdr")
                .leaf("MsgId", header.messageId())
                .leaf("CreDtTm", Messages.dateTime(header.periodTo()))
                .close()
                .open("Stmt")
                .leaf("Id", header.participantId() + "-" + date.replace("-", ""))
                .leaf("ElctrncSeqNb", Integer.toString(header.sequence()))
                .leaf("CreDtTm", Messages.dateTime(header.periodTo()))
                .open("FrToDt")
                .leaf("FrDtTm", Messages.dateTime(header.periodFrom()))
                .leaf("ToDtTm", Messages.dateTime(header.periodTo()))
                .close()
                .open("Acct")
                .open("Id")
                .open("Othr")
                .leaf("Id", header.participantId())
                .open("SchmeNm")
                .leaf("Prtry", PARTICIPANT_SCHEME)
                .close()
                .close()
                .close()
                .leaf("Ccy", "COP")
                .open("Svcr")
                .open("FinInstnId")
                .open("Othr")
                .leaf("Id", Messages.CLEARING_SYSTEM)
                .close()
                .close()
                .close()
                .close();
        balance(xml, "OPBD", header.openingBalance(), date);
        balance(xml, "CLBD", header.closingBalance(), date);
        long net = header.creditSum() - header.debitSum();
        xml.open("TxsSummry")
                .open("TtlNtries")
                .leaf("NbOfNtries", Integer.toString(header.creditCount() + header.debitCount()))
                .leaf("Sum", Messages.amount(header.creditSum() + header.debitSum()))
                .open("TtlNetNtry")
                .leaf("Amt", Messages.amount(Math.abs(net)))
                .leaf("CdtDbtInd", net < 0 ? "DBIT" : "CRDT")
                .close()
                .close()
                .open("TtlCdtNtries")
                .leaf("NbOfNtries", Integer.toString(header.creditCount()))
                .leaf("Sum", Messages.amount(header.creditSum()))
                .close()
                .open("TtlDbtNtries")
                .leaf("NbOfNtries", Integer.toString(header.debitCount()))
                .leaf("Sum", Messages.amount(header.debitSum()))
                .close()
                .close();
        for (Line line : lines) {
            boolean transfer = "transfer".equals(line.kind());
            xml.open("Ntry")
                    .leaf("NtryRef", Integer.toString(line.number()))
                    .leaf("Amt", "Ccy", "COP", Messages.amount(line.amount()))
                    .leaf("CdtDbtInd", "credit".equals(line.direction()) ? "CRDT" : "DBIT")
                    .open("Sts")
                    .leaf("Cd", "BOOK")
                    .close()
                    .open("BookgDt")
                    .leaf("DtTm", Messages.dateTime(line.settledAt()))
                    .close()
                    .open("ValDt")
                    .leaf("Dt", line.settlementDate().toString())
                    .close()
                    .open("BkTxCd")
                    .open("Prtry")
                    .leaf("Cd", transfer ? TRANSFER_CODE : RETURN_CODE)
                    .leaf("Issr", Messages.CLEARING_SYSTEM)
                    .close()
                    .close()
                    .open("NtryDtls")
                    .open("TxDtls")
                    .open("Refs");
            if (transfer) {
                xml.leaf("EndToEndId", line.endToEndId()).leaf("TxId", line.reference());
            } else {
                xml.leaf("AcctOwnrTxId", line.reference()).leaf("TxId", line.originalTransactionId());
            }
            xml.close().close().close().close();
        }
        return xml.bytes();
    }

    private static void balance(Xml.Writer xml, String code, long amount, String date) {
        xml.open("Bal")
                .open("Tp")
                .open("CdOrPrtry")
                .leaf("Cd", code)
                .close()
                .close()
                .leaf("Amt", "Ccy", "COP", Messages.amount(Math.abs(amount)))
                .leaf("CdtDbtInd", amount < 0 ? "DBIT" : "CRDT")
                .open("Dt")
                .leaf("Dt", date)
                .close()
                .close();
    }
}

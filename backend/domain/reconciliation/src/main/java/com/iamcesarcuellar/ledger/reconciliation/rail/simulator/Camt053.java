package com.iamcesarcuellar.ledger.reconciliation.rail.simulator;

import com.iamcesarcuellar.ledger.payments.rail.simulator.Xml;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles.Line;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles.Statement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Reads the simulated rail's settlement file, a camt.053.001.08 (BankToCustomerStatement) with the structure the
 * simulator writes from the public definitions, never validated against the official schemas (ADR 39, 88). It reads
 * with the same precautions as the rail's other messages: no document type declarations, no external entities. What it
 * returns is what the file states; whether the file adds up is decided by whoever stored it, before anything is applied.
 * Bytes that are not such a file are null.
 */
final class Camt053 {

    static final String TYPE = "camt.053.001.08";
    static final String NAMESPACE = "urn:iso:std:iso:20022:tech:xsd:" + TYPE;

    private Camt053() {}

    static Statement read(byte[] bytes) {
        Element document = bytes == null ? null : Xml.read(bytes);
        if (document == null || !NAMESPACE.equals(document.getNamespaceURI())) {
            return null;
        }
        try {
            Element message = Xml.child(document, "BkToCstmrStmt");
            Element statement = Xml.child(message, "Stmt");
            String messageId = Xml.text(message, "GrpHdr", "MsgId");
            String participant = Xml.text(statement, "Acct", "Id", "Othr", "Id");
            String currency = Xml.text(statement, "Acct", "Ccy");
            Integer sequence = integer(Xml.text(statement, "ElctrncSeqNb"));
            Instant from = instant(Xml.text(statement, "FrToDt", "FrDtTm"));
            Instant to = instant(Xml.text(statement, "FrToDt", "ToDtTm"));
            if (messageId == null
                    || participant == null
                    || currency == null
                    || sequence == null
                    || from == null
                    || to == null) {
                return null;
            }
            boolean allInCurrency = true;
            Long opening = null;
            Long closing = null;
            LocalDate date = null;
            for (Element balance : children(statement, "Bal")) {
                String code = Xml.text(balance, "Tp", "CdOrPrtry", "Cd");
                Element amount = Xml.child(balance, "Amt");
                allInCurrency &= amount != null && currency.equals(amount.getAttribute("Ccy"));
                Long value = signed(amount, Xml.text(balance, "CdtDbtInd"));
                if ("OPBD".equals(code)) {
                    opening = value;
                } else if ("CLBD".equals(code)) {
                    closing = value;
                    date = date(Xml.text(balance, "Dt", "Dt"));
                }
            }
            Element summary = Xml.child(statement, "TxsSummry");
            Integer entries = integer(Xml.text(summary, "TtlNtries", "NbOfNtries"));
            Integer credits = integer(Xml.text(summary, "TtlCdtNtries", "NbOfNtries"));
            Long creditSum = minorUnits(Xml.text(summary, "TtlCdtNtries", "Sum"));
            Integer debits = integer(Xml.text(summary, "TtlDbtNtries", "NbOfNtries"));
            Long debitSum = minorUnits(Xml.text(summary, "TtlDbtNtries", "Sum"));
            if (opening == null
                    || closing == null
                    || date == null
                    || entries == null
                    || credits == null
                    || creditSum == null
                    || debits == null
                    || debitSum == null) {
                return null;
            }
            List<Line> lines = new ArrayList<>();
            for (Element entry : children(statement, "Ntry")) {
                Element amount = Xml.child(entry, "Amt");
                allInCurrency &= amount != null && currency.equals(amount.getAttribute("Ccy"));
                Long value = amount == null
                        ? null
                        : minorUnits(amount.getTextContent().strip());
                String indicator = Xml.text(entry, "CdtDbtInd");
                String code = Xml.text(entry, "BkTxCd", "Prtry", "Cd");
                Element references = Xml.at(entry, "NtryDtls", "TxDtls", "Refs");
                LocalDate settled = date(Xml.text(entry, "ValDt", "Dt"));
                Instant booked = instant(Xml.text(entry, "BookgDt", "DtTm"));
                boolean transfer = "TRANSFER".equals(code);
                boolean returned = "RETURN".equals(code);
                String reference = transfer ? Xml.text(references, "TxId") : Xml.text(references, "AcctOwnrTxId");
                if (value == null
                        || value < 1
                        || !("CRDT".equals(indicator) || "DBIT".equals(indicator))
                        || !(transfer || returned)
                        || reference == null
                        || settled == null
                        || booked == null) {
                    return null;
                }
                lines.add(new Line(
                        lines.size() + 1,
                        "CRDT".equals(indicator) ? "credit" : "debit",
                        transfer ? "transfer" : "return",
                        value,
                        reference,
                        transfer ? Xml.text(references, "EndToEndId") : null,
                        returned ? Xml.text(references, "TxId") : null,
                        settled,
                        booked));
            }
            return new Statement(
                    messageId,
                    participant,
                    currency,
                    sequence,
                    date,
                    from,
                    to,
                    opening,
                    closing,
                    entries,
                    credits,
                    creditSum,
                    debits,
                    debitSum,
                    allInCurrency,
                    List.copyOf(lines));
        } catch (RuntimeException unreadable) {
            return null;
        }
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

    private static Long signed(Element amount, String indicator) {
        Long value = amount == null ? null : minorUnits(amount.getTextContent().strip());
        if (value == null || !("CRDT".equals(indicator) || "DBIT".equals(indicator))) {
            return null;
        }
        return "DBIT".equals(indicator) ? -value : value;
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

    private static Integer integer(String text) {
        if (text == null || !text.matches("[0-9]{1,9}")) {
            return null;
        }
        return Integer.parseInt(text);
    }

    private static Instant instant(String text) {
        try {
            return text == null ? null : Instant.parse(text);
        } catch (DateTimeParseException malformed) {
            return null;
        }
    }

    private static LocalDate date(String text) {
        try {
            return text == null ? null : LocalDate.parse(text);
        } catch (DateTimeParseException malformed) {
            return null;
        }
    }
}

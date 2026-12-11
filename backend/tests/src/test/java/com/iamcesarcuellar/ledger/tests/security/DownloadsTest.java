package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.reports.Csv;
import com.iamcesarcuellar.ledger.common.web.Downloads;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * The files the API serves (ADR 166, 167): each leaves as an attachment of its one content type, not to be sniffed into
 * another and not kept by a cache, under a name the service makes of its own values; and a text of a CSV report that a
 * spreadsheet would take for a formula is written as text, while amounts stay numbers.
 */
@Tag("security")
class DownloadsTest {

    private static final Path SOURCES = Path.of(System.getProperty("ledger.tests.sources", "/workspace"));
    private static final String NAME = "[A-Za-z0-9._-]+";

    @Test
    void aFilesNameNamesNoFolderAndNothingElse() {
        assertThat(Downloads.fileName("statement-1105.0000001-2026-11-01-now.csv"))
                .isEqualTo("statement-1105.0000001-2026-11-01-now.csv");
        assertThat(Downloads.fileName("../../etc/passwd")).isEqualTo("etc-passwd");
        assertThat(Downloads.fileName("C:\\Windows\\win.ini")).isEqualTo("C-Windows-win.ini");
        assertThat(Downloads.fileName("pain.002-\"; filename=run.exe")).isEqualTo("pain.002--filename-run.exe");
        assertThat(Downloads.fileName("camt.053-x\r\nSet-Cookie: session=1.xml"))
                .isEqualTo("camt.053-x-Set-Cookie-session-1.xml");
        assertThat(Downloads.fileName("...")).isEqualTo("download");
        assertThat(Downloads.fileName("a".repeat(500))).hasSize(120);
        assertThat(Downloads.headers(org.springframework.http.MediaType.APPLICATION_XML, "../x\".xml")
                        .getFirst("Content-Disposition"))
                .isEqualTo("attachment; filename=\"x-.xml\"");
    }

    @Test
    void everyFileLeavesAsAnAttachmentOfItsOwnType() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.put(
                        "/api/v1/wallets/" + merchant.id() + "/holder/document",
                        Map.of("type", "cc", "number", Synthetic.document()))
                .expect(200);
        organization.fund(merchant, 500_000);
        UUID destination = api.post(
                        "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", merchant.id(), "destinationId", destination, "amount", 125_000),
                        Keys.fresh())
                .expect(201);
        String batch = api.post("/api/v1/payouts/batches", null).expect(201).string("/items/0/id");
        String from = "&from=" + TestApplication.CLOCK.instant().minus(Duration.ofDays(1));
        Map<String, String> files = Map.of(
                "/api/v1/reports/statement.csv?walletId=" + merchant.id() + from, "text/csv;charset=UTF-8",
                "/api/v1/reports/trial-balance.csv?currency=COP" + from, "text/csv;charset=UTF-8",
                "/api/v1/reports/merchant-settlement.csv?walletId=" + merchant.id() + from, "text/csv;charset=UTF-8",
                "/api/v1/payouts/batches/" + batch + "/file", "application/xml");
        files.forEach((path, type) -> {
            Api.Reply file = api.get(path).expect(200);
            assertThat(file.headers().firstValue("Content-Type"))
                    .as(path)
                    .hasValueSatisfying(value -> assertThat(value).isEqualToIgnoringCase(type));
            assertThat(file.headers().firstValue("Content-Disposition"))
                    .as(path)
                    .hasValueSatisfying(value -> assertThat(value).matches("attachment; filename=\"" + NAME + "\""));
            assertThat(file.headers().allValues("X-Content-Type-Options"))
                    .as(path)
                    .containsExactly("nosniff");
            assertThat(file.headers().firstValue("Cache-Control")).as(path).hasValue("no-store");
        });
        // The API adds nosniff to every answer; the simulator adds no header of its own, so the files it serves carry
        // only what the one class that names a download writes.
        HttpHeaders own = Downloads.headers(MediaType.APPLICATION_XML, "settlement-file.xml");
        assertThat(own.getFirst("Content-Disposition")).isEqualTo("attachment; filename=\"settlement-file.xml\"");
        assertThat(own.get("X-Content-Type-Options")).containsExactly("nosniff");
        assertThat(own.getCacheControl()).isEqualTo("no-store");
    }

    @Test
    void aTextThatStartsAsAFormulaIsWrittenAsTextAndAmountsStayNumbers() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new Csv(out)
                .row("=1+1", "+57", "-cmd", "@SUM(A1)", "\tx", "plain", "a=b", -150_000L, 0, 12.5, true, null)
                .row(Instant.parse("2026-12-02T15:00:00Z"), UUID.fromString("0190a3f2-0000-7000-8000-000000000001"));
        assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("""
                        '=1+1,'+57,'-cmd,'@SUM(A1),'\tx,plain,a=b,-150000,0,12.5,true,\r
                        2026-12-02T15:00:00.000Z,0190a3f2-0000-7000-8000-000000000001\r
                        """);

        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String formula = "=HYPERLINK(\"http://example.test/\",\"Synthetic\")";
        api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "merchant",
                                        "externalReference",
                                        "SYN-" + UUID.randomUUID(),
                                        "name",
                                        formula),
                                "currency",
                                "COP"))
                .expect(201);
        String csv = api.get("/api/v1/reports/trial-balance.csv?currency=COP&from="
                        + TestApplication.CLOCK.instant().minus(Duration.ofDays(1)))
                .expect(200)
                .text();
        List<List<String>> rows = records(csv);
        List<List<String>> accounts =
                rows.stream().filter(row -> row.getFirst().equals("account")).toList();
        assertThat(accounts).anySatisfy(row -> assertThat(row.get(3)).isEqualTo("'" + formula));
        assertThat(accounts)
                .allSatisfy(row -> assertThat(row.subList(8, 13)).allMatch(amount -> amount.matches("(-?\\d+)?")));
        assertThat(accounts).noneSatisfy(row -> assertThat(row.get(3)).matches("[=+\\-@\t\r].*"));
    }

    /** Only one class of the code says how a file leaves: every download goes through it. */
    @Test
    void everyDownloadGoesThroughTheOneThatNamesIt() throws IOException {
        List<String> elsewhere = new ArrayList<>();
        for (String root : List.of("common", "domain", "services")) {
            try (Stream<Path> files = Files.walk(SOURCES.resolve(root))) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")
                                && path.toString().contains("/src/main/java/")
                                && !path.getFileName().toString().equals("Downloads.java"))
                        .toList()) {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    if (text.contains("ContentDisposition")
                            || text.contains("CONTENT_DISPOSITION")
                            || text.toLowerCase(java.util.Locale.ROOT).contains("content-disposition")) {
                        elsewhere.add(SOURCES.relativize(file).toString());
                    }
                }
            }
        }
        assertThat(elsewhere).as("code that names a download by itself").isEmpty();
    }

    /** The API's document declares each header a file leaves with, but its type, said as the answer's content. */
    @Test
    void theDocumentDeclaresEveryHeaderAFileLeavesWith() {
        List<String> sent = new ArrayList<>();
        Downloads.headers(Downloads.CSV, "statement.csv").forEach((header, values) -> sent.add(header));
        sent.remove(HttpHeaders.CONTENT_TYPE);
        assertThat(Downloads.declared().keySet()).containsExactlyInAnyOrderElementsOf(sent);
    }

    /** The records of a CSV text (RFC 4180): fields split at commas outside quotes, doubled quotes undone. */
    static List<List<String>> records(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (quoted) {
                if (c == '"' && index + 1 < text.length() && text.charAt(index + 1) == '"') {
                    field.append('"');
                    index++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                record.add(field.toString());
                field.setLength(0);
            } else if (c == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                record.add(field.toString());
                field.setLength(0);
                records.add(record);
                record = new ArrayList<>();
                index++;
            } else {
                field.append(c);
            }
        }
        return records;
    }
}

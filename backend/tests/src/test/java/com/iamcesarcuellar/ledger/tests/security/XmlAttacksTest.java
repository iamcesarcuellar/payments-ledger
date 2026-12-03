package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

/**
 * The known attacks of XML against both readers, the ledger's (the rail's messages and files, the bank's answers) and
 * the simulator's (the ledger's messages and batch files) (ADR 165): an external entity, an external document type, a
 * parameter entity and entities that expand themselves are refused with their document type declaration; an XInclude
 * stays an element and brings nothing in; a document nested deeper than its limit, or longer than the longest file, is
 * not read. The answers of other services are read up to a limit too.
 */
@Tag("security")
class XmlAttacksTest {

    private static final Map<String, Function<byte[], Element>> READERS = Map.of(
            "the ledger's reader", com.iamcesarcuellar.ledger.payments.rail.simulator.Xml::read,
            "the simulator's reader", com.iamcesarcuellar.ledger.simulator.messages.Xml::read);

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String nested(int depth) {
        return "<a>".repeat(depth) + "</a>".repeat(depth);
    }

    @Test
    void entitiesAndDocumentTypesAreRefused() {
        Map<String, String> attacks = Map.of(
                "an external entity",
                "<?xml version=\"1.0\"?><!DOCTYPE Document [<!ENTITY outside SYSTEM \"file:///etc/hostname\">]>"
                        + "<Document>&outside;</Document>",
                "an external document type",
                "<?xml version=\"1.0\"?><!DOCTYPE Document SYSTEM \"http://127.0.0.1:9/hostile.dtd\"><Document/>",
                "a parameter entity",
                "<?xml version=\"1.0\"?><!DOCTYPE Document [<!ENTITY % outside SYSTEM \"file:///etc/hostname\">"
                        + " %outside;]><Document/>",
                "entities that expand themselves",
                "<?xml version=\"1.0\"?><!DOCTYPE Document [<!ENTITY a \"aaaaaaaaaa\">"
                        + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\"><!ENTITY c \"&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;\">"
                        + "<!ENTITY d \"&c;&c;&c;&c;&c;&c;&c;&c;&c;&c;\">]><Document>&d;&d;&d;&d;</Document>");
        READERS.forEach((reader, read) -> attacks.forEach((attack, document) -> assertThat(read.apply(bytes(document)))
                .as(reader + ", " + attack)
                .isNull()));
    }

    @Test
    void anXIncludeStaysAnElementAndBringsNothingIn() {
        String document = "<Document xmlns=\"urn:synthetic\" xmlns:xi=\"http://www.w3.org/2001/XInclude\">"
                + "<xi:include href=\"file:///etc/hostname\" parse=\"text\"/></Document>";
        READERS.forEach((reader, read) -> {
            Element root = read.apply(bytes(document));
            assertThat(root).as(reader).isNotNull();
            assertThat(root.getTextContent()).as(reader + ": nothing included").isEmpty();
            assertThat(root.getFirstChild().getLocalName()).as(reader).isEqualTo("include");
        });
    }

    @Test
    void aDocumentDeeperThanItsLimitIsNotRead() {
        READERS.forEach((reader, read) -> {
            assertThat(read.apply(bytes(nested(40)))).as(reader + ", 40 levels").isNull();
            assertThat(read.apply(bytes(nested(30)))).as(reader + ", 30 levels").isNotNull();
        });
    }

    @Test
    void aDocumentLongerThanTheLongestFileIsNotRead() {
        byte[] open = bytes("<Document>");
        byte[] close = bytes("</Document>");
        byte[] longest = new byte[BoundedBody.FILE + 1];
        java.util.Arrays.fill(longest, (byte) 'a');
        System.arraycopy(open, 0, longest, 0, open.length);
        System.arraycopy(close, 0, longest, longest.length - close.length, close.length);
        byte[] within = new byte[1024 * 1024];
        java.util.Arrays.fill(within, (byte) 'a');
        System.arraycopy(open, 0, within, 0, open.length);
        System.arraycopy(close, 0, within, within.length - close.length, close.length);
        READERS.forEach((reader, read) -> {
            assertThat(read.apply(longest))
                    .as(reader + ", one byte past the longest file")
                    .isNull();
            assertThat(read.apply(within))
                    .as(reader + ", a document of a mebibyte")
                    .isNotNull();
        });
    }

    @Test
    void anAnswerIsReadUpToItsLimitAndNoFurther() throws IOException {
        byte[] message = new byte[BoundedBody.MESSAGE];
        assertThat(BoundedBody.read(new ByteArrayInputStream(message), BoundedBody.MESSAGE))
                .hasSize(BoundedBody.MESSAGE);
        assertThatThrownBy(() -> BoundedBody.read(
                        new ByteArrayInputStream(new byte[BoundedBody.MESSAGE + 1]), BoundedBody.MESSAGE))
                .isInstanceOf(BoundedBody.TooLarge.class);
        // A longer answer is left where it passed the limit: nothing beyond that byte is taken from the stream.
        ByteArrayInputStream longer = new ByteArrayInputStream(new byte[4 * BoundedBody.MESSAGE]);
        assertThatThrownBy(() -> BoundedBody.read(longer, BoundedBody.MESSAGE))
                .isInstanceOf(BoundedBody.TooLarge.class);
        assertThat(longer.available()).isEqualTo(3 * BoundedBody.MESSAGE - 1);
    }
}

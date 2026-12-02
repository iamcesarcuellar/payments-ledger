package com.iamcesarcuellar.ledger.payments.rail.simulator;

import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Plain XML for the rail's messages, written and read with the JDK alone. Reading refuses document type
 * declarations and external entities, so a message can never make the parser fetch or expand anything, and a document
 * longer than a file of the rail or of the bank may be, or nested deeper than any of their messages (ADR 165).
 */
public final class Xml {

    /** The deepest a document nests: the messages of the rail and of the bank stay within a dozen levels. */
    static final int MAX_DEPTH = 32;

    private Xml() {}

    /** A namespace-aware document, or null when the bytes are not well-formed XML within the limits. */
    public static Element read(byte[] bytes) {
        if (bytes == null || bytes.length > BoundedBody.FILE) {
            return null;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute("jdk.xml.maxElementDepth", String.valueOf(MAX_DEPTH));
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            Document document = builder.parse(new ByteArrayInputStream(bytes));
            return document.getDocumentElement();
        } catch (Exception unreadable) {
            return null;
        }
    }

    /** The first child element with that local name in the parent's namespace, or null. */
    public static Element child(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element
                    && name.equals(element.getLocalName())
                    && java.util.Objects.equals(element.getNamespaceURI(), parent.getNamespaceURI())) {
                return element;
            }
        }
        return null;
    }

    /** The element at the end of the path of local names, or null. */
    public static Element at(Element root, String... path) {
        Element current = root;
        for (String name : path) {
            current = child(current, name);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /** The trimmed text at the end of the path, or null when the path or the text is missing. */
    public static String text(Element root, String... path) {
        Element element = at(root, path);
        if (element == null) {
            return null;
        }
        String text = element.getTextContent();
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** Writes one document in one namespace: elements nest by open and close, leaves carry their text. */
    public static final class Writer {

        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private final XMLStreamWriter xml;
        private final Deque<String> open = new ArrayDeque<>();

        public Writer(String namespace) {
            try {
                xml = XMLOutputFactory.newFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
                xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
                xml.setDefaultNamespace(namespace);
                xml.writeStartElement(namespace, "Document");
                xml.writeDefaultNamespace(namespace);
                open.push("Document");
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }

        public Writer open(String name) {
            try {
                xml.writeStartElement(name);
                open.push(name);
                return this;
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }

        public Writer close() {
            try {
                xml.writeEndElement();
                open.pop();
                return this;
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }

        /** A leaf element with its text; nothing is written when the text is null. */
        public Writer leaf(String name, String text) {
            if (text == null) {
                return this;
            }
            try {
                xml.writeStartElement(name);
                xml.writeCharacters(text);
                xml.writeEndElement();
                return this;
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }

        /** A leaf element with one attribute, such as an amount with its currency. */
        public Writer leaf(String name, String attribute, String value, String text) {
            try {
                xml.writeStartElement(name);
                xml.writeAttribute(attribute, value);
                xml.writeCharacters(text);
                xml.writeEndElement();
                return this;
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }

        public byte[] bytes() {
            try {
                while (!open.isEmpty()) {
                    xml.writeEndElement();
                    open.pop();
                }
                xml.writeEndDocument();
                xml.close();
                return out.toByteArray();
            } catch (XMLStreamException failure) {
                throw new IllegalStateException(failure);
            }
        }
    }
}

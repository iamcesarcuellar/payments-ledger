# 165. The rail's and the bank's XML, and their answers, are read within limits

[Español](../es/adr/0165-xml-and-answers-are-read-within-limits.md)

- Status: accepted
- Date: 2026-12-02

## Context

The ledger reads the XML messages of the rail and the files of the bank, and the simulator reads the ledger's. Both
parsers refused a document type, external entities and XInclude, which stops the known attacks of entities, but put no
limit on how deep a document nests or how long it is; and the clients of the rail and the bank read every answer whole
into memory. An answer of a few gigabytes, or a document nested a million levels, would exhaust a service before any
check of its content ran.

## Considered options

1. Leave the parsers' defaults and trust the other side.
2. A streaming parser of our own, with its own limits.
3. Keep the parsers, with a most for the depth of a document and for its length, and read every answer through one
   bounded reader.

## Decision

Option 3. A document nests at most 32 levels (the deepest message the product reads nests about a dozen), through the
JDK's own `jdk.xml.maxElementDepth`, and is at most 32 MiB long, the longest file. `BoundedBody` reads an answer up to
1 MiB for a message and 32 MiB for a file, and fails, without reading further, when there is more. A document past a
limit is not read at all, exactly as one that is not well formed. `XmlAttacksTest` tries the known attacks of XML
(external entities, an external document type, parameter entities, the expansion of entities, XInclude) on both
parsers, and the limits of depth and length.

## Consequences

- A message or a file past a limit is refused as unreadable, and its exchange fails as any exchange without an answer:
  it is tried again on its schedule, and stays visible where its operation is followed.
- The limits are constants of the code; a real rail or bank with longer files would need them raised in one place.

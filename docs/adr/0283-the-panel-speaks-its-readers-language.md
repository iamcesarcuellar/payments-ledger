# 283. The panel speaks its reader's language, and says the API's English by its type or its shape

[Español](../es/adr/0283-the-panel-speaks-its-readers-language.md)

- Status: accepted
- Date: 2026-12-09

## Context

The panel has had translation keys from its first day ([ADR 11](0011-panel-stack.md)), and only English texts. It now
has the Spanish of Colombia too. Three things a reader sees are not in its files of texts. The dates, numbers and money
it writes. The problems the API answers, whose title is a value of the API's contract. And the texts the backend writes
in English and keeps with what it made: the description of an entry or a hold that an operation made, a settlement
file's reason for being refused, a batch's last failure, a webhook attempt's error, the simulator's own names. A Spanish
screen that shows those in English mixes the two languages. And the main script carried every English text: a second
language in it would make every reader download both.

## Considered options

1. The API answers in the language of the request: its titles and its texts change from one request to another, the
   backend keeps its texts in two languages, and what it stores, an entry's description, stays in the language of the
   request that made it. The backend and the published contract change.
2. The panel says what the API sends in its reader's language: a problem by its type, which the API publishes and keeps
   for each failure; a text of the backend by its shape, the English as the backend writes it with a place for each
   value. What the panel does not recognize, it shows as it arrived.
3. The panel leaves those in English, and says so.

## Decision

Option 2.

- The languages are English and the Spanish of Colombia (`web/src/i18n/languages.ts`). Each has a file of texts with the
  same keys, the plural forms that it needs and the same places for values; `make lint` (`parity`) and the panel's unit
  tests fail otherwise. Each language's texts are a script of their own, downloaded when the language is chosen.
  English's are always downloaded too, since the backend's shapes are English's.
- The first time, the panel starts in the first of the browser's languages that it has, any Spanish being Colombia's; or
  else in English. A selector at the top of the sign-in screens and in the menu changes it, and the panel keeps the choice
  in the browser. The page says its language (`<html lang>`), for screen readers. Nothing is drawn before the language's
  texts are there.
- Dates, numbers and money are written with the language's region (`en`, `es-CO`): in Spanish, a dot between thousands,
  also of four digits, and a comma before the decimals. An amount or a rate is typed with a dot or a comma before its
  decimals. What is computed for a fixed region stays as it is, such as the cutoffs' days in Colombia's time zone
  ([ADR 117](0117-the-dashboard.md)).
- A problem is shown with the title of its type in the reader's language (`problemTitles`, one for each type of the
  catalogue); a type the panel does not know keeps the title as it arrived. Its detail was already said by its type.
- A text of the backend is matched against the English shapes (`systemTexts`), the longest first, and said in the
  reader's language with the values it carried. A value is said in the reader's language too when it has a shape of its
  own, such as an account at a bank or a rail reference. No shape has two places side by side: where one value ends and
  the next begins would not be known. A text of no known shape, such as one a person wrote, is shown as it arrived.
- The system's accounts of a reconciliation difference are named by their purpose, as on every other screen.

## Consequences

- The backend and the API's contract do not change, and the API keeps answering in English.
- A change of a text that the backend writes asks for the same change in its shape, or the panel shows the new text as
  it arrives, in English. The panel's tests say each shape in every language with the values it receives.
- What a person wrote, a description or a note, is shown as it was written, in the language it was written in.
- The main script is 586 kB minified and 185 kB compressed, under the warning's limit, set at 600 kB with its reason in
  `web/vite.config.ts`. English's texts are 123 kB and Spanish's 138 kB, each downloaded apart.
- Every screen is measured in both languages at the four widths ([ADR 147](0147-the-interface-is-checked-by-measuring-the-dom.md)),
  and the Spanish, longer, has to fit its boxes as the English does.

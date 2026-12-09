# Reconciliation against the rail's settlement file

[Español](es/reconciliation.md)

How the ledger checks itself each day against the rail, for whoever operates the reconciliation or reviews it.

The ledger keeps, in the rail clearing account (1100, an asset in COP), what each organization holds at the simulated
instant-payment rail. Every day the rail closes, it leaves each participant a settlement file of its position; the
ledger takes it, matches each of its lines with the lines of 1100, gives every difference a type, and resolves each one
that does not close on its own with an adjusting entry that one member proposes and another approves. Every peso of
1100 is accounted for by a proof of balance, which the worker measures every 10 seconds.

The rail and its settlement file are this repository's simulator: nothing here comes from or connects to any real
system, and every figure is synthetic.

## What is reconciled

The account, not a table of operations (ADR 89). Every line of 1100 (those of payments, returns and refunds, and also
those of manual entries and reversals) is explained by a line of a settlement file, by an approved adjustment, or by its
reversal; and every line of a file by a line of 1100 or by an adjustment.

## The settlement day and its file

The simulated rail settles every transfer and every return one by one and at once. It also has a settlement date that
moves only when someone closes the day, from the simulator's API (`POST /api/v1/settlement/day-closes`) or the panel's
Simulator section: one calendar day per close, with no hours and no holidays (ADR 88). Each transfer and return a
participant settles keeps the date in force when it settled; what settles while the day closes lands in that day or the
next, never in both and never in neither.

Each close writes, for every participant of the ledger, the file of that date, and leaves it in the participant's
mailbox; a participant that settled nothing gets its file too, so its numbers have no gaps. The file is a camt.053.001.08
(BankToCustomerStatement) of ISO 20022, built by this repository's code from the public definitions: it takes the
structure of the standard, and is validated against the official schema only when a person downloads that schema
([testing](testing.md#the-official-iso-20022-schemas)). It is the statement of the participant's position for the day,
not a deferred net settlement. It carries:

- a message identifier, a number per participant (from 1, without gaps) and the date;
- its period, as instants: from the cut of the participant's file before (or its enrollment) to this close's cut;
- its opening balance (the closing balance of the file before; zero for the first) and its closing balance (the opening
  plus the credits minus the debits);
- the count of its lines and the sums of its credits and debits;
- one line per transfer settled to the participant (a credit: its amount, its settlement date, the rail's transaction
  identifier and the end-to-end identifier) and per return the participant sent, whole or a refund (a debit: the
  identifier the participant gave it and that of the transfer it returns).

It carries no name, document, payment key or account number. COP only. It is written once with its SHA-256: downloading
it gives the same bytes every time.

A file's header, its balances and two of its lines, from the demo's second day (shortened; every figure is synthetic):

```xml
<Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
  <BkToCstmrStmt>
    <GrpHdr><MsgId>01a21ed113637c0885feabcc922981ce</MsgId><CreDtTm>2026-11-27T21:02:28.195Z</CreDtTm></GrpHdr>
    <Stmt>
      <Id>100003-20261128</Id>
      <ElctrncSeqNb>2</ElctrncSeqNb>
      <CreDtTm>2026-11-27T21:02:28.195Z</CreDtTm>
      <FrToDt><FrDtTm>2026-11-27T21:02:21.304Z</FrDtTm><ToDtTm>2026-11-27T21:02:28.195Z</ToDtTm></FrToDt>
      <Acct><Id><Othr><Id>100003</Id><SchmeNm><Prtry>SIMULATED-RAIL-PARTICIPANT</Prtry></SchmeNm></Othr></Id>
        <Ccy>COP</Ccy><Svcr><FinInstnId><Othr><Id>SIMULATED-RAIL</Id></Othr></FinInstnId></Svcr></Acct>
      <Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">277800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd>
        <Dt><Dt>2026-11-28</Dt></Dt></Bal>
      <Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">528100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd>
        <Dt><Dt>2026-11-28</Dt></Dt></Bal>
      <TxsSummry>
        <TtlNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum>
          <TtlNetNtry><Amt>250300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd></TtlNetNtry></TtlNtries>
        <TtlCdtNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum></TtlCdtNtries>
        <TtlDbtNtries><NbOfNtries>0</NbOfNtries><Sum>0.00</Sum></TtlDbtNtries>
      </TxsSummry>
      <Ntry>
        <NtryRef>2</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts>
        <BookgDt><DtTm>2026-11-27T21:02:26.650Z</DtTm></BookgDt><ValDt><Dt>2026-11-28</Dt></ValDt>
        <BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd>
        <NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId>
          <TxId>01a21ed1-0d49-7179-b0d6-bccbe6f5f61c</TxId></Refs></TxDtls></NtryDtls>
      </Ntry>
      <Ntry>
        <NtryRef>3</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts>
        <BookgDt><DtTm>2026-11-27T21:02:26.650Z</DtTm></BookgDt><ValDt><Dt>2026-11-28</Dt></ValDt>
        <BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd>
        <NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId>
          <TxId>01a21ed1-0d49-7179-b0d6-bccbe6f5f61c</TxId></Refs></TxDtls></NtryDtls>
      </Ntry>
    </Stmt>
  </BkToCstmrStmt>
</Document>
```

Lines 2 and 3 are the same transfer twice: the duplicate the demo asked the simulator to put. The settlement date
(2026-11-28) is the rail's own, which moves one day per close; the instants are those of the moments the demo closed the
days. A return sent is a debit (`DBIT`), its code `RETURN`, its references the participant's identifier of the return
(`AcctOwnrTxId`) and the transfer it returns (`TxId`).

## Receiving a file

The worker reads the mailbox of every organization enrolled in the rail every 30 seconds; a member with
`reconciliation.resolve` reads it at once (`POST /api/v1/reconciliation/mailbox/read`, the panel's **Read the mailbox
now**). Each entry after the organization's cursor is downloaded, signed like every message of the rail, outside any
transaction, checked against its SHA-256, and recorded once (ADR 90):

- a file kept for the first time, whole, with its SHA-256 and its lines, which never change;
- the same message with the same content: a repetition, recorded and counted, with no effect;
- the same message, or the same number, with other content: a conflict, recorded and refused.

Before anything applies, the file is validated whole: it is the organization's participant's and in COP; its count, its
sums and its closing balance agree with its lines; its number follows the file before and it opens at that file's
closing balance. A file that does not add up is kept **rejected**, with the reason, and never applied; one that arrives
before the file it follows is kept **waiting_previous**; a valid one is **validated**.

## The ledger's side

A second consumer of the movements topic, `reconciliation-movements`, keeps once each line of every organization's rail
clearing account, with the rail's reference of the operation it comes from (ADR 91), asked of payments' read-only entry
point: of a payment, the rail's transaction identifier; of a return or a refund, the identifier the organization gave it
before the rail. A line with no such operation (a manual entry) has none. The consumer has an inbox, offsets committed by
hand, retry topics and a failed topic; its lag shows in the panel's **System health** (`GET /api/v1/health`).

Two things are explained without the rail: a line and its reversal explain each other; and the lines of an adjusting
entry belong to their difference, never to anything to match.

## Matching

A file is reconciled by the worker once it is validated, the file before it is reconciled, and the ledger's copy of 1100
is complete up to the file's cut: the consumer has every line recorded before it (the ledger says so by the debits and
credits of 1100 before the cut, which the copy must equal). Meanwhile the file says it is validated and waiting. So the
consumer's delay never makes a difference up (ADR 92).

The result is a function of two sets, the lines of the files and the lines of 1100, not of the order they arrived in;
running it again changes nothing. Every line belongs to one **element** at most: an operation of the rail by its
reference and direction (a credit of the file is a debit of 1100; a debit of the file, a credit of 1100), whatever
number of lines of 1100 it has (a return with charges reaches 1100 in two); a line a file repeats; or a line of 1100
without a reference, with its reversal. What an element lacks is what the file says minus what the ledger says minus what approved
adjustments added; an element that lacks something has exactly one open difference of that amount. There are no
tolerances and no approximate matches.

The amount of a difference is what its element lacks, as an effect on the organization's position at the rail: a credit
of the file and a debit of 1100 add, a debit of the file and a credit of 1100 take away. **Positive**: the rail says the organization holds more than the ledger says. **Negative**: less.

## The five types

A classification of this product (ADR 93):

![Two lists side by side, what the ledger says and what the rail's file says. A, 50,000 in both: they match. B, only in the file: missing in the ledger. C, only in the ledger: missing in the rail. D, 10,000 in the ledger and 10,500 in the file: amount mismatch. E, once in the ledger and twice in the file: duplicate. F, in a later file, when the ledger had already adjusted it: late.](drawings/two-lists.svg)

| Type | When | Amount |
| --- | --- | --- |
| `missing_in_ledger` | A line of a file that no line of 1100 answers | What the file says |
| `missing_in_rail` | A line of 1100 recorded before the file's cut that no file carries, and that no reversal explains | Minus what the ledger says |
| `amount_mismatch` | The same reference and direction on both sides, with another amount; they stay matched | The file minus the ledger |
| `duplicate` | A line of a file whose reference and direction an earlier line, of that file or of one before, carries | What the line says |
| `late` | What was missing appears after its adjustment was approved: its entry undoes that adjustment | Minus the adjustment |

How a difference closes:

- **adjusted**, when another member approves its adjusting entry;
- **late**, on its own, with no entry and saying how long the missing part took, when it appears in a later file or the
  ledger records it after the cut, while the difference has no approved adjustment; a pending proposal is cancelled
  with that reason;
- **reversed**, on its own and with no entry, when the reversal of its line arrives.

When what arrives finds an approved adjustment, a `late` difference opens whose entry undoes it. A line held back by the
rail for a day (late) shows as missing in the rail until the next file brings it.

## Resolving: the adjusting entry

Nobody types accounts or amounts: the difference fixes them (ADR 94). The entry has two lines, for the absolute value of
the difference's amount, on accounts of the product's example chart (not the PUC nor any official catalogue):

| Case | Debit | Credit | Why |
| --- | --- | --- | --- |
| Positive: the rail says there is more | 1100 Instant-payment rail clearing | 2800 Unidentified rail funds | Not income: someone's money the ledger has not identified |
| Negative: the rail says there is less | 5300 Reconciliation adjustments | 1100 Instant-payment rail clearing | The organization bears the shortfall until it recovers it |
| Late: it undoes an earlier adjustment | The earlier entry's credit account | The earlier entry's debit account | The inverse of that entry, on its same two accounts |

After the entry, the ledger and the file say the same of that element. The entry is of kind `reconciliation_adjustment`,
its origin is the approved adjustment (one entry per adjustment, the database keeps it so; the origin type keeps an
earlier name, `reconciliation_resolution`, because sealed entries carry it), and it is never reversed by hand. It is an
internal record of this product.

**Two people** (ADR 95): a member with `reconciliation.resolve` (owner, admin, operator) proposes it, with a note;
another member with `reconciliation.approve` (owner, admin) approves it (the entry is recorded in the same transaction;
if the ledger refuses it, nothing is approved) or rejects it with a note. Whoever proposed never decides, and the
database refuses it too; whoever proposed may withdraw. One pending proposal per difference at most; rejected or
withdrawn, the difference stays open and takes another. An organization with a single member cannot approve anything.
Proposing, approving, rejecting and withdrawing carry an Idempotency-Key.

## The proof of balance

For each organization, at every moment (ADR 96):

```
balance of 1100 in the ledger = closing balance of the last reconciled file + in transit − Σ open differences
```

In transit is what the ledger recorded in 1100 after that file's cut and is not matched yet; each open difference counts
with its sign. What the equality leaves over is not one more difference: it is **unexplained**, shown with its amount on
the panel, measured by the worker every 10 seconds in the gauge `ledger.reconciliation.unexplained`, and it must be zero.
A line committed late, with an instant before the cut, shows there until the worker's next run, a few seconds later;
anything else is a defect of the product. Each reconciled file keeps its photo: the balances at that moment, the lines
matched and the differences opened by type.

## Differences put on purpose

The simulator puts differences in a participant's next file on request (ADR 97), from its API
(`PUT /api/v1/settlement/requests/<participant>`) or the panel: so many lines **omitted** (a transfer that never
appears), **phantom** (a transfer never received), **altered** (another amount), **duplicate** (twice) and **late** (in the
next day's file, with its original settlement date). It takes the file's lines in ascending order of their reference, the
kinds in the order omitted, late (transfers only), altered, duplicate (any line); no line takes two; what finds no line
left is not applied and says so. The file still adds up with itself. Every difference put is listed
(`GET /api/v1/settlement/differences`), so that each one can be checked against what reconciliation found. The mailbox
can also publish a file twice (the fault `repeated_file`).

## Where to see it

The panel's **Reconciliation** section shows the proof of balance, the files with their status and their photo, and the
differences with both sides, the entry they would record and their history; **Simulator** closes the rail's day and asks
for differences. The API is under `/api/v1/reconciliation` (settlement files, differences, adjustments, the proof and
reading the mailbox), and its facts leave as events of `ledger.reconciliation.v1` ([events](events/README.md)).

## Known limits

- **A difference that could open and close by itself.** A return that undoes charges reaches 1100 in two entries. If a run
  comes when the copy has one of them and not the other, it can open a difference, which the next run closes as late.
- **Lines that no file reconciles.** The copy of 1100 keeps the lines of every organization, also of one that is not a
  participant of the rail and has entries of its own there.

# 51. Charges are computed in integers, each rounded half up, and withholdings come first when they do not fit

[Español](../es/adr/0051-charges-in-integers-withholdings-first.md)

- Status: accepted
- Date: 2026-11-26

## Context

A merchant's payment pays a fee (a rate of the amount plus a fixed part, within an optional minimum and maximum), the
VAT on that fee, and one charge per withholding rule that is on, each a rate of the amount. Amounts reach 10^15 minor
units and must stay exact (ADR 25). On small payments the charges may not fit: a fixed part of COP 300 on a payment of
COP 100 would leave the wallet below nothing.

## Considered options

1. Decimal arithmetic (`BigDecimal`) on rates written as decimals.
2. Floating point.
3. Integers only: rates in thousandths of a percent, each charge rounded half up on its own, and a fixed order to fit
   the charges in the amount.

## Decision

Option 3.

- **Rates.** Integers from 0 to 100000 thousandths of a percent (1.2 % is 1200, 19 % is 19000); withholding rules from
  1. The rate of an amount splits the amount into a multiple of 100000 and a remainder, so that no product passes 10^15:
  `whole × rate + (rest × rate + 50000) / 100000`, which is the exact result rounded half up.
- **Each charge on its own.** The fee is its rate of the amount, rounded, plus its fixed part, then kept within its
  minimum and maximum; its VAT is the VAT rate of that rounded fee; each withholding is its rate of the amount.
- **When they do not fit.** The net never goes below zero. Withholdings go first; the fee shrinks to the largest fee
  that, with its own VAT, fits in what they leave (a fee plus its VAT never shrinks as the fee grows, so a binary search
  finds it). If the withholdings alone do not fit, which rounding can do on a few centavos, they are taken in a fixed
  order, the order their rules were created in, and each is cut to what is left. The record keeps what the rate gave and
  what was charged (ADR 50).
- **Zero.** A charge of zero is written but leaves no line in the entry; a net of zero leaves nothing to set apart
  (ADR 54) or to give back from the wallet (ADR 55).
- **Limits.** At most ten withholding rules are on at once: with the fee and its VAT, a payment's entry then has 26
  lines, well within the 100 an entry may have (ADR 21). The rates of the rules that are on add up to at most 100 %.
  Both are checked in code under the price lock and again by a deferred trigger.
- **Example rates.** The general VAT rate in Colombia is 19 % (article 468 of the Estatuto Tributario). Article 476
  lists the excluded services; its item 28 excludes the commissions received for the use of credit and debit cards,
  which is not the case of this rail, where there are no cards. The example VAT on the fee is therefore 19 %; the rate
  is configurable, zero included, and whether a fee is taxed, excluded or exempt is each operator's tax decision.
  Article 1.3.2.1.8 of Decreto 1625 de 2016 (the Decreto Único Reglamentario en Materia Tributaria) sets a withholding
  at source of 1.5 %, on account of income tax, for sales paid through credit and debit card systems. The example
  withholding rule takes that rate only to show the mechanism: it does not say that payments of this rail are subject
  to it. No organization starts with withholding rules (only the demo data switches one on, and its name says it is an
  example), and each organization decides, as its own tax matter, which withholdings apply to it. Norms consulted in
  November 2026.
- **Worked figures,** with a fee of 1.20 % plus COP 300, VAT of 19 % and one withholding of 1.5 %, in centavos:
  1 234 567 pays a fee of 44 815, VAT of 8 515 and a withholding of 18 519, net 1 162 718; 1 000 100 pays 42 001,
  7 980 and 15 002, net 935 117; 10 000 pays the withholding of 150 first, then the fee shrinks from 30 120 to 8 277
  with VAT of 1 573, net 0.

## Consequences

- Every figure is exact and reproducible from the record's base, rate and version.
- Rounding each charge on its own may differ by a centavo from rounding their sum; that is the rule, not an error.
- A fee can be cut below its minimum when a payment cannot bear it; the payments where it happened are counted
  (`ledger.pricing.fee.reduced`).

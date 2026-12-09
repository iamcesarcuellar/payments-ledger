# 25. Money in integers of the minor unit, with limits that fit a JSON number

[Español](../es/adr/0025-money-in-integers.md)

- Status: accepted; amended by [ADR 28](0028-holds-set-aside-in-the-balance.md) and [ADR 132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md)
- Date: 2026-11-26

## Context

Amounts must be exact: no rounding, no binary fractions, no silent overflow. They travel to browsers,
whose JSON numbers are IEEE doubles: integers are exact only up to 2^53 - 1.

## Considered options

1. Decimal numbers (`numeric` in the database, `BigDecimal` in Java, decimal strings in JSON).
2. Floating point.
3. Integers of each currency's minor unit (centavos for COP), `bigint` in the database, `long` in Java
   and JSON integers in the API, with limits chosen so that every value fits a JSON number.

## Decision

Option 3. The currency table says how many decimals its minor unit has.

- A line's amount: 1 to 999 999 999 999 999 (10^15 - 1). An entry's total in each currency: the same
  limit. An account's running total of debits, and of credits: at most 2^53 - 1. Each limit is a check
  constraint as well as a Java check; going past one is the error `amount-out-of-range`.
- Overflow is always an error: `bigint` arithmetic raises in PostgreSQL, and Java adds with
  `Math.addExact`. Nothing wraps.
- A decimal where an integer is expected is refused (`accept-float-as-int` off), never truncated.
- Group totals carry the balance only: turnover summed over every wallet would leave the exact range.
- The panel turns amounts into BigInt before any arithmetic and builds decimal text from digits.

## Consequences

- Exact arithmetic everywhere, and every value the API returns is exact in JavaScript.
- An account can move about 90 trillion pesos on each side in its lifetime; closing periods (a monthly
  close) would reset turnover per period long before that.
- Clients convert to and from major units themselves, using the currency's decimals.

# 155. Failed sign-ins wait longer each time, per account and per address

[Español](../es/adr/0155-failed-sign-ins-wait-longer-each-time.md)

- Status: accepted
- Date: 2026-12-02

## Context

Signing in had no limit: a client could try passwords against one account, or one password against many accounts,
as fast as the API answered. The API may run as several instances behind one address (the stack under test runs two),
so a count that one instance keeps alone is not a limit. A lock that only a person can lift lets anyone who knows an
address lock its owner out.

## Considered options

1. Lock an account after a number of failures, until someone unlocks it.
2. Count failures in each instance's memory.
3. Count failures in PostgreSQL, per account and per address, and make each failure past a few free ones wait twice as
   long as the one before, up to a longest wait; never lock for good.
4. A challenge for people (a CAPTCHA), which needs a third party.

## Decision

Option 3. An account has 5 free failures and an address 20; each further failure makes the next attempt wait 30
seconds, then 1, 2, 4 and 8 minutes, and at most 15. While a wait lasts, every attempt is answered `429
too-many-requests` with the seconds left, even with the right password, and costs nothing more. A successful sign-in
forgets the account's failures; a count nobody touched for 24 hours starts again, and the job that deletes old sessions
deletes old counts. An address nobody registered is counted exactly as one somebody did, so the answers never tell
them apart. The table keeps SHA-256 digests of the normalized address and of the client's address, never either one.

The client's address is the one the panel's web server tells the API in `X-Forwarded-For`, which it sets itself. The
API believes that header only from the proxies its setting names (`server.tomcat.remoteip.internal-proxies`, from
`LEDGER_TRUSTED_PROXIES`); by default it believes nobody. The local stack trusts its own private network.

## Consequences

- Guessing a password costs hours per account, and a password tried against many accounts from one address waits
  after 20 failures.
- Anyone can make an account wait up to 15 minutes by failing on purpose; no failure locks it for longer.
- Behind a proxy that is not named as trusted, every client shares the proxy's address and its count.
- Tests that fail on purpose many times from one address run with the address counts raised, as the stack under test
  does; the rule itself is tried in its own tests.

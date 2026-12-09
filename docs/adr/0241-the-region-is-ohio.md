# 241. The region is Ohio

[Español](../es/adr/0241-the-region-is-ohio.md)

- Status: accepted
- Date: 2026-12-06

## Context

The people who would use the product are in Colombia, where AWS has no region. How far the region is adds to every
answer; what it charges is the whole bill; and it must offer every service of the environment (ADR 240), in three zones.

| Region | From Medellín | From Bogotá | A Kafka broker, an hour |
| --- | ---: | ---: | ---: |
| Ohio (`us-east-2`) | 89 ms, to Columbus | 103 ms | $0.204 |
| Virginia (`us-east-1`) | 91 ms, to Washington | 126 ms | $0.204 |
| Mexico (`mx-central-1`) | 115 ms, to Mexico City | not looked up | $0.214 |
| São Paulo (`sa-east-1`) | 144 ms, to São Paulo | not looked up | $0.325 |

The times are the round trips between those cities that WonderNetwork published on 2026-12-06, between machines of its
own and not AWS's. The prices are of a broker `kafka.m7g.large`, the piece that weighs most in the production size, in
AWS's public list of 2026-11-26.

## Considered options

1. Virginia, the oldest region and the one with the most zones, six.
2. Ohio, with three zones.
3. Mexico, which the account has to enable first.
4. São Paulo, the one in South America.
5. Bogotá's Local Zone, which is an extension of Virginia.

## Decision

Option 2. It is the nearest of the four by those times, at the lowest price, with the three zones the production size
takes. Virginia costs the same and is as near from Medellín; Ohio is nearer from Bogotá.

## Consequences

- The region and its zones are values (`region`, `zones`); another one changes the prices, which are Ohio's (ADR 254),
  and the file of the authorities that sign the database's certificate.
- Every answer carries some 90 ms or more of distance from Colombia, which nothing here has measured.
- The data would be outside Colombia. Whether a company may keep them there is its own question to answer.
- What would change the decision: the managed services of this environment in Bogotá's zone, or a region in Colombia.

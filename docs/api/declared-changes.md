# Incompatible changes declared on purpose

`make test-contracts` compares the OpenAPI document of a branch with main's and fails on an incompatible change that is
not declared here (ADR 142). An incompatible change of `/api/v1` is one an existing client would notice; the guide's
[What changes within /api/v1](README.md#what-changes-within-apiv1) says which changes are and are not. Declaring one here
is a decision taken on purpose, with its date and its reason, before the first release or with a new version of the
API: each line below names the operation (method and path, or `components`) and the change as oasdiff describes it.

### 2026-12-02

- POST /api/v1/organization/members API removed without deprecation

  A member was added by the address of a registered account, and the answer told whether anybody had registered that
  address. People join through an invitation instead, `/api/v1/organization/invitations`, which answers alike for any
  address (ADR 156).

- POST /api/v1/organization/tokens the `scopes` request property's maxItems was set to `64`

  Every list a request takes has a most (ADR 162). There are 36 permissions, so a token that names each once stays well
  within it.

- GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId} an attempt's `outcome` value `unreachable` replaced the
  values `timeout` and `connection_error`, and its `durationMs` and `error` are null then

  An attempt that did not reach its destination told why and how long it waited: enough to map what listens where
  inside a network (ADR 172). It now says only that it was not reached, also for attempts made before the change.
  oasdiff does not see it, since the document lists no values of `outcome`; it is declared because a client that reads
  them would notice.

- POST /api/v1/webhooks a destination whose host resolves inside a network, or does not resolve, is refused with
  `webhook-url-not-allowed`

  Webhooks are sent only to public addresses (ADR 170). A destination of that kind was accepted before; one created
  then keeps its record, and its attempts are refused before they connect, shown `unreachable`.

- GET /api/v1/reports/statement.csv, GET /api/v1/reports/trial-balance.csv and GET
  /api/v1/reports/merchant-settlement.csv a text that starts with `=`, `+`, `-`, `@`, a tab or a carriage return starts
  with an apostrophe

  So that a spreadsheet does not run it as a formula (ADR 166). Amounts and the other numbers do not change.

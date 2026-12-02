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

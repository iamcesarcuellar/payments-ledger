# Incompatible changes declared on purpose

`make test-contracts` compares the OpenAPI document of a branch with main's and fails on an incompatible change that is
not declared here (ADR 142). An incompatible change of `/api/v1` is one an existing client would notice; the guide's
[What changes within /api/v1](README.md#what-changes-within-apiv1) says which changes are and are not. Declaring one here
is a decision taken on purpose, with its date and its reason, before the first release or with a new version of the
API: each line below names the operation (method and path, or `components`) and the change as oasdiff describes it.

None so far.

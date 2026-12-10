# Invariants

[Español](../../es/api/reference/invariants.md)

The ledger's own rules, evaluated, with their results and failures.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/invariants`](#get-apiv1invariants) | Reads the organization's invariants and their failures |
| [`POST /api/v1/invariants/evaluations`](#post-apiv1invariantsevaluations) | Evaluates the organization's invariants now |

## `GET /api/v1/invariants`

**Reads the organization's invariants and their failures**

Reads each rule's last result in the organization, its last finished evaluation and any evaluation running now, and the latest 50 periods during which a rule failed. The rules detect an inconsistency in the organization's own data; they neither prevent nor repair it. A rule never evaluated for the organization shows `not_evaluated`.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `invariants.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `evaluation` | object | The organization's last finished evaluation, and the one running now. |
| `evaluation.finishedAt` | string (date-time) | When that evaluation finished; null before the first. |
| `evaluation.runningSince` | string (date-time) | When the evaluation running now started; null when none runs. |
| `evaluation.runningTrigger` | string | What asked for the evaluation running now; null when none runs. `job`, `request` or `command`, as in `trigger`. |
| `evaluation.startedAt` | string (date-time) | When the organization's last finished evaluation started; null before the first. |
| `evaluation.trigger` | string | What asked for that evaluation; null before the first. `job`: the background job; `request`: a request to this API; `command`: an operator's command. |
| `failing` | integer (int64) | How many rules failed at their last evaluation. |
| `failures` | object[] | The periods during which a rule failed, open and recovered, the most recently opened first; at most 50. |
| `failures[].evaluations` | integer (int32) | How many evaluations found the rule failing in this period, from 1. |
| `failures[].examples` | string[] | Identifiers of what did not meet the rule at the latest failing evaluation, at most 10 unless configured otherwise. |
| `failures[].failingSince` | string (date-time) | When the evaluation that first found the rule failing finished. |
| `failures[].firstFigures` | object | The figures of the first failing evaluation, by name, in the order of their names. |
| `failures[].id` | string (uuid) | The failure's identifier. |
| `failures[].invariant` | string | The rule that failed, by its stable name. One of `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` and `seal-chain-verifies`. |
| `failures[].lastFigures` | object | The figures of the latest failing evaluation, by name, in the order of their names. |
| `failures[].lastSeenAt` | string (date-time) | When the latest evaluation that found it failing finished. |
| `failures[].recoveredAt` | string (date-time) | When the first evaluation that found the rule holding again finished; null while it still fails. A result of `not_evaluable` leaves the failure open. |
| `notEvaluable` | integer (int64) | How many rules could not be evaluated at their last evaluation. |
| `organizationId` | string (uuid) | The organization's identifier. |
| `rules` | object[] | Every rule with its last result, in the order the `invariant` values are listed. |
| `rules[].checkedSince` | string (date-time) | Since when every fact must have its event: an older fact may have lost it to the purge of published events, and is checked only for duplicated events. Set only for `one-event-per-fact` once evaluated; null otherwise. |
| `rules[].evaluatedAt` | string (date-time) | When the rule was last evaluated; null before its first evaluation. |
| `rules[].examples` | string[] | Identifiers of what does not meet the rule, such as entries or accounts, at most 10 unless configured otherwise; empty unless the rule fails. |
| `rules[].figures` | object | The numbers the rule compared, by name, in the order of their names; empty before its first evaluation. A rule that several modules check prefixes each name with the module's name and a dot. |
| `rules[].invariant` | string | The rule's stable name. One of `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` and `seal-chain-verifies`. |
| `rules[].note` | string | A code that qualifies the result, or null. `not_enrolled`: the organization is not enrolled in the reconciliation, and the rule holds with nothing to check; `no_file_yet`: no settlement file of the organization has been reconciled yet. |
| `rules[].reason` | string | Why the rule could not be evaluated, as a code, or several joined by commas; null unless `status` is `not_evaluable`. `part_missing`: the check of one of its parts was not present where it was evaluated; `check_error`: a check ended in an error; `projection_rebuilding`: the movements projection is being rebuilt; `projection_behind`: lines are still on their way to the projection; `lag_not_measured`: the lag of the projection's consumer has no fresh measurement. |
| `rules[].requirement` | string | What the rule requires, in one sentence. |
| `rules[].status` | string | The rule's last result. `holds`: the data meets the rule; `not_evaluable`: it could not be evaluated, and `reason` says why; `fails`: the data does not meet it; `not_evaluated`: it was never evaluated for the organization. |
| `rules[].trigger` | string | What asked for the rule's last evaluation; null before its first. `job`: the background job; `request`: a request to this API; `command`: an operator's command. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/invariants"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "evaluation": {
    "startedAt": "2026-12-02T15:19:45Z",
    "finishedAt": "2026-12-02T15:19:45Z",
    "trigger": "request",
    "runningSince": null,
    "runningTrigger": null
  },
  "rules": [
    {
      "invariant": "entries-balance",
      "requirement": "Every entry balances in each of its currencies, and the ledger's debits equal its credits in each currency.",
      "status": "holds",
      "figures": {
        "COP.credits": 3953311595,
        "COP.debits": 3953311595,
        "currenciesUnbalanced": 0,
        "entries": 43,
        "entriesUnbalanced": 0,
        "entriesWithoutTheirLines": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    },
    {
      "invariant": "balances-match-lines",
      "requirement": "In every account, the materialized balance plus what waits to be folded into it is the sum of its lines.",
      "status": "holds",
      "figures": {
        "accounts": 20,
        "accountsDifferent": 0,
        "lines": 0,
        "materialized": 0,
        "pending": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    },
    {
      "invariant": "held-matches-holds",
      "requirement": "In every account, what is held is the sum of its active holds.",
      "status": "holds",
      "figures": {
        "accountsDifferent": 0,
        "activeHoldCount": 10,
        "activeHolds": 44389208,
        "activeHoldsOfAccountsDifferent": 0,
        "held": 44389208,
        "heldOfAccountsDifferent": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    }
  ],
  "failing": 0,
  "notEvaluable": 0,
  "failures": []
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/invariants.json) has them whole.

## `POST /api/v1/invariants/evaluations`

**Evaluates the organization's invariants now**

Evaluates every rule in the organization now, and waits for the results at most 10 seconds unless configured otherwise. Answers 200 with the new results. Answers 202 when the evaluation goes on past the wait: it keeps its results when it ends, and the answer holds the ones kept before. Answers 202 also when another evaluation of the organization runs: none is started, and `evaluation.runningSince` says since when that one runs.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `invariants.evaluate`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200` or `202`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `evaluation` | object | The organization's last finished evaluation, and the one running now. |
| `evaluation.finishedAt` | string (date-time) | When that evaluation finished; null before the first. |
| `evaluation.runningSince` | string (date-time) | When the evaluation running now started; null when none runs. |
| `evaluation.runningTrigger` | string | What asked for the evaluation running now; null when none runs. `job`, `request` or `command`, as in `trigger`. |
| `evaluation.startedAt` | string (date-time) | When the organization's last finished evaluation started; null before the first. |
| `evaluation.trigger` | string | What asked for that evaluation; null before the first. `job`: the background job; `request`: a request to this API; `command`: an operator's command. |
| `failing` | integer (int64) | How many rules failed at their last evaluation. |
| `failures` | object[] | The periods during which a rule failed, open and recovered, the most recently opened first; at most 50. |
| `failures[].evaluations` | integer (int32) | How many evaluations found the rule failing in this period, from 1. |
| `failures[].examples` | string[] | Identifiers of what did not meet the rule at the latest failing evaluation, at most 10 unless configured otherwise. |
| `failures[].failingSince` | string (date-time) | When the evaluation that first found the rule failing finished. |
| `failures[].firstFigures` | object | The figures of the first failing evaluation, by name, in the order of their names. |
| `failures[].id` | string (uuid) | The failure's identifier. |
| `failures[].invariant` | string | The rule that failed, by its stable name. One of `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` and `seal-chain-verifies`. |
| `failures[].lastFigures` | object | The figures of the latest failing evaluation, by name, in the order of their names. |
| `failures[].lastSeenAt` | string (date-time) | When the latest evaluation that found it failing finished. |
| `failures[].recoveredAt` | string (date-time) | When the first evaluation that found the rule holding again finished; null while it still fails. A result of `not_evaluable` leaves the failure open. |
| `notEvaluable` | integer (int64) | How many rules could not be evaluated at their last evaluation. |
| `organizationId` | string (uuid) | The organization's identifier. |
| `rules` | object[] | Every rule with its last result, in the order the `invariant` values are listed. |
| `rules[].checkedSince` | string (date-time) | Since when every fact must have its event: an older fact may have lost it to the purge of published events, and is checked only for duplicated events. Set only for `one-event-per-fact` once evaluated; null otherwise. |
| `rules[].evaluatedAt` | string (date-time) | When the rule was last evaluated; null before its first evaluation. |
| `rules[].examples` | string[] | Identifiers of what does not meet the rule, such as entries or accounts, at most 10 unless configured otherwise; empty unless the rule fails. |
| `rules[].figures` | object | The numbers the rule compared, by name, in the order of their names; empty before its first evaluation. A rule that several modules check prefixes each name with the module's name and a dot. |
| `rules[].invariant` | string | The rule's stable name. One of `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` and `seal-chain-verifies`. |
| `rules[].note` | string | A code that qualifies the result, or null. `not_enrolled`: the organization is not enrolled in the reconciliation, and the rule holds with nothing to check; `no_file_yet`: no settlement file of the organization has been reconciled yet. |
| `rules[].reason` | string | Why the rule could not be evaluated, as a code, or several joined by commas; null unless `status` is `not_evaluable`. `part_missing`: the check of one of its parts was not present where it was evaluated; `check_error`: a check ended in an error; `projection_rebuilding`: the movements projection is being rebuilt; `projection_behind`: lines are still on their way to the projection; `lag_not_measured`: the lag of the projection's consumer has no fresh measurement. |
| `rules[].requirement` | string | What the rule requires, in one sentence. |
| `rules[].status` | string | The rule's last result. `holds`: the data meets the rule; `not_evaluable`: it could not be evaluated, and `reason` says why; `fails`: the data does not meet it; `not_evaluated`: it was never evaluated for the organization. |
| `rules[].trigger` | string | What asked for the rule's last evaluation; null before its first. `job`: the background job; `request`: a request to this API; `command`: an operator's command. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/invariants/evaluations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "evaluation": {
    "startedAt": "2026-12-02T15:19:45Z",
    "finishedAt": "2026-12-02T15:19:45Z",
    "trigger": "request",
    "runningSince": null,
    "runningTrigger": null
  },
  "rules": [
    {
      "invariant": "entries-balance",
      "requirement": "Every entry balances in each of its currencies, and the ledger's debits equal its credits in each currency.",
      "status": "holds",
      "figures": {
        "COP.credits": 3953311595,
        "COP.debits": 3953311595,
        "currenciesUnbalanced": 0,
        "entries": 43,
        "entriesUnbalanced": 0,
        "entriesWithoutTheirLines": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    },
    {
      "invariant": "balances-match-lines",
      "requirement": "In every account, the materialized balance plus what waits to be folded into it is the sum of its lines.",
      "status": "holds",
      "figures": {
        "accounts": 20,
        "accountsDifferent": 0,
        "lines": 0,
        "materialized": 0,
        "pending": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    },
    {
      "invariant": "held-matches-holds",
      "requirement": "In every account, what is held is the sum of its active holds.",
      "status": "holds",
      "figures": {
        "accountsDifferent": 0,
        "activeHoldCount": 10,
        "activeHolds": 44389208,
        "activeHoldsOfAccountsDifferent": 0,
        "held": 44389208,
        "heldOfAccountsDifferent": 0
      },
      "examples": [],
      "reason": null,
      "note": null,
      "checkedSince": null,
      "evaluatedAt": "2026-12-02T15:19:45Z",
      "trigger": "request"
    }
  ],
  "failing": 0,
  "notEvaluable": 0,
  "failures": []
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/invariants.json) has them whole.

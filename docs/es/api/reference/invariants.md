# Invariantes

[English](../../../api/reference/invariants.md) <!-- source: sha256 8bd1ffb067e12ad6 -->

Las reglas propias del libro mayor, evaluadas, con sus resultados y sus fallas.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/invariants`](#get-apiv1invariants) | Lee las invariantes de la organización y sus fallas |
| [`POST /api/v1/invariants/evaluations`](#post-apiv1invariantsevaluations) | Evalúa ahora las invariantes de la organización |

## `GET /api/v1/invariants`

**Lee las invariantes de la organización y sus fallas**

Lee el último resultado de cada regla en la organización, su última evaluación terminada y cualquier evaluación en curso ahora, y los últimos 50 periodos durante los que una regla no se cumplió. Las reglas detectan una inconsistencia en los datos de la propia organización; no la evitan ni la reparan. Una regla que nunca se evaluó para la organización muestra `not_evaluated`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `invariants.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `evaluation` | object | La última evaluación terminada de la organización, y la que está en curso ahora. |
| `evaluation.finishedAt` | string (date-time) | Cuándo terminó esa evaluación; null antes de la primera. |
| `evaluation.runningSince` | string (date-time) | Cuándo empezó la evaluación que está en curso; null cuando no hay ninguna en curso. |
| `evaluation.runningTrigger` | string | Qué pidió la evaluación que está en curso; null cuando no hay ninguna en curso. `job`, `request` o `command`, como en `trigger`. |
| `evaluation.startedAt` | string (date-time) | Cuándo empezó la última evaluación terminada de la organización; null antes de la primera. |
| `evaluation.trigger` | string | Qué pidió esa evaluación; null antes de la primera. `job`: el trabajo de fondo; `request`: una solicitud a esta API; `command`: un comando de quien opera el producto. |
| `failing` | integer (int64) | Cuántas reglas no se cumplieron en su última evaluación. |
| `failures` | object[] | Los periodos durante los que una regla no se cumplió, abiertos y recuperados, primero el que se abrió más recientemente; como mucho 50. |
| `failures[].evaluations` | integer (int32) | Cuántas evaluaciones encontraron que la regla no se cumplía en este periodo, desde 1. |
| `failures[].examples` | string[] | Identificadores de lo que no cumplía la regla en la última evaluación en la que no se cumplió, como mucho 10, salvo que se configure otro valor. |
| `failures[].failingSince` | string (date-time) | Cuándo terminó la primera evaluación que encontró que la regla no se cumplía. |
| `failures[].firstFigures` | object | Las cifras de la primera evaluación en la que no se cumplió, por nombre, en el orden de sus nombres. |
| `failures[].id` | string (uuid) | El identificador de la falla. |
| `failures[].invariant` | string | La regla que no se cumplió, por su nombre estable. Una de `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` y `seal-chain-verifies`. |
| `failures[].lastFigures` | object | Las cifras de la última evaluación en la que no se cumplió, por nombre, en el orden de sus nombres. |
| `failures[].lastSeenAt` | string (date-time) | Cuándo terminó la última evaluación que encontró que no se cumplía. |
| `failures[].recoveredAt` | string (date-time) | Cuándo terminó la primera evaluación que encontró que la regla volvía a cumplirse; null mientras todavía no se cumple. Un resultado `not_evaluable` deja la falla abierta. |
| `notEvaluable` | integer (int64) | Cuántas reglas no se pudieron evaluar en su última evaluación. |
| `organizationId` | string (uuid) | El identificador de la organización. |
| `rules` | object[] | Cada regla con su último resultado, en el orden en que se listan los valores de `invariant`. |
| `rules[].checkedSince` | string (date-time) | Desde cuándo cada hecho debe tener su evento: un hecho más antiguo puede haberlo perdido con la purga de los eventos publicados, y de él solo se buscan eventos duplicados. Solo tiene valor en `one-event-per-fact`, una vez evaluada; null en otro caso. |
| `rules[].evaluatedAt` | string (date-time) | Cuándo se evaluó la regla por última vez; null antes de su primera evaluación. |
| `rules[].examples` | string[] | Identificadores de lo que no cumple la regla, como asientos o cuentas, como mucho 10, salvo que se configure otro valor; una lista vacía salvo que la regla no se cumpla. |
| `rules[].figures` | object | Los números que comparó la regla, por nombre, en el orden de sus nombres; ninguno antes de su primera evaluación. Una regla que comprueban varios módulos antepone a cada nombre el nombre del módulo y un punto. |
| `rules[].invariant` | string | El nombre estable de la regla. Uno de `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` y `seal-chain-verifies`. |
| `rules[].note` | string | Un código que matiza el resultado, o null. `not_enrolled`: la organización no está inscrita en la conciliación, y la regla se cumple sin nada que comprobar; `no_file_yet`: todavía no se ha conciliado ningún archivo de liquidación de la organización. |
| `rules[].reason` | string | Por qué no se pudo evaluar la regla, como un código, o varios unidos por comas; null salvo que `status` sea `not_evaluable`. `part_missing`: la comprobación de una de sus partes no estaba presente donde se evaluó; `check_error`: una comprobación terminó en un error; `projection_rebuilding`: la proyección de movimientos se está reconstruyendo; `projection_behind`: todavía hay líneas en camino hacia la proyección; `lag_not_measured`: el atraso del consumidor de la proyección no tiene una medición reciente. |
| `rules[].requirement` | string | Lo que exige la regla, en una frase. |
| `rules[].status` | string | El último resultado de la regla. `holds`: los datos cumplen la regla; `not_evaluable`: no se pudo evaluar, y `reason` dice por qué; `fails`: los datos no la cumplen; `not_evaluated`: nunca se evaluó para la organización. |
| `rules[].trigger` | string | Qué pidió la última evaluación de la regla; null antes de la primera. `job`: el trabajo de fondo; `request`: una solicitud a esta API; `command`: un comando de quien opera el producto. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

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

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/invariants.json) las trae enteras.

## `POST /api/v1/invariants/evaluations`

**Evalúa ahora las invariantes de la organización**

Evalúa ahora cada regla en la organización, y espera los resultados como mucho 10 segundos, salvo que se configure otro valor. Responde 200 con los resultados nuevos. Responde 202 cuando la evaluación sigue después de la espera: guarda sus resultados cuando termina, y la respuesta lleva los que estaban guardados antes. Responde 202 también cuando otra evaluación de la organización está en curso: no se empieza ninguna, y `evaluation.runningSince` dice desde cuándo está en curso esa otra.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `invariants.evaluate`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200` o `202`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `evaluation` | object | La última evaluación terminada de la organización, y la que está en curso ahora. |
| `evaluation.finishedAt` | string (date-time) | Cuándo terminó esa evaluación; null antes de la primera. |
| `evaluation.runningSince` | string (date-time) | Cuándo empezó la evaluación que está en curso; null cuando no hay ninguna en curso. |
| `evaluation.runningTrigger` | string | Qué pidió la evaluación que está en curso; null cuando no hay ninguna en curso. `job`, `request` o `command`, como en `trigger`. |
| `evaluation.startedAt` | string (date-time) | Cuándo empezó la última evaluación terminada de la organización; null antes de la primera. |
| `evaluation.trigger` | string | Qué pidió esa evaluación; null antes de la primera. `job`: el trabajo de fondo; `request`: una solicitud a esta API; `command`: un comando de quien opera el producto. |
| `failing` | integer (int64) | Cuántas reglas no se cumplieron en su última evaluación. |
| `failures` | object[] | Los periodos durante los que una regla no se cumplió, abiertos y recuperados, primero el que se abrió más recientemente; como mucho 50. |
| `failures[].evaluations` | integer (int32) | Cuántas evaluaciones encontraron que la regla no se cumplía en este periodo, desde 1. |
| `failures[].examples` | string[] | Identificadores de lo que no cumplía la regla en la última evaluación en la que no se cumplió, como mucho 10, salvo que se configure otro valor. |
| `failures[].failingSince` | string (date-time) | Cuándo terminó la primera evaluación que encontró que la regla no se cumplía. |
| `failures[].firstFigures` | object | Las cifras de la primera evaluación en la que no se cumplió, por nombre, en el orden de sus nombres. |
| `failures[].id` | string (uuid) | El identificador de la falla. |
| `failures[].invariant` | string | La regla que no se cumplió, por su nombre estable. Una de `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` y `seal-chain-verifies`. |
| `failures[].lastFigures` | object | Las cifras de la última evaluación en la que no se cumplió, por nombre, en el orden de sus nombres. |
| `failures[].lastSeenAt` | string (date-time) | Cuándo terminó la última evaluación que encontró que no se cumplía. |
| `failures[].recoveredAt` | string (date-time) | Cuándo terminó la primera evaluación que encontró que la regla volvía a cumplirse; null mientras todavía no se cumple. Un resultado `not_evaluable` deja la falla abierta. |
| `notEvaluable` | integer (int64) | Cuántas reglas no se pudieron evaluar en su última evaluación. |
| `organizationId` | string (uuid) | El identificador de la organización. |
| `rules` | object[] | Cada regla con su último resultado, en el orden en que se listan los valores de `invariant`. |
| `rules[].checkedSince` | string (date-time) | Desde cuándo cada hecho debe tener su evento: un hecho más antiguo puede haberlo perdido con la purga de los eventos publicados, y de él solo se buscan eventos duplicados. Solo tiene valor en `one-event-per-fact`, una vez evaluada; null en otro caso. |
| `rules[].evaluatedAt` | string (date-time) | Cuándo se evaluó la regla por última vez; null antes de su primera evaluación. |
| `rules[].examples` | string[] | Identificadores de lo que no cumple la regla, como asientos o cuentas, como mucho 10, salvo que se configure otro valor; una lista vacía salvo que la regla no se cumpla. |
| `rules[].figures` | object | Los números que comparó la regla, por nombre, en el orden de sus nombres; ninguno antes de su primera evaluación. Una regla que comprueban varios módulos antepone a cada nombre el nombre del módulo y un punto. |
| `rules[].invariant` | string | El nombre estable de la regla. Uno de `entries-balance`, `balances-match-lines`, `held-matches-holds`, `available-not-negative`, `one-event-per-fact`, `projection-matches-ledger`, `operations-have-entries`, `reconciliation-explained` y `seal-chain-verifies`. |
| `rules[].note` | string | Un código que matiza el resultado, o null. `not_enrolled`: la organización no está inscrita en la conciliación, y la regla se cumple sin nada que comprobar; `no_file_yet`: todavía no se ha conciliado ningún archivo de liquidación de la organización. |
| `rules[].reason` | string | Por qué no se pudo evaluar la regla, como un código, o varios unidos por comas; null salvo que `status` sea `not_evaluable`. `part_missing`: la comprobación de una de sus partes no estaba presente donde se evaluó; `check_error`: una comprobación terminó en un error; `projection_rebuilding`: la proyección de movimientos se está reconstruyendo; `projection_behind`: todavía hay líneas en camino hacia la proyección; `lag_not_measured`: el atraso del consumidor de la proyección no tiene una medición reciente. |
| `rules[].requirement` | string | Lo que exige la regla, en una frase. |
| `rules[].status` | string | El último resultado de la regla. `holds`: los datos cumplen la regla; `not_evaluable`: no se pudo evaluar, y `reason` dice por qué; `fails`: los datos no la cumplen; `not_evaluated`: nunca se evaluó para la organización. |
| `rules[].trigger` | string | Qué pidió la última evaluación de la regla; null antes de la primera. `job`: el trabajo de fondo; `request`: una solicitud a esta API; `command`: un comando de quien opera el producto. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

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

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/invariants.json) las trae enteras.

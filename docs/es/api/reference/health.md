# Salud

[English](../../../api/reference/health.md) <!-- source: sha256 f317149eb1bf8109 -->

La salud del sistema: la bandeja de salida, los consumidores, las proyecciones y los trabajos.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/health`](#get-apiv1health) | Lee la salud del sistema |

## `GET /api/v1/health`

**Lee la salud del sistema**

Lee lo que espera ahora en la bandeja de salida, qué tan atrasado va cada consumidor según la última medición, en qué punto está la proyección de movimientos, y cada trabajo de fondo según la última medición. Cada parte tiene un estado, `ok`, `attention` o `bad`; los de la bandeja de salida, los consumidores y los trabajos salen de umbrales que son parámetros, y una medición más antigua que el umbral de antigüedad se marca como antigua en lugar de pasar por una cifra de ahora. Estas cifras son conteos y edades de todas las organizaciones, nunca datos de una sola organización; solo las invariantes, que se muestran a quien llama si puede verlas, son de la propia organización. Responder nunca espera a Kafka ni al worker.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `events.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checkedAt` | string (date-time) | Cuándo se leyó la salud. |
| `consumers` | object[] | Los consumidores, según la última medición, por nombre. |
| `consumers[].consumer` | string | El nombre del consumidor. |
| `consumers[].failed` | integer (int64) | Cuántos eventos esperan en su tópico de fallidos, todavía sin reprocesar. |
| `consumers[].lag` | integer (int64) | Cuántos eventos de sus tópicos todavía no ha confirmado, en todas sus particiones. |
| `consumers[].measuredAt` | string (date-time) | Cuándo se tomó la medición más antigua de sus particiones. |
| `consumers[].partitions` | object[] | Las particiones que lee, por tópico y número de partición. |
| `consumers[].partitions[].committedOffset` | integer (int64) | El offset que el consumidor ha confirmado en la partición. |
| `consumers[].partitions[].endOffset` | integer (int64) | El offset final de la partición cuando se midió. |
| `consumers[].partitions[].lag` | integer (int64) | `endOffset` menos `committedOffset`, nunca por debajo de 0. |
| `consumers[].partitions[].partition` | integer (int32) | El número de la partición en el tópico, desde 0. |
| `consumers[].partitions[].topic` | string | El nombre del tópico. |
| `consumers[].retrying` | integer (int64) | Cuántos eventos esperan en sus tópicos de reintentos. |
| `consumers[].stale` | boolean | Si su medición es antigua: más antigua que `staleAfterSeconds`. |
| `consumers[].state` | string | El estado del consumidor. `ok`: nada de lo siguiente; `attention`: su atraso llega a `consumerAttentionLag`, o hay eventos esperando en sus tópicos de reintentos; `bad`: su medición es antigua, un evento espera en su tópico de fallidos, o su atraso llega a `consumerBadLag`. |
| `invariants` | object | Las invariantes de la organización, según sus últimos resultados; null si quien llama no puede ver las invariantes. |
| `invariants.evaluatedAt` | string (date-time) | Cuándo se evaluó el más reciente de esos resultados; null antes de la primera evaluación. |
| `invariants.failing` | integer (int64) | Cuántas reglas no se cumplieron en su última evaluación. |
| `invariants.holding` | integer (int64) | Cuántas reglas se cumplieron en su última evaluación. |
| `invariants.notEvaluable` | integer (int64) | Cuántas reglas no se pudieron evaluar en su última evaluación. |
| `invariants.notEvaluated` | integer (int64) | Cuántas reglas nunca se evaluaron para la organización. |
| `invariants.organizationId` | string (uuid) | El identificador de la organización. |
| `invariants.rules` | integer (int32) | Cuántas reglas hay: 9. |
| `invariants.state` | string | El estado de las invariantes de la organización. `ok`: cada regla se cumple; `attention`: ninguna deja de cumplirse, pero una no se pudo evaluar, o nunca se evaluó; `bad`: al menos una no se cumple. |
| `jobs` | object[] | Los trabajos de fondo, según la última medición, por nombre. |
| `jobs[].details` | object | Otros conteos del trabajo, por nombre. |
| `jobs[].enabled` | boolean | Si el trabajo está encendido. |
| `jobs[].job` | string | El nombre del trabajo. |
| `jobs[].lastFailedAt` | string (date-time) | Cuándo falló el trabajo por última vez; null si nunca falló. |
| `jobs[].lastFailure` | string | El nombre de la clase de la última falla del trabajo, sin su paquete (una clase anónima lo conserva, y una falla sin excepción es `Unknown`); null si nunca falló. |
| `jobs[].lastSucceededAt` | string (date-time) | Cuándo terminó bien el trabajo por última vez; null si nunca lo hizo. |
| `jobs[].measuredAt` | string (date-time) | Cuándo se midió el trabajo por última vez. |
| `jobs[].oldestPendingAgeSeconds` | number (double) | Cuánto ha esperado el más antiguo de ellos, en segundos, con precisión de milisegundo; 0 cuando ninguno espera. |
| `jobs[].oldestPendingAt` | string (date-time) | Desde cuándo espera el más antiguo de ellos; null cuando ninguno espera. |
| `jobs[].pending` | integer (int64) | Cuántos elementos esperan al trabajo. |
| `jobs[].stale` | boolean | Si la medición es antigua: más antigua que `staleAfterSeconds`. |
| `jobs[].state` | string | El estado del trabajo. `ok`: nada de lo siguiente; `attention`: está apagado, su última corrida falló, o su elemento pendiente más antiguo ha esperado `jobAttentionSeconds`, o ha pasado ese tiempo sin terminar bien; `bad`: su medición es antigua, su elemento pendiente más antiguo ha esperado `jobBadSeconds`, o, encendido, ha pasado ese mismo tiempo sin terminar bien. |
| `outbox` | object | Lo que espera en la bandeja de salida, leído ahora. |
| `outbox.measuredAt` | string (date-time) | Cuándo se leyó la bandeja de salida: ahora. |
| `outbox.oldestPendingAgeSeconds` | number (double) | Cuánto ha esperado el más antiguo de ellos, en segundos, con precisión de milisegundo; 0 cuando ninguno espera. |
| `outbox.oldestPendingAt` | string (date-time) | Cuándo se escribió el más antiguo de ellos; null cuando ninguno espera. |
| `outbox.pending` | integer (int64) | Cuántos eventos esperan para publicarse, de todas las organizaciones. |
| `outbox.stale` | boolean | Siempre false: la bandeja de salida se lee ahora, nunca de una medición antigua. |
| `outbox.state` | string | El estado de la bandeja de salida. `ok`: nada espera, o el evento más antiguo ha esperado menos de `outboxAttentionSeconds`; `attention`: ha esperado al menos ese tiempo; `bad`: ha esperado al menos `outboxBadSeconds`. |
| `projections` | object[] | Las proyecciones: solo `movements`. |
| `projections[].generation` | integer (int32) | Cuántas reconstrucciones de la proyección han empezado: 0 antes de la primera. |
| `projections[].measuredAt` | string (date-time) | Cuándo se leyó el estado de la proyección: ahora. |
| `projections[].name` | string | El nombre de la proyección; `movements` es la única. |
| `projections[].rebuildFinishedAt` | string (date-time) | Cuándo terminó la última reconstrucción; null mientras hay una en curso, y antes de la primera. |
| `projections[].rebuildStartedAt` | string (date-time) | Cuándo empezó la última reconstrucción; null antes de la primera. |
| `projections[].state` | string | El estado de la proyección. `ok`: no hay ninguna reconstrucción en curso; `attention`: hay una reconstrucción en curso. |
| `projections[].status` | string | En qué punto está la proyección. `ready`: no hay ninguna reconstrucción en curso; `rebuilding`: se está reconstruyendo desde el principio de su tópico. |
| `state` | string | El peor de los estados de las partes, incluido el de las invariantes cuando se muestran. `ok`: cada parte está bien; `attention`: una parte pide atención y ninguna está mal; `bad`: una parte está mal. |
| `thresholds` | object | Los umbrales con los que se fijan los estados, tal como están configurados. |
| `thresholds.consumerAttentionLag` | integer (int64) | El atraso, en eventos, a partir del cual un consumidor pide atención: 100, salvo que se configure otro valor. |
| `thresholds.consumerBadLag` | integer (int64) | El atraso, en eventos, a partir del cual un consumidor está mal: 1.000, salvo que se configure otro valor. |
| `thresholds.jobAttentionSeconds` | integer (int64) | Cuánto tiempo, en segundos, puede esperar el elemento pendiente más antiguo de un trabajo, o pasar el trabajo sin terminar bien, antes de que pida atención: 120, salvo que se configure otro valor. |
| `thresholds.jobBadSeconds` | integer (int64) | Cuánto tiempo, en segundos, puede esperar el elemento pendiente más antiguo de un trabajo, o pasar sin terminar bien un trabajo que está encendido, antes de que esté mal: 600, salvo que se configure otro valor. |
| `thresholds.outboxAttentionSeconds` | integer (int64) | Cuánto tiempo puede esperar el evento más antiguo en la bandeja de salida, en segundos, antes de que la bandeja de salida pida atención: 30, salvo que se configure otro valor. |
| `thresholds.outboxBadSeconds` | integer (int64) | Cuánto tiempo puede esperar el evento más antiguo en la bandeja de salida, en segundos, antes de que la bandeja de salida esté mal: 120, salvo que se configure otro valor. |
| `thresholds.staleAfterSeconds` | integer (int64) | Qué tan antigua puede ser una medición, en segundos, antes de que se marque como antigua: 60, salvo que se configure otro valor. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/health"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "state": "ok",
  "checkedAt": "2026-12-02T15:00:03Z",
  "thresholds": {
    "staleAfterSeconds": 60,
    "outboxAttentionSeconds": 30,
    "outboxBadSeconds": 120,
    "consumerAttentionLag": 100,
    "consumerBadLag": 1000,
    "jobAttentionSeconds": 120,
    "jobBadSeconds": 600
  },
  "outbox": {
    "state": "ok",
    "pending": 0,
    "oldestPendingAt": null,
    "oldestPendingAgeSeconds": 0,
    "measuredAt": "2026-12-02T15:59:59Z",
    "stale": false
  },
  "consumers": [
    {
      "consumer": "movements-projection",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.movements-projection.failed",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements-projection.retry.1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements-projection.retry.2",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    },
    {
      "consumer": "reconciliation-movements",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.movements.v1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements.v1",
          "partition": 1,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements.v1",
          "partition": 2,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    },
    {
      "consumer": "webhooks",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.payments.v1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.payments.v1",
          "partition": 1,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.payments.v1",
          "partition": 2,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    }
  ],
  "projections": [
    {
      "name": "movements",
      "state": "ok",
      "status": "ready",
      "generation": 0,
      "rebuildStartedAt": null,
      "rebuildFinishedAt": null,
      "measuredAt": "2026-12-02T15:59:59Z"
    }
  ],
  "jobs": [
    {
      "job": "balance-folding",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    },
    {
      "job": "hold-expiry",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    },
    {
      "job": "invariant-evaluation",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    }
  ],
  "invariants": {
    "organizationId": "019ae000-0000-7000-8000-000000000041",
    "state": "ok",
    "rules": 9,
    "holding": 9,
    "failing": 0,
    "notEvaluable": 0,
    "notEvaluated": 0,
    "evaluatedAt": "2026-12-02T15:00:01Z"
  }
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/health.json) las trae enteras.

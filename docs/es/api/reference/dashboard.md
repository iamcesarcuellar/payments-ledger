# Tablero

[English](../../../api/reference/dashboard.md) <!-- source: sha256 b66bd49e6bca84bc -->

Lo que pide atención, y la actividad de los periodos recientes.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/attention`](#get-apiv1attention) | Lista lo que pide atención en la organización |
| [`GET /api/v1/movements/activity`](#get-apiv1movementsactivity) | Lee la actividad de la organización por periodo, hora y día |

## `GET /api/v1/attention`

**Lista lo que pide atención en la organización**

Lee, de cada módulo que quien llama puede ver, lo que pide atención ahora: las diferencias de conciliación abiertas y los ajustes que esperan una decisión, las dispersiones demoradas, los destinos del webhook desactivados y las entregas fallidas, las invariantes que no se cumplen, los asientos que esperan un sello por más tiempo que un margen, y los tokens de API a punto de vencer. Lo que quien llama no puede ver no se lee ni se responde. Cada elemento dice cuántos hay y, cuando lo tiene, su instante más antiguo o más próximo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `dashboard.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `asOf` | string (date-time) | Cuándo se leyeron los elementos. |
| `items` | object[] | Los elementos, en el orden de `kind`. |
| `items[].canApprove` | integer (int64) | Cuántos de los ajustes que esperan puede aprobar quien llama: ninguno que haya propuesto, ni uno que haya propuesto un token de API que creó; 0 si quien llama no puede aprobar ajustes. Null para los demás tipos. |
| `items[].count` | integer (int64) | Cuántos hay; 0 cuando no hay ninguno. |
| `items[].kind` | string | Lo que cuenta el elemento. Un elemento solo aparece para quien llama si puede ver aquello de lo que trata, aun cuando su conteo es 0, y los dos elementos de la conciliación solo cuando la organización participa en la conciliación. `differences_open`: las diferencias de conciliación todavía abiertas; `adjustments_pending`: los ajustes que esperan una decisión; `payouts_late`: las dispersiones que siguen solicitadas, incluidas en un lote o enviadas y que se solicitaron antes del corte anterior al último que ya pasó; `webhook_destinations_disabled`: los destinos del webhook que están desactivados; `webhook_deliveries_failed`: las entregas de webhooks que fallaron; `invariants_failing`: las invariantes que no se cumplen en su último resultado; `entries_waiting_for_seal`: los asientos que todavía no están en ningún sello, registrados hace más de un margen (1 minuto, salvo que se configure otro valor); `tokens_expiring`: los tokens de API, sin revocar, que vencen dentro de 7 días, salvo que se configure otro valor. |
| `items[].since` | string (date-time) | Cuándo se abrió la diferencia abierta más antigua, se solicitó la dispersión demorada más antigua, se registró el asiento en espera más antiguo, o vence el primero de los tokens. Null para los demás tipos, y cuando el conteo es 0. |
| `organizationId` | string (uuid) | El identificador de la organización. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/attention"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "asOf": "2026-12-02T15:19:35Z",
  "items": [
    {
      "kind": "differences_open",
      "count": 2,
      "since": "2026-12-02T15:05:00Z",
      "canApprove": null
    },
    {
      "kind": "adjustments_pending",
      "count": 0,
      "since": null,
      "canApprove": 0
    },
    {
      "kind": "payouts_late",
      "count": 0,
      "since": null,
      "canApprove": null
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/dashboard.json) las trae enteras.

## `GET /api/v1/movements/activity`

**Lee la actividad de la organización por periodo, hora y día**

Lee, de la proyección de movimientos en una sola instantánea, lo que se movió en cada moneda hoy, en los últimos 7 días y en los últimos 30 días, con una serie por hora de las últimas 24 horas y por día de los últimos 30 días, en la zona horaria de los cortes del producto. Para cada periodo, hora y día, cuenta y suma los pagos recibidos, las devoluciones, los reembolsos, las dispersiones solicitadas y pagadas, y las comisiones cobradas, y suma las comisiones deshechas, los ingresos, los gastos y su resultado. La respuesta también dice qué tan atrás del libro mayor va la proyección. Las monedas nunca se suman entre sí.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `dashboard.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `asOf` | string (date-time) | Cuándo se leyó la actividad: el final de cada periodo. |
| `currencies` | string[] | Las monedas en las que la organización tiene cuentas auxiliares, por código de moneda. |
| `daily` | object[] | Los días de los últimos 30 en `timeZone`, incluido hoy, primero el más antiguo, desde el día del primer movimiento de la organización cuando ese día es posterior; una lista vacía cuando no tiene ninguno. |
| `daily[].currencies` | object | La actividad de cada moneda que se movió en la hora o en el día, por código de moneda; vacía cuando nada se movió. |
| `daily[].from` | string (date-time) | Cuándo empieza la hora o el día: a una hora en punto, o al comienzo de un día en `timeZone`. |
| `hourly` | object[] | Las horas de las últimas 24, primero la más antigua, desde la hora del primer movimiento de la organización cuando esa hora es posterior; una lista vacía cuando no tiene ninguno. |
| `hourly[].currencies` | object | La actividad de cada moneda que se movió en la hora o en el día, por código de moneda; vacía cuando nada se movió. |
| `hourly[].from` | string (date-time) | Cuándo empieza la hora o el día: a una hora en punto, o al comienzo de un día en `timeZone`. |
| `organizationId` | string (uuid) | El identificador de la organización. |
| `periods` | object[] | Los tres periodos, en este orden: `today`, `last_7_days` y `last_30_days`. |
| `periods[].currencies` | object | La actividad de cada moneda que se movió en el periodo, por código de moneda; vacía cuando nada se movió. |
| `periods[].from` | string (date-time) | El comienzo del periodo, incluido: el comienzo de un día en `timeZone`. |
| `periods[].name` | string | Qué periodo es, cada uno contando hoy en `timeZone`. `today`: desde el comienzo de hoy; `last_7_days`: desde el comienzo del día de hace 6 días; `last_30_days`: desde el comienzo del día de hace 29 días. |
| `periods[].to` | string (date-time) | El final del periodo: cuándo se leyó la actividad. |
| `projection` | object | Qué tan atrás del libro mayor va la proyección de movimientos. |
| `projection.consumerLag` | integer (int64) | Cuántos eventos del tópico de movimientos todavía no ha confirmado el consumidor de la proyección, en todas sus particiones y para todas las organizaciones, según la última medición; 0 cuando nunca se midió. |
| `projection.lagMeasuredAt` | string (date-time) | Cuándo se tomó la más antigua de esas mediciones; null cuando el atraso nunca se midió. |
| `projection.missingLines` | integer (int64) | Cuántas de las líneas del libro mayor de la organización todavía no muestra la proyección. |
| `projection.upToDate` | string (date-time) | Hasta cuándo la proyección muestra cada línea de la organización: el instante del asiento más antiguo del que le falta una línea, o cuándo se leyó la actividad si no le falta ninguna. |
| `timeZone` | string | La zona horaria de los periodos y de los días, como un nombre de la IANA: America/Bogota, salvo que se configure otro valor. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/movements/activity"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "timeZone": "America/Bogota",
  "asOf": "2026-12-02T15:19:40Z",
  "projection": {
    "consumerLag": 0,
    "lagMeasuredAt": "2026-12-02T15:59:59Z",
    "missingLines": 0,
    "upToDate": "2026-12-02T15:19:40Z"
  },
  "currencies": [
    "COP",
    "USD"
  ],
  "periods": [
    {
      "name": "today",
      "from": "2026-12-02T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    },
    {
      "name": "last_7_days",
      "from": "2026-11-26T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    },
    {
      "name": "last_30_days",
      "from": "2026-11-03T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ],
  "hourly": [
    {
      "from": "2026-12-02T15:00:00Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ],
  "daily": [
    {
      "from": "2026-12-02T05:00:00Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ]
}
```

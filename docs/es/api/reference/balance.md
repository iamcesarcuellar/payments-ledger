# Saldo

[English](../../../api/reference/balance.md) <!-- source: sha256 b4507ce1caa12a56 -->

El saldo de la organización, por función de sistema de su plan y por moneda.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/balance`](#get-apiv1balance) | Lee el saldo de la organización por función de sistema de su plan, por moneda |

## `GET /api/v1/balance`

**Lee el saldo de la organización por función de sistema de su plan, por moneda**

Lee los saldos del libro mayor en una sola instantánea y responde, para cada moneda en la que están las cuentas auxiliares de la organización, sin sumarlas nunca entre sí: la posición por función de sistema del plan, la ecuación contable con sus cifras, y lo que se les debe a los clientes frente al dinero en el riel de pagos inmediatos simulado y en el banco simulado. Una ecuación que no se cumple se muestra tal como está. Es una vista gerencial del plan de ejemplo, no un estado financiero.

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
| `asOf` | string (date-time) | Cuándo se leyeron los saldos, todos en una sola instantánea. |
| `currencies` | object[] | El saldo en cada moneda en la que la organización tiene cuentas auxiliares, por código de moneda; las monedas nunca se suman entre sí. |
| `currencies[].currency` | string | La moneda, por su código ISO 4217. |
| `currencies[].customerFunds` | object | Lo que se les debe a los clientes, frente al dinero en el riel y en el banco: un indicador de este producto, no una regla de ninguna autoridad. |
| `currencies[].customerFunds.available` | integer (int64) | Lo que hay para pagar: `railClearing` más `payoutBank`, en la unidad menor de su moneda. |
| `currencies[].customerFunds.customerWallets` | integer (int64) | Lo que tienen las billeteras de los clientes, en la unidad menor de su moneda. |
| `currencies[].customerFunds.difference` | integer (int64) | `available` menos `owed`, en la unidad menor de su moneda; por debajo de 0 cuando el dinero en el riel y en el banco no cubre lo que se debe. |
| `currencies[].customerFunds.incomingPaymentsToReturn` | integer (int64) | Los pagos entrantes para una billetera que ya no los recibía, que se le deben devolver al pagador, en la unidad menor de su moneda. |
| `currencies[].customerFunds.merchantWallets` | integer (int64) | Lo que tienen las billeteras de los comercios, en la unidad menor de su moneda. |
| `currencies[].customerFunds.owed` | integer (int64) | Lo que se debe: `customerWallets`, `merchantWallets`, `payoutsInTransit`, `incomingPaymentsToReturn`, `payoutsToReturn` y `unidentifiedRailFunds` sumados, en la unidad menor de su moneda. |
| `currencies[].customerFunds.payoutBank` | integer (int64) | El saldo de la cuenta del banco de dispersiones, dinero en el banco simulado, en la unidad menor de su moneda. |
| `currencies[].customerFunds.payoutsInTransit` | integer (int64) | Las dispersiones que salieron de su billetera y que el banco simulado todavía no ha pagado ni rechazado, en la unidad menor de su moneda. |
| `currencies[].customerFunds.payoutsToReturn` | integer (int64) | Las dispersiones rechazadas o devueltas después de que se cerró su billetera, que se le deben devolver a su titular, en la unidad menor de su moneda. |
| `currencies[].customerFunds.railClearing` | integer (int64) | El saldo de la cuenta de compensación del riel, dinero en el riel de pagos inmediatos simulado, en la unidad menor de su moneda. |
| `currencies[].customerFunds.unidentifiedRailFunds` | integer (int64) | El dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, en la unidad menor de su moneda. |
| `currencies[].equation` | object | La ecuación contable del plan de ejemplo: los activos son iguales a los pasivos más el patrimonio más los ingresos menos los gastos. |
| `currencies[].equation.assets` | integer (int64) | Lo que suman las cuentas de activo, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].equation.equity` | integer (int64) | Lo que suman las cuentas de patrimonio, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].equation.expenses` | integer (int64) | Lo que suman las cuentas de gastos, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].equation.holds` | boolean | Si los dos lados son iguales. |
| `currencies[].equation.income` | integer (int64) | Lo que suman las cuentas de ingresos, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].equation.left` | integer (int64) | El lado izquierdo, `assets`, en la unidad menor de su moneda. |
| `currencies[].equation.liabilities` | integer (int64) | Lo que suman las cuentas de pasivo, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].equation.right` | integer (int64) | El lado derecho, `liabilities` más `equity` más `income` menos `expenses`, en la unidad menor de su moneda. |
| `currencies[].position` | object[] | Las líneas de la posición, en el orden de `purpose`; una línea aparece solo cuando el plan tiene una cuenta o una cuenta agrupadora con su función en esta moneda. |
| `currencies[].position[].accountIds` | string (uuid)[] | Los identificadores de las cuentas auxiliares que suma la línea cuando ninguna cuenta agrupadora tiene su función; una lista vacía cuando una cuenta agrupadora la tiene, nombrada por `groupId`. |
| `currencies[].position[].accounts` | integer (int32) | Cuántas cuentas auxiliares suma la línea. |
| `currencies[].position[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda; solo en las dos líneas de las billeteras, null en las demás. |
| `currencies[].position[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares con esa función, o que están bajo una cuenta agrupadora con ella, cada una del lado de su naturaleza, en la unidad menor de su moneda. |
| `currencies[].position[].groupId` | string (uuid) | El identificador de la cuenta agrupadora que tiene la función de la línea; null cuando ninguna la tiene. |
| `currencies[].position[].held` | integer (int64) | Lo que las reservas apartan de ese saldo, en la unidad menor de su moneda; solo en las dos líneas de las billeteras, null en las demás. |
| `currencies[].position[].purpose` | string | Lo que suma la línea: la función de sus cuentas, o de la cuenta agrupadora que está sobre ellas. Las líneas vienen en este orden. `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta bancaria desde la que se pagan las dispersiones; `customer_wallets`: las cuentas de las billeteras de los clientes; `merchant_wallets`: las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco simulado todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que se le debe a la autoridad tributaria; `withholdings_payable`: los montos retenidos, que se le deben a la autoridad tributaria; `incoming_payments_to_return`: los pagos entrantes para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones rechazadas o devueltas después de que se cerró su billetera, que se le deben devolver a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la clase de la participación de los socios; `income`: la clase de lo que gana la organización; `expenses`: la clase de lo que gasta la organización. |
| `organizationId` | string (uuid) | El identificador de la organización. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/balance"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "asOf": "2026-12-02T15:13:20Z",
  "currencies": [
    {
      "currency": "COP",
      "position": [
        {
          "purpose": "rail_clearing",
          "balance": 57030000,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000006"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "payout_bank",
          "balance": 2803000000,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000007"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "customer_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000010",
          "accounts": 1
        }
      ],
      "equation": {
        "assets": 2860030000,
        "liabilities": 359222940,
        "equity": 2500000000,
        "income": 807060,
        "expenses": 0,
        "left": 2860030000,
        "right": 2860030000,
        "holds": true
      },
      "customerFunds": {
        "customerWallets": 0,
        "merchantWallets": 345002148,
        "payoutsInTransit": 12000000,
        "incomingPaymentsToReturn": 0,
        "payoutsToReturn": 0,
        "unidentifiedRailFunds": 1200000,
        "owed": 358202148,
        "railClearing": 57030000,
        "payoutBank": 2803000000,
        "available": 2860030000,
        "difference": 2501827852
      }
    },
    {
      "currency": "USD",
      "position": [
        {
          "purpose": "payout_bank",
          "balance": 0,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000008"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "customer_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000010",
          "accounts": 0
        },
        {
          "purpose": "merchant_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000011",
          "accounts": 0
        }
      ],
      "equation": {
        "assets": 0,
        "liabilities": 0,
        "equity": 0,
        "income": 0,
        "expenses": 0,
        "left": 0,
        "right": 0,
        "holds": true
      },
      "customerFunds": {
        "customerWallets": 0,
        "merchantWallets": 0,
        "payoutsInTransit": 0,
        "incomingPaymentsToReturn": 0,
        "payoutsToReturn": 0,
        "unidentifiedRailFunds": 0,
        "owed": 0,
        "railClearing": 0,
        "payoutBank": 0,
        "available": 0,
        "difference": 0
      }
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/balance.json) las trae enteras.

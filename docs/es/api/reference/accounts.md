# Cuentas

[English](../../../api/reference/accounts.md) <!-- source: sha256 716b07813c84521a -->

El plan de cuentas y las monedas que lleva.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/accounts`](#get-apiv1accounts) | Lista el plan de cuentas de la organización, sin las cuentas de las billeteras |
| [`POST /api/v1/accounts`](#post-apiv1accounts) | Crea una cuenta propia de la organización bajo una cuenta agrupadora del plan |
| [`GET /api/v1/accounts/{accountId}`](#get-apiv1accountsaccountid) | Lee una cuenta, con su saldo o sus totales |
| [`PATCH /api/v1/accounts/{accountId}`](#patch-apiv1accountsaccountid) | Cambia el nombre de una cuenta |
| [`POST /api/v1/accounts/{accountId}/close`](#post-apiv1accountsaccountidclose) | Cierra una cuenta |
| [`POST /api/v1/accounts/{accountId}/reopen`](#post-apiv1accountsaccountidreopen) | Reabre una cuenta cerrada |
| [`GET /api/v1/currencies`](#get-apiv1currencies) | Lista las monedas que pueden tener las cuentas y las billeteras |

## `GET /api/v1/accounts`

**Lista el plan de cuentas de la organización, sin las cuentas de las billeteras**

Lista todas las cuentas del plan salvo las cuentas de las billeteras, ordenadas por código; el `parentId` de cada cuenta nombra la cuenta agrupadora bajo la que está. Una cuenta auxiliar lleva su saldo, y una cuenta agrupadora, sus totales por moneda, que incluyen las cuentas de las billeteras.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, ordenados por código. |
| `items[].balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `items[].balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `items[].balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `items[].balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `items[].balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `items[].balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `items[].balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `items[].closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `items[].code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `items[].currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `items[].id` | string (uuid) | El identificador de la cuenta. |
| `items[].kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `items[].name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `items[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `items[].origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `items[].parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `items[].purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `items[].status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `items[].totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `items[].totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `items[].totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `items[].totals[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `items[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000005",
      "code": "1000",
      "name": "Assets",
      "type": "asset",
      "normalSide": "debit",
      "kind": "group",
      "currency": null,
      "parentId": null,
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "assets",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": null,
      "totals": [
        {
          "currency": "COP",
          "balance": 2860030000,
          "held": 0,
          "available": 2860030000
        },
        {
          "currency": "USD",
          "balance": 0,
          "held": 0,
          "available": 0
        }
      ]
    },
    {
      "id": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing",
      "type": "asset",
      "normalSide": "debit",
      "kind": "posting",
      "currency": "COP",
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "rail_clearing",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": {
        "debits": 415720000,
        "credits": 358690000,
        "balance": 57030000,
        "held": 0,
        "available": 57030000
      },
      "totals": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000007",
      "code": "1200",
      "name": "Payout bank",
      "type": "asset",
      "normalSide": "debit",
      "kind": "posting",
      "currency": "COP",
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "payout_bank",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": {
        "debits": 2868000000,
        "credits": 65000000,
        "balance": 2803000000,
        "held": 0,
        "available": 2803000000
      },
      "totals": null
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/accounts.json) las trae enteras.

**Ejemplo: `permission-denied`**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts"
```

```http
HTTP/1.1 403
Content-Type: application/problem+json

{
  "detail": "This API token's scopes do not include accounts.view.",
  "status": 403,
  "title": "Permission denied",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#permission-denied",
  "permission": "accounts.view"
}
```

## `POST /api/v1/accounts`

**Crea una cuenta propia de la organización bajo una cuenta agrupadora del plan**

Crea una cuenta agrupadora, o una cuenta auxiliar en una moneda, bajo una cuenta agrupadora activa del plan distinta de las cuentas agrupadoras de las billeteras de los clientes y de los comercios. La cuenta toma la clase de la cuenta agrupadora, empieza activa y tiene el origen `custom`. Responde 201 con la cuenta creada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo de la cuenta. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Si se omite, es `none`, el único valor que admite una cuenta agrupadora. |
| `code` | string, obligatorio | El código de la cuenta, de 64 caracteres como mucho: el código de la cuenta superior, un punto y de 1 a 12 letras o dígitos, como `5000.TRAVEL`. Se quitan los espacios de los extremos y las letras se pasan a mayúsculas; ninguna otra cuenta de la organización puede tener el código. |
| `currency` | string | La moneda, por su código ISO 4217, en mayúsculas o minúsculas: una de las monedas que lista la API. Una cuenta auxiliar necesita una y una cuenta agrupadora no lleva ninguna; un valor en blanco cuenta como omitido. |
| `kind` | string, obligatorio | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string, obligatorio | El nombre de la cuenta, de 120 caracteres como mucho; se quitan los espacios de los extremos. |
| `parentId` | string (uuid), obligatorio | El identificador de la cuenta agrupadora bajo la que va la cuenta: una cuenta agrupadora activa del plan, distinta de las cuentas agrupadoras de las billeteras de los clientes y de los comercios. La cuenta toma la clase de la cuenta agrupadora. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `id` | string (uuid) | El identificador de la cuenta. |
| `kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Propios: [`parent-account-closed`](../problems.md#parent-account-closed) (409), [`account-code-taken`](../problems.md#account-code-taken) (409), [`parent-account-not-found`](../problems.md#parent-account-not-found) (422), [`parent-not-a-group`](../problems.md#parent-not-a-group) (422), [`parent-reserved-for-wallets`](../problems.md#parent-reserved-for-wallets) (422), [`currency-not-supported`](../problems.md#currency-not-supported) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts" \
  --data-binary @- <<'JSON'
{
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "kind": "posting",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "currency": "COP",
  "balanceConstraint": "none"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

**Ejemplo: `invalid-request`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts" \
  --data-binary @- <<'JSON'
{
  "code": "",
  "name": "Petty cash, Laureles branch",
  "kind": "posting",
  "parentId": "019ae000-0000-7000-8000-000000000023"
}
JSON
```

```http
HTTP/1.1 400
Content-Type: application/problem+json

{
  "detail": "One or more fields of the request are not valid.",
  "status": 400,
  "title": "The request is not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#invalid-request",
  "errors": [
    {
      "pointer": "#/code",
      "code": "NotBlank",
      "detail": "must not be blank"
    }
  ]
}
```

## `GET /api/v1/accounts/{accountId}`

**Lee una cuenta, con su saldo o sus totales**

Lee una cuenta de la organización, incluidas las cuentas de las billeteras. Una cuenta auxiliar lleva su saldo, y una cuenta agrupadora, sus totales por moneda.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `id` | string (uuid) | El identificador de la cuenta. |
| `kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `PATCH /api/v1/accounts/{accountId}`

**Cambia el nombre de una cuenta**

Cambia el nombre de una cuenta que creó la organización, activa o cerrada; las cuentas de sistema y las cuentas de las billeteras no pueden cambiar de nombre. No cambia nada más que el nombre.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `name` | string, obligatorio | El nombre nuevo de la cuenta, de 120 caracteres como mucho; se quitan los espacios de los extremos. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `id` | string (uuid) | El identificador de la cuenta. |
| `kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X PATCH -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts/019ae000-0000-7000-8000-000000000028" \
  -d '{"name":"Cleaning and coffee supplies, Laureles branch"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `POST /api/v1/accounts/{accountId}/close`

**Cierra una cuenta**

Cierra una cuenta que creó la organización, para que no reciba asientos nuevos; la cuenta se conserva y se puede reabrir. Una cuenta agrupadora se cierra solo cuando todas las cuentas que contiene están cerradas, y una cuenta auxiliar, solo con saldo cero. Cerrar una cuenta cerrada no cambia nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `id` | string (uuid) | El identificador de la cuenta. |
| `kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409), [`account-has-active-children`](../problems.md#account-has-active-children) (409), [`account-has-balance`](../problems.md#account-has-balance) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028/close"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "closed",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": "2026-12-02T15:12:10Z",
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `POST /api/v1/accounts/{accountId}/reopen`

**Reabre una cuenta cerrada**

Reabre una cuenta cerrada que creó la organización, para que vuelva a recibir asientos. La cuenta agrupadora bajo la que está debe estar activa. Reabrir una cuenta activa no cambia nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `id` | string (uuid) | El identificador de la cuenta. |
| `kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409), [`parent-account-closed`](../problems.md#parent-account-closed) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028/reopen"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `GET /api/v1/currencies`

**Lista las monedas que pueden tener las cuentas y las billeteras**

Lista las monedas en las que se puede abrir una cuenta auxiliar o una billetera, ordenadas por código, cada una con las posiciones decimales de su unidad menor. La lista es la misma para todas las organizaciones.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `accounts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, ordenados por código. |
| `items[].code` | string | La moneda, por su código ISO 4217. |
| `items[].minorUnits` | integer (int32) | Las posiciones decimales de la unidad menor de la moneda, de 0 a 4: con 2, un monto de 12345 es 123,45. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/currencies"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "code": "COP",
      "minorUnits": 2
    },
    {
      "code": "USD",
      "minorUnits": 2
    }
  ]
}
```

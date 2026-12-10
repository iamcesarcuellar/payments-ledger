# Billeteras

[English](../../../api/reference/wallets.md) <!-- source: sha256 876a6308b140bce8 -->

Billeteras de clientes y de comercios, sus titulares y sus documentos.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/wallets`](#get-apiv1wallets) | Lista las billeteras de la organización |
| [`POST /api/v1/wallets`](#post-apiv1wallets) | Crea una billetera y su cuenta del libro mayor para un titular |
| [`GET /api/v1/wallets/{walletId}`](#get-apiv1walletswalletid) | Lee una billetera, con su titular y su cuenta |
| [`POST /api/v1/wallets/{walletId}/close`](#post-apiv1walletswalletidclose) | Cierra una billetera |
| [`PUT /api/v1/wallets/{walletId}/holder/document`](#put-apiv1walletswalletidholderdocument) | Da un documento de identidad al titular de una billetera |
| [`POST /api/v1/wallets/{walletId}/reopen`](#post-apiv1walletswalletidreopen) | Reabre una billetera cerrada |

## `GET /api/v1/wallets`

**Lista las billeteras de la organización**

Lista las billeteras de la organización, primero la más reciente, cada una con su titular y su cuenta del libro mayor con su saldo. Los filtros se combinan: una billetera debe cumplir cada filtro que se envíe.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `holderKind` | consulta | string | Solo las billeteras cuyo titular es de este tipo: `customer` o `merchant`. |
| `currency` | consulta | string | Solo las billeteras en esta moneda, por su código ISO 4217: tres letras, en mayúsculas o minúsculas. |
| `status` | consulta | string | Solo las billeteras cuya cuenta está en este estado: `active` o `closed`. |
| `q` | consulta | string | Solo las billeteras cuyo titular tiene un nombre o una referencia externa que contiene este texto, sin importar mayúsculas o minúsculas. Como mucho 100 caracteres, después de quitar los espacios de alrededor. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las billeteras de la página, primero la más reciente. |
| `items[].account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `items[].account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `items[].account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `items[].account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `items[].account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `items[].account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `items[].account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `items[].account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `items[].account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `items[].account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `items[].account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `items[].account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `items[].account.id` | string (uuid) | El identificador de la cuenta. |
| `items[].account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `items[].account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `items[].account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `items[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `items[].account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `items[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `items[].account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `items[].account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `items[].account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `items[].account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `items[].account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `items[].account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `items[].closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `items[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].holder` | object | El titular de la billetera. |
| `items[].holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `items[].holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `items[].holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `items[].holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `items[].holder.id` | string (uuid) | El identificador del titular. |
| `items[].holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `items[].holder.name` | string | El nombre del titular. |
| `items[].id` | string (uuid) | El identificador de la billetera. |
| `items[].status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000043",
      "currency": "COP",
      "status": "active",
      "holder": {
        "id": "019ae000-0000-7000-8000-000000000163",
        "kind": "merchant",
        "name": "Café Demo Manila",
        "externalReference": "MER-0002",
        "document": {
          "type": "nit",
          "number": "****33-2"
        }
      },
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "type": "liability",
        "normalSide": "credit",
        "kind": "posting",
        "currency": "COP",
        "parentId": "019ae000-0000-7000-8000-000000000011",
        "balanceConstraint": "non_negative",
        "origin": "wallet",
        "purpose": null,
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "closedAt": null,
        "balance": {
          "debits": 138316234,
          "credits": 268300000,
          "balance": 129983766,
          "held": 11983766,
          "available": 118000000
        },
        "totals": null
      },
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000052",
      "currency": "COP",
      "status": "active",
      "holder": {
        "id": "019ae000-0000-7000-8000-000000000164",
        "kind": "merchant",
        "name": "Flores Demo Santa Elena",
        "externalReference": "MER-0001",
        "document": {
          "type": "nit",
          "number": "****22-3"
        }
      },
      "account": {
        "id": "019ae000-0000-7000-8000-000000000039",
        "code": "2200.0000001",
        "name": "Flores Demo Santa Elena",
        "type": "liability",
        "normalSide": "credit",
        "kind": "posting",
        "currency": "COP",
        "parentId": "019ae000-0000-7000-8000-000000000011",
        "balanceConstraint": "non_negative",
        "origin": "wallet",
        "purpose": null,
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "closedAt": null,
        "balance": {
          "debits": 319201618,
          "credits": 534220000,
          "balance": 215018382,
          "held": 44018382,
          "available": 171000000
        },
        "totals": null
      },
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "nextCursor": null
}
```

## `POST /api/v1/wallets`

**Crea una billetera y su cuenta del libro mayor para un titular**

Crea una billetera en una moneda para un titular, con su cuenta del libro mayor: una cuenta auxiliar de pasivo bajo la cuenta agrupadora de billeteras de clientes o la de billeteras de comercios, según el tipo del titular, con el nombre del titular, cuyo saldo no puede quedar por debajo de cero. El titular con la referencia externa dada recibe la billetera y debe ser del tipo dado; cuando ningún titular tiene la referencia, se crea uno nuevo con el nombre y el documento dados. Un titular tiene como mucho una billetera por moneda. Responde 201 con la billetera creada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `currency` | string, obligatorio | La moneda, por su código ISO 4217, en mayúsculas o minúsculas: una de las monedas que lista la API. Un titular tiene como mucho una billetera en cada moneda. |
| `holder` | object, obligatorio | El titular de la billetera: el titular existente con esta referencia externa, o uno nuevo. |
| `holder.document` | object | El documento de identidad del titular; se puede omitir y dar más tarde. Solo lo toma un titular nuevo, y entonces ningún otro titular de la organización puede tenerlo. Para un titular que ya existe no cambia nada, pero su número se comprueba de todos modos contra su tipo. |
| `holder.document.number` | string, obligatorio | El número del documento, de como mucho 24 caracteres; se quitan los puntos y los espacios, y las letras se pasan a mayúsculas. Para `cc` y `ce`, de 3 a 10 dígitos que no empiecen por 0; para `nit`, de 5 a 15 dígitos y luego el dígito de verificación que les corresponde, con o sin un guion antes; para `pp`, de 5 a 20 letras o dígitos. |
| `holder.document.type` | string, obligatorio | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string, obligatorio | La referencia propia de la organización para el titular, de como mucho 64 caracteres; se quitan los espacios de alrededor. El titular con esta referencia recibe la billetera; cuando ningún titular la tiene, se crea un titular nuevo. |
| `holder.kind` | string, obligatorio | El tipo del titular; un titular que ya existe debe ser de este tipo. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string, obligatorio | El nombre del titular, de como mucho 120 caracteres; se quitan los espacios de alrededor. Solo lo toma un titular nuevo, y la cuenta de la billetera lleva el nombre del titular. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `holder` | object | El titular de la billetera. |
| `holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `holder.id` | string (uuid) | El identificador del titular. |
| `holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string | El nombre del titular. |
| `id` | string (uuid) | El identificador de la billetera. |
| `status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |

**Errores**

Propios: [`holder-document-taken`](../problems.md#holder-document-taken) (409), [`holder-kind-mismatch`](../problems.md#holder-kind-mismatch) (409), [`wallet-already-exists`](../problems.md#wallet-already-exists) (409), [`document-invalid`](../problems.md#document-invalid) (422), [`currency-not-supported`](../problems.md#currency-not-supported) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets" \
  --data-binary @- <<'JSON'
{
  "currency": "COP",
  "holder": {
    "kind": "customer",
    "externalReference": "CUS-0101",
    "name": "Mariana Zapata"
  }
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": null
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `GET /api/v1/wallets/{walletId}`

**Lee una billetera, con su titular y su cuenta**

Lee una billetera de la organización, con su titular y su cuenta del libro mayor con su saldo. El número del documento del titular viene enmascarado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `holder` | object | El titular de la billetera. |
| `holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `holder.id` | string (uuid) | El identificador del titular. |
| `holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string | El nombre del titular. |
| `id` | string (uuid) | El identificador de la billetera. |
| `status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": null
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `POST /api/v1/wallets/{walletId}/close`

**Cierra una billetera**

Cierra la cuenta del libro mayor de la billetera, solo con saldo cero, para que no reciba asientos nuevos; la billetera se conserva y se puede reabrir, y sus llaves se quedan como están. Cerrar una billetera cerrada no cambia nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `holder` | object | El titular de la billetera. |
| `holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `holder.id` | string (uuid) | El identificador del titular. |
| `holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string | El nombre del titular. |
| `id` | string (uuid) | El identificador de la billetera. |
| `status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-has-balance`](../problems.md#account-has-balance) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157/close"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "closed",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "closed",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": "2026-12-02T15:12:45Z",
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": "2026-12-02T15:12:45Z"
}
```

## `PUT /api/v1/wallets/{walletId}/holder/document`

**Da un documento de identidad al titular de una billetera**

Le da al titular de la billetera su documento de identidad, una sola vez; el documento pertenece al titular, así que cada billetera del titular lo muestra. Dar otra vez el mismo documento no cambia nada; uno distinto se rechaza, y también un documento que tiene otro titular de la organización. Responde la billetera, con el número del documento enmascarado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `number` | string, obligatorio | El número del documento, de como mucho 24 caracteres; se quitan los puntos y los espacios, y las letras se pasan a mayúsculas. Para `cc` y `ce`, de 3 a 10 dígitos que no empiecen por 0; para `nit`, de 5 a 15 dígitos y luego el dígito de verificación que les corresponde, con o sin un guion antes; para `pp`, de 5 a 20 letras o dígitos. |
| `type` | string, obligatorio | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `holder` | object | El titular de la billetera. |
| `holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `holder.id` | string (uuid) | El identificador del titular. |
| `holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string | El nombre del titular. |
| `id` | string (uuid) | El identificador de la billetera. |
| `status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`holder-document-already-set`](../problems.md#holder-document-already-set) (409), [`holder-document-taken`](../problems.md#holder-document-taken) (409), [`document-invalid`](../problems.md#document-invalid) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X PUT -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000157/holder/document" \
  -d '{"type":"cc","number":"9990000101"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `POST /api/v1/wallets/{walletId}/reopen`

**Reabre una billetera cerrada**

Reabre la cuenta del libro mayor de la billetera, para que vuelva a recibir asientos. Reabrir una billetera activa no cambia nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `wallets.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta del libro mayor de la billetera, con su saldo; su `totals` es null. |
| `account.balance` | object | El saldo de la cuenta auxiliar; null para una cuenta agrupadora, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.balance.available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.balance.balance` | integer (int64) | El saldo contable del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: débitos menos créditos en una cuenta de naturaleza débito, créditos menos débitos en una de naturaleza crédito. |
| `account.balance.credits` | integer (int64) | El total de las líneas crédito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.debits` | integer (int64) | El total de las líneas débito de la cuenta, en la unidad menor de su moneda. |
| `account.balance.held` | integer (int64) | Lo que las reservas apartan del saldo, en la unidad menor de su moneda; siempre cero en una cuenta sin la restricción `non_negative`. |
| `account.balanceConstraint` | string | Lo que el libro mayor hace cumplir sobre el saldo. `none`: el saldo puede quedar por debajo de cero; `non_negative`: el saldo, menos lo que apartan las reservas, no puede quedar por debajo de cero. Las cuentas agrupadoras y las cuentas de sistema tienen `none`, y las cuentas de las billeteras, `non_negative`. |
| `account.closedAt` | string (date-time) | Cuándo se cerró la cuenta; null mientras está activa. |
| `account.code` | string | El código de la cuenta, único en la organización: cuatro dígitos para una cuenta de sistema; para cualquier otra, el código de su cuenta superior, un punto y un segmento, como `2100.0000001` para la cuenta de una billetera. |
| `account.createdAt` | string (date-time) | Cuándo se creó la cuenta. |
| `account.currency` | string | La moneda, por su código ISO 4217; null para una cuenta agrupadora. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.kind` | string | Si la cuenta reúne otras cuentas o recibe asientos. `group`: reúne otras cuentas y no recibe asientos; `posting`: recibe asientos, en una moneda. |
| `account.name` | string | El nombre de la cuenta; la cuenta de una billetera tiene el nombre de su titular. |
| `account.normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `account.parentId` | string (uuid) | El identificador de la cuenta agrupadora bajo la que está la cuenta; null para la cuenta agrupadora más alta de cada clase. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.status` | string | Si la cuenta recibe asientos. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabre. Las cuentas nunca se borran. |
| `account.totals` | object[] | Los totales de las cuentas auxiliares que hay debajo de la cuenta agrupadora, incluidas las cuentas de las billeteras, uno por moneda, ordenados por moneda; una lista vacía cuando no hay ninguna cuenta auxiliar debajo. Null para una cuenta auxiliar, y cuando quien llama no tiene el permiso `entries.view`. |
| `account.totals[].available` | integer (int64) | El saldo menos lo reservado, en la unidad menor de su moneda. |
| `account.totals[].balance` | integer (int64) | La suma de los saldos de las cuentas auxiliares que hay debajo de la cuenta agrupadora en esta moneda, en la unidad menor de su moneda. |
| `account.totals[].currency` | string | La moneda, por su código ISO 4217. |
| `account.totals[].held` | integer (int64) | Lo que las reservas apartan de esos saldos, en la unidad menor de su moneda. |
| `account.type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `closedAt` | string (date-time) | Cuándo se cerró la cuenta de la billetera; null mientras está activa. |
| `createdAt` | string (date-time) | Cuándo se creó la billetera. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `holder` | object | El titular de la billetera. |
| `holder.document` | object | El documento de identidad del titular; null hasta que se dé uno. |
| `holder.document.number` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.externalReference` | string | La referencia propia de la organización para el titular. |
| `holder.id` | string (uuid) | El identificador del titular. |
| `holder.kind` | string | El tipo del titular. `customer`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los clientes; `merchant`: sus billeteras van bajo la cuenta agrupadora de las billeteras de los comercios, y sus pagos entrantes pasan por las tarifas de la organización. |
| `holder.name` | string | El nombre del titular. |
| `id` | string (uuid) | El identificador de la billetera. |
| `status` | string | El estado de la cuenta de la billetera. `active`: recibe asientos nuevos; `closed`: no recibe asientos nuevos hasta que se reabra. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157/reopen"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

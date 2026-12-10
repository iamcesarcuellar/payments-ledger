# Asientos

[English](../../../api/reference/entries.md) <!-- source: sha256 fa4f27a97068d97e -->

Asientos contables: registrados, leídos y reversados.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/entries`](#get-apiv1entries) | Lista los asientos contables de la organización |
| [`POST /api/v1/entries`](#post-apiv1entries) | Registra un asiento contable manual |
| [`GET /api/v1/entries/trail`](#get-apiv1entriestrail) | Lee el recorrido de asientos de una o varias operaciones |
| [`GET /api/v1/entries/{entryId}`](#get-apiv1entriesentryid) | Lee un asiento contable con sus líneas y sus cuentas T |
| [`POST /api/v1/entries/{entryId}/reverse`](#post-apiv1entriesentryidreverse) | Reversa un asiento contable |

## `GET /api/v1/entries`

**Lista los asientos contables de la organización**

Lista los asientos de la organización, primero los más recientes, cada uno con sus totales por moneda pero sin sus líneas. Los filtros se combinan: un asiento debe cumplir cada filtro que se dé.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | consulta | string (uuid) | Solo los asientos con una línea en esta cuenta. |
| `kind` | consulta | string | Solo los asientos de este tipo. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `from` | consulta | string (date-time) | El comienzo del periodo, incluido; debe ser anterior a `to`. Solo se listan los asientos registrados en el periodo. |
| `to` | consulta | string (date-time) | El final del periodo, excluido. |
| `originType` | consulta | string | Solo los asientos que vienen de una operación de este tipo, en palabras en minúsculas unidas por guiones bajos, como `payout`. |
| `originId` | consulta | string (uuid) | Solo los asientos que vienen de la operación con este identificador. |
| `recordedByKind` | consulta | string | Solo los asientos registrados por este tipo de actor. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `recordedBy` | consulta | string (uuid) | Solo los asientos registrados por este actor: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los asientos de la página, primero los más recientes. |
| `items[].description` | string | Lo que registra el asiento; una reversión registrada sin descripción tiene la del original. |
| `items[].id` | string (uuid) | El identificador del asiento. |
| `items[].kind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `items[].lineCount` | integer (int32) | Cuántas líneas tiene el asiento, de 2 a 100. |
| `items[].origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `items[].origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `items[].origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `items[].recordedAt` | string (date-time) | Cuándo se registró el asiento; un asiento no tiene otra fecha. |
| `items[].recordedBy` | string (uuid) | Quién registró el asiento: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `items[].recordedByKind` | string | Qué tipo de actor registró el asiento. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `items[].reversedBy` | string (uuid) | El identificador de la reversión que deshace este asiento; null mientras no tiene ninguna. |
| `items[].reverses` | string (uuid) | El identificador del asiento que deshace esta reversión; null para cualquier otro tipo. |
| `items[].sealNumber` | integer (int64) | El número del sello que contiene el asiento; null mientras espera un sello. |
| `items[].totals` | object[] | Lo que mueve el asiento, un total por moneda, ordenados por moneda. |
| `items[].totals[].amount` | integer (int64) | El total de las líneas débito del asiento en esta moneda, igual al total de sus líneas crédito, en la unidad menor de su moneda. |
| `items[].totals[].currency` | string | La moneda, por su código ISO 4217. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000030",
      "kind": "manual",
      "description": "Cleaning supplies for the Laureles branch, paid from the bank",
      "recordedAt": "2026-12-02T15:12:55Z",
      "recordedBy": "019ae000-0000-7000-8000-000000000003",
      "recordedByKind": "token",
      "origin": null,
      "reverses": null,
      "reversedBy": null,
      "lineCount": 2,
      "totals": [
        {
          "currency": "COP",
          "amount": 18450000
        }
      ],
      "sealNumber": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000031",
      "kind": "reconciliation_adjustment",
      "description": "Reconciliation adjustment: amount mismatch of rail reference 019ae000-0000-7000-8000-000000000032 (settlement file 2)",
      "recordedAt": "2026-12-02T15:05:00Z",
      "recordedBy": "019ac7a0-0000-7000-8000-000000000102",
      "recordedByKind": "person",
      "origin": {
        "type": "reconciliation_resolution",
        "id": "019ae000-0000-7000-8000-000000000033"
      },
      "reverses": null,
      "reversedBy": null,
      "lineCount": 2,
      "totals": [
        {
          "currency": "COP",
          "amount": 1200000
        }
      ],
      "sealNumber": 1
    }
  ],
  "nextCursor": "EXAMPLE-cursor-1"
}
```

## `POST /api/v1/entries`

**Registra un asiento contable manual**

Registra un asiento manual de 2 a 100 líneas en cuentas auxiliares activas de la organización. En cada moneda, los débitos deben ser iguales a los créditos, y el asiento no puede dejar por debajo de cero el saldo disponible de una cuenta `non_negative`. Un asiento nunca se cambia: una reversión lo deshace. Responde 201 con el asiento registrado, sus cuentas T y sus comprobaciones.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.record`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `description` | string, obligatorio | Lo que registra el asiento, de 1 a 200 caracteres; se quitan los espacios de los extremos. |
| `lines` | object[], obligatorio | Las líneas del asiento, de 2 a 100, numeradas desde 1 en este orden. En cada moneda, los débitos deben ser iguales a los créditos, y ningún lado puede pasar de 999.999.999.999.999. |
| `lines[].accountId` | string (uuid), obligatorio | El identificador de la cuenta que mueve la línea: una cuenta auxiliar activa de la organización, en la moneda de la línea. |
| `lines[].amount` | integer (int64), obligatorio | El monto de la línea, en la unidad menor de su moneda: de 1 a 999.999.999.999.999. |
| `lines[].currency` | string, obligatorio | La moneda, por su código ISO 4217, en mayúsculas o minúsculas; debe ser la de la cuenta. |
| `lines[].side` | string, obligatorio | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checks` | object[] | Los débitos y los créditos del asiento, una comprobación por moneda, ordenadas por moneda. |
| `checks[].balanced` | boolean | Si los débitos son iguales a los créditos. |
| `checks[].credits` | integer (int64) | La suma de las líneas crédito en esta moneda, en la unidad menor de su moneda. |
| `checks[].currency` | string | La moneda, por su código ISO 4217. |
| `checks[].debits` | integer (int64) | La suma de las líneas débito en esta moneda, en la unidad menor de su moneda. |
| `description` | string | Lo que registra el asiento; una reversión registrada sin descripción tiene la del original. |
| `id` | string (uuid) | El identificador del asiento. |
| `kind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `lines` | object[] | Las líneas del asiento, por número. |
| `lines[].account` | object | La cuenta que mueve la línea, tal como está ahora. |
| `lines[].account.code` | string | El código de la cuenta. |
| `lines[].account.id` | string (uuid) | El identificador de la cuenta. |
| `lines[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `lines[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `lines[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `lines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `lines[].currency` | string | La moneda, por su código ISO 4217. |
| `lines[].number` | integer (int32) | El número de la línea en el asiento, desde 1, en el orden en que se dieron las líneas. |
| `lines[].side` | string | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |
| `origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `recordedAt` | string (date-time) | Cuándo se registró el asiento; un asiento no tiene otra fecha. |
| `recordedBy` | string (uuid) | Quién registró el asiento: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `recordedByKind` | string | Qué tipo de actor registró el asiento. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `reversedBy` | string (uuid) | El identificador de la reversión que deshace este asiento; null mientras no tiene ninguna. |
| `reverses` | string (uuid) | El identificador del asiento que deshace esta reversión; null para cualquier otro tipo. |
| `reversible` | boolean | Si el asiento se puede reversar por la API: false para una reversión, para un asiento ya reversado y para un asiento que registró una operación, incluida la captura de una reserva que viene de una operación, que solo esa operación deshace. |
| `sealNumber` | integer (int64) | El número del sello que contiene el asiento; null mientras espera un sello. |
| `tAccounts` | object[] | Las cuentas T del asiento, una por cuenta y moneda, en el orden en que cada una aparece por primera vez en las líneas. |
| `tAccounts[].account` | object | La cuenta, tal como está ahora. |
| `tAccounts[].account.code` | string | El código de la cuenta. |
| `tAccounts[].account.id` | string (uuid) | El identificador de la cuenta. |
| `tAccounts[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `tAccounts[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `tAccounts[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `tAccounts[].change` | integer (int64) | Lo que las líneas le hacen al saldo del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: positivo cuando crece, negativo cuando baja. |
| `tAccounts[].credits` | object[] | Las líneas crédito de la cuenta en esta moneda, el lado derecho de la T, en el orden de registro. |
| `tAccounts[].credits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].credits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].credits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].currency` | string | La moneda, por su código ISO 4217. |
| `tAccounts[].debits` | object[] | Las líneas débito de la cuenta en esta moneda, el lado izquierdo de la T, en el orden de registro. |
| `tAccounts[].debits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].debits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].debits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].effect` | string | Lo que las líneas le hacen al saldo. `increase`: crece; `decrease`: baja; `none`: no cambia. |
| `tAccounts[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `tAccounts[].totalCredits` | integer (int64) | La suma de las líneas crédito, en la unidad menor de su moneda. |
| `tAccounts[].totalDebits` | integer (int64) | La suma de las líneas débito, en la unidad menor de su moneda. |
| `tAccounts[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `totals` | object[] | Lo que mueve el asiento, un total por moneda, ordenados por moneda. |
| `totals[].amount` | integer (int64) | El total de las líneas débito del asiento en esta moneda, igual al total de sus líneas crédito, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |

**Errores**

Propios: [`too-few-lines`](../problems.md#too-few-lines) (422), [`too-many-lines`](../problems.md#too-many-lines) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`entry-unbalanced`](../problems.md#entry-unbalanced) (422), [`unknown-account`](../problems.md#unknown-account) (422), [`not-a-posting-account`](../problems.md#not-a-posting-account) (422), [`account-closed`](../problems.md#account-closed) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0001' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000028",
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000030",
  "kind": "manual",
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "recordedAt": "2026-12-02T15:12:55Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": null,
  "reversedBy": null,
  "reversible": true,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 1,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 2,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```

**Ejemplo: `idempotency-key-reused`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0001' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "Coffee supplies for the Laureles branch, paid from the bank",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000028",
      "side": "debit",
      "amount": 9900000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "side": "credit",
      "amount": 9900000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 422
Content-Type: application/problem+json

{
  "detail": "That idempotency key was already used for a different request. Nothing was executed; use a new key for a new request.",
  "status": 422,
  "title": "Idempotency key reused",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#idempotency-key-reused"
}
```

**Ejemplo: `insufficient-funds`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0002' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "A transfer larger than what the café holds",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000034",
      "side": "debit",
      "amount": 100000000000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000006",
      "side": "credit",
      "amount": 100000000000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 422
Content-Type: application/problem+json

{
  "detail": "Account 2200.0000002 may not go negative, and the entry would take its available balance (its balance minus what is held) below zero in COP.",
  "status": 422,
  "title": "Insufficient funds",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#insufficient-funds",
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "currency": "COP"
}
```

## `GET /api/v1/entries/trail`

**Lee el recorrido de asientos de una o varias operaciones**

Lee, en una sola instantánea, cada asiento que viene de las operaciones nombradas, en el orden en que se registraron, cada uno con sus líneas y sus cuentas T; luego, su efecto neto en cada cuenta que tocan y sus débitos y créditos por moneda. Una operación sin asiento no agrega nada. Para seguir un pago, nombra el pago, su devolución y las reservas de su devolución y de sus reembolsos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `origin` | consulta | string[], obligatorio | Una operación cuyos asientos se leen, como `type:identifier`, por ejemplo `payout:<identifier>` o `hold:<identifier>`; el tipo va en palabras en minúsculas unidas por guiones bajos. Repite el parámetro para nombrar varias, de 1 a 20. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checks` | object[] | Los débitos y los créditos de todos los asientos juntos, una comprobación por moneda, ordenadas por moneda. |
| `checks[].balanced` | boolean | Si los débitos son iguales a los créditos. |
| `checks[].credits` | integer (int64) | La suma de las líneas crédito en esta moneda, en la unidad menor de su moneda. |
| `checks[].currency` | string | La moneda, por su código ISO 4217. |
| `checks[].debits` | integer (int64) | La suma de las líneas débito en esta moneda, en la unidad menor de su moneda. |
| `entries` | object[] | Los asientos que vienen de las operaciones nombradas, en el orden de registro, cada uno con sus líneas y sus cuentas T; una lista vacía cuando no viene ninguno. |
| `entries[].checks` | object[] | Los débitos y los créditos del asiento, una comprobación por moneda, ordenadas por moneda. |
| `entries[].checks[].balanced` | boolean | Si los débitos son iguales a los créditos. |
| `entries[].checks[].credits` | integer (int64) | La suma de las líneas crédito en esta moneda, en la unidad menor de su moneda. |
| `entries[].checks[].currency` | string | La moneda, por su código ISO 4217. |
| `entries[].checks[].debits` | integer (int64) | La suma de las líneas débito en esta moneda, en la unidad menor de su moneda. |
| `entries[].description` | string | Lo que registra el asiento; una reversión registrada sin descripción tiene la del original. |
| `entries[].id` | string (uuid) | El identificador del asiento. |
| `entries[].kind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `entries[].lines` | object[] | Las líneas del asiento, por número. |
| `entries[].lines[].account` | object | La cuenta que mueve la línea, tal como está ahora. |
| `entries[].lines[].account.code` | string | El código de la cuenta. |
| `entries[].lines[].account.id` | string (uuid) | El identificador de la cuenta. |
| `entries[].lines[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `entries[].lines[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `entries[].lines[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `entries[].lines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `entries[].lines[].currency` | string | La moneda, por su código ISO 4217. |
| `entries[].lines[].number` | integer (int32) | El número de la línea en el asiento, desde 1, en el orden en que se dieron las líneas. |
| `entries[].lines[].side` | string | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |
| `entries[].origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `entries[].origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `entries[].origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `entries[].recordedAt` | string (date-time) | Cuándo se registró el asiento; un asiento no tiene otra fecha. |
| `entries[].recordedBy` | string (uuid) | Quién registró el asiento: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `entries[].recordedByKind` | string | Qué tipo de actor registró el asiento. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `entries[].reversedBy` | string (uuid) | El identificador de la reversión que deshace este asiento; null mientras no tiene ninguna. |
| `entries[].reverses` | string (uuid) | El identificador del asiento que deshace esta reversión; null para cualquier otro tipo. |
| `entries[].reversible` | boolean | Si el asiento se puede reversar por la API: false para una reversión, para un asiento ya reversado y para un asiento que registró una operación, incluida la captura de una reserva que viene de una operación, que solo esa operación deshace. |
| `entries[].sealNumber` | integer (int64) | El número del sello que contiene el asiento; null mientras espera un sello. |
| `entries[].tAccounts` | object[] | Las cuentas T del asiento, una por cuenta y moneda, en el orden en que cada una aparece por primera vez en las líneas. |
| `entries[].tAccounts[].account` | object | La cuenta, tal como está ahora. |
| `entries[].tAccounts[].account.code` | string | El código de la cuenta. |
| `entries[].tAccounts[].account.id` | string (uuid) | El identificador de la cuenta. |
| `entries[].tAccounts[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `entries[].tAccounts[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `entries[].tAccounts[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `entries[].tAccounts[].change` | integer (int64) | Lo que las líneas le hacen al saldo del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: positivo cuando crece, negativo cuando baja. |
| `entries[].tAccounts[].credits` | object[] | Las líneas crédito de la cuenta en esta moneda, el lado derecho de la T, en el orden de registro. |
| `entries[].tAccounts[].credits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `entries[].tAccounts[].credits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `entries[].tAccounts[].credits[].number` | integer (int32) | El número de la línea en su asiento. |
| `entries[].tAccounts[].currency` | string | La moneda, por su código ISO 4217. |
| `entries[].tAccounts[].debits` | object[] | Las líneas débito de la cuenta en esta moneda, el lado izquierdo de la T, en el orden de registro. |
| `entries[].tAccounts[].debits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `entries[].tAccounts[].debits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `entries[].tAccounts[].debits[].number` | integer (int32) | El número de la línea en su asiento. |
| `entries[].tAccounts[].effect` | string | Lo que las líneas le hacen al saldo. `increase`: crece; `decrease`: baja; `none`: no cambia. |
| `entries[].tAccounts[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `entries[].tAccounts[].totalCredits` | integer (int64) | La suma de las líneas crédito, en la unidad menor de su moneda. |
| `entries[].tAccounts[].totalDebits` | integer (int64) | La suma de las líneas débito, en la unidad menor de su moneda. |
| `entries[].tAccounts[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `entries[].totals` | object[] | Lo que mueve el asiento, un total por moneda, ordenados por moneda. |
| `entries[].totals[].amount` | integer (int64) | El total de las líneas débito del asiento en esta moneda, igual al total de sus líneas crédito, en la unidad menor de su moneda. |
| `entries[].totals[].currency` | string | La moneda, por su código ISO 4217. |
| `netEffect` | object[] | Las cuentas T de todos los asientos juntos, una por cuenta y moneda, en el orden en que cada una aparece por primera vez. |
| `netEffect[].account` | object | La cuenta, tal como está ahora. |
| `netEffect[].account.code` | string | El código de la cuenta. |
| `netEffect[].account.id` | string (uuid) | El identificador de la cuenta. |
| `netEffect[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `netEffect[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `netEffect[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `netEffect[].change` | integer (int64) | Lo que las líneas le hacen al saldo del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: positivo cuando crece, negativo cuando baja. |
| `netEffect[].credits` | object[] | Las líneas crédito de la cuenta en esta moneda, el lado derecho de la T, en el orden de registro. |
| `netEffect[].credits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `netEffect[].credits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `netEffect[].credits[].number` | integer (int32) | El número de la línea en su asiento. |
| `netEffect[].currency` | string | La moneda, por su código ISO 4217. |
| `netEffect[].debits` | object[] | Las líneas débito de la cuenta en esta moneda, el lado izquierdo de la T, en el orden de registro. |
| `netEffect[].debits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `netEffect[].debits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `netEffect[].debits[].number` | integer (int32) | El número de la línea en su asiento. |
| `netEffect[].effect` | string | Lo que las líneas le hacen al saldo. `increase`: crece; `decrease`: baja; `none`: no cambia. |
| `netEffect[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `netEffect[].totalCredits` | integer (int64) | La suma de las líneas crédito, en la unidad menor de su moneda. |
| `netEffect[].totalDebits` | integer (int64) | La suma de las líneas débito, en la unidad menor de su moneda. |
| `netEffect[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/trail?origin=incoming_payment:019ae000-0000-7000-8000-000000000035"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "entries": [
    {
      "id": "019ae000-0000-7000-8000-000000000036",
      "kind": "incoming_payment",
      "description": "Incoming payment 019ae000-0000-7000-8000-000000000037",
      "recordedAt": "2026-12-02T15:05:00Z",
      "recordedBy": "019ae000-0000-7000-8000-000000000038",
      "recordedByKind": "system",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "reversedBy": null,
      "reversible": false,
      "totals": [
        {
          "currency": "COP",
          "amount": 4543946
        }
      ],
      "lines": [
        {
          "number": 1,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000006",
            "code": "1100",
            "name": "Instant-payment rail clearing",
            "origin": "system",
            "purpose": "rail_clearing"
          },
          "side": "debit",
          "amount": 4380000,
          "currency": "COP"
        },
        {
          "number": 2,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "side": "credit",
          "amount": 4380000,
          "currency": "COP"
        },
        {
          "number": 3,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "side": "debit",
          "amount": 82560,
          "currency": "COP"
        }
      ],
      "sealNumber": 1,
      "tAccounts": [
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000006",
            "code": "1100",
            "name": "Instant-payment rail clearing",
            "origin": "system",
            "purpose": "rail_clearing"
          },
          "currency": "COP",
          "type": "asset",
          "normalSide": "debit",
          "debits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 1,
              "amount": 4380000
            }
          ],
          "credits": [],
          "totalDebits": 4380000,
          "totalCredits": 0,
          "change": 4380000,
          "effect": "increase"
        },
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "currency": "COP",
          "type": "liability",
          "normalSide": "credit",
          "debits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 3,
              "amount": 82560
            },
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 5,
              "amount": 15686
            },
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 7,
              "amount": 65700
            }
          ],
          "credits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 2,
              "amount": 4380000
            }
          ],
          "totalDebits": 163946,
          "totalCredits": 4380000,
          "change": 4216054,
          "effect": "increase"
        },
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000022",
            "code": "4100",
            "name": "Fee income",
            "origin": "system",
            "purpose": "fee_income"
          },
          "currency": "COP",
          "type": "income",
          "normalSide": "credit",
          "debits": [],
          "credits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 4,
              "amount": 82560
            }
          ],
          "totalDebits": 0,
          "totalCredits": 82560,
          "change": 82560,
          "effect": "increase"
        }
      ],
      "checks": [
        {
          "currency": "COP",
          "debits": 4543946,
          "credits": 4543946,
          "balanced": true
        }
      ]
    }
  ],
  "netEffect": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000006",
        "code": "1100",
        "name": "Instant-payment rail clearing",
        "origin": "system",
        "purpose": "rail_clearing"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 1,
          "amount": 4380000
        }
      ],
      "credits": [],
      "totalDebits": 4380000,
      "totalCredits": 0,
      "change": 4380000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000039",
        "code": "2200.0000001",
        "name": "Flores Demo Santa Elena",
        "origin": "wallet",
        "purpose": null
      },
      "currency": "COP",
      "type": "liability",
      "normalSide": "credit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 3,
          "amount": 82560
        },
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 5,
          "amount": 15686
        },
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 7,
          "amount": 65700
        }
      ],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 2,
          "amount": 4380000
        }
      ],
      "totalDebits": 163946,
      "totalCredits": 4380000,
      "change": 4216054,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000022",
        "code": "4100",
        "name": "Fee income",
        "origin": "system",
        "purpose": "fee_income"
      },
      "currency": "COP",
      "type": "income",
      "normalSide": "credit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 4,
          "amount": 82560
        }
      ],
      "totalDebits": 0,
      "totalCredits": 82560,
      "change": 82560,
      "effect": "increase"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 4543946,
      "credits": 4543946,
      "balanced": true
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/entries.json) las trae enteras.

## `GET /api/v1/entries/{entryId}`

**Lee un asiento contable con sus líneas y sus cuentas T**

Lee un asiento de la organización con sus líneas, las cuentas que mueven tal como están ahora, sus cuentas T y su comprobación de débitos y créditos por moneda. También dice si el asiento se puede reversar por la API, y qué sello lo contiene.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `entryId` | ruta | string (uuid), obligatorio | El identificador del asiento. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checks` | object[] | Los débitos y los créditos del asiento, una comprobación por moneda, ordenadas por moneda. |
| `checks[].balanced` | boolean | Si los débitos son iguales a los créditos. |
| `checks[].credits` | integer (int64) | La suma de las líneas crédito en esta moneda, en la unidad menor de su moneda. |
| `checks[].currency` | string | La moneda, por su código ISO 4217. |
| `checks[].debits` | integer (int64) | La suma de las líneas débito en esta moneda, en la unidad menor de su moneda. |
| `description` | string | Lo que registra el asiento; una reversión registrada sin descripción tiene la del original. |
| `id` | string (uuid) | El identificador del asiento. |
| `kind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `lines` | object[] | Las líneas del asiento, por número. |
| `lines[].account` | object | La cuenta que mueve la línea, tal como está ahora. |
| `lines[].account.code` | string | El código de la cuenta. |
| `lines[].account.id` | string (uuid) | El identificador de la cuenta. |
| `lines[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `lines[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `lines[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `lines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `lines[].currency` | string | La moneda, por su código ISO 4217. |
| `lines[].number` | integer (int32) | El número de la línea en el asiento, desde 1, en el orden en que se dieron las líneas. |
| `lines[].side` | string | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |
| `origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `recordedAt` | string (date-time) | Cuándo se registró el asiento; un asiento no tiene otra fecha. |
| `recordedBy` | string (uuid) | Quién registró el asiento: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `recordedByKind` | string | Qué tipo de actor registró el asiento. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `reversedBy` | string (uuid) | El identificador de la reversión que deshace este asiento; null mientras no tiene ninguna. |
| `reverses` | string (uuid) | El identificador del asiento que deshace esta reversión; null para cualquier otro tipo. |
| `reversible` | boolean | Si el asiento se puede reversar por la API: false para una reversión, para un asiento ya reversado y para un asiento que registró una operación, incluida la captura de una reserva que viene de una operación, que solo esa operación deshace. |
| `sealNumber` | integer (int64) | El número del sello que contiene el asiento; null mientras espera un sello. |
| `tAccounts` | object[] | Las cuentas T del asiento, una por cuenta y moneda, en el orden en que cada una aparece por primera vez en las líneas. |
| `tAccounts[].account` | object | La cuenta, tal como está ahora. |
| `tAccounts[].account.code` | string | El código de la cuenta. |
| `tAccounts[].account.id` | string (uuid) | El identificador de la cuenta. |
| `tAccounts[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `tAccounts[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `tAccounts[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `tAccounts[].change` | integer (int64) | Lo que las líneas le hacen al saldo del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: positivo cuando crece, negativo cuando baja. |
| `tAccounts[].credits` | object[] | Las líneas crédito de la cuenta en esta moneda, el lado derecho de la T, en el orden de registro. |
| `tAccounts[].credits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].credits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].credits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].currency` | string | La moneda, por su código ISO 4217. |
| `tAccounts[].debits` | object[] | Las líneas débito de la cuenta en esta moneda, el lado izquierdo de la T, en el orden de registro. |
| `tAccounts[].debits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].debits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].debits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].effect` | string | Lo que las líneas le hacen al saldo. `increase`: crece; `decrease`: baja; `none`: no cambia. |
| `tAccounts[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `tAccounts[].totalCredits` | integer (int64) | La suma de las líneas crédito, en la unidad menor de su moneda. |
| `tAccounts[].totalDebits` | integer (int64) | La suma de las líneas débito, en la unidad menor de su moneda. |
| `tAccounts[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `totals` | object[] | Lo que mueve el asiento, un total por moneda, ordenados por moneda. |
| `totals[].amount` | integer (int64) | El total de las líneas débito del asiento en esta moneda, igual al total de sus líneas crédito, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |

**Errores**

Propios: [`entry-not-found`](../problems.md#entry-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/019ae000-0000-7000-8000-000000000030"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000030",
  "kind": "manual",
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "recordedAt": "2026-12-02T15:12:55Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": null,
  "reversedBy": null,
  "reversible": true,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 1,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 2,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```

## `POST /api/v1/entries/{entryId}/reverse`

**Reversa un asiento contable**

Registra una reversión: un asiento nuevo con las líneas del original, cada una del lado contrario, enlazado con el original por `reverses` y `reversedBy`; el original nunca se cambia. Un asiento se reversa una sola vez, una reversión no se reversa, y un asiento que registró una operación solo lo deshace esa operación. El cuerpo se puede omitir. Responde 201 con la reversión.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.record`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `entryId` | ruta | string (uuid), obligatorio | El identificador del asiento. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `description` | string | Lo que registra la reversión, de 200 caracteres como mucho; se quitan los espacios de los extremos. Si se omite o está en blanco, la reversión toma la descripción del asiento original. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checks` | object[] | Los débitos y los créditos del asiento, una comprobación por moneda, ordenadas por moneda. |
| `checks[].balanced` | boolean | Si los débitos son iguales a los créditos. |
| `checks[].credits` | integer (int64) | La suma de las líneas crédito en esta moneda, en la unidad menor de su moneda. |
| `checks[].currency` | string | La moneda, por su código ISO 4217. |
| `checks[].debits` | integer (int64) | La suma de las líneas débito en esta moneda, en la unidad menor de su moneda. |
| `description` | string | Lo que registra el asiento; una reversión registrada sin descripción tiene la del original. |
| `id` | string (uuid) | El identificador del asiento. |
| `kind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `lines` | object[] | Las líneas del asiento, por número. |
| `lines[].account` | object | La cuenta que mueve la línea, tal como está ahora. |
| `lines[].account.code` | string | El código de la cuenta. |
| `lines[].account.id` | string (uuid) | El identificador de la cuenta. |
| `lines[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `lines[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `lines[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `lines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `lines[].currency` | string | La moneda, por su código ISO 4217. |
| `lines[].number` | integer (int32) | El número de la línea en el asiento, desde 1, en el orden en que se dieron las líneas. |
| `lines[].side` | string | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |
| `origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `recordedAt` | string (date-time) | Cuándo se registró el asiento; un asiento no tiene otra fecha. |
| `recordedBy` | string (uuid) | Quién registró el asiento: el identificador de una persona o de un token de API, o `00000000-0000-0000-0000-000000000000` para el sistema. |
| `recordedByKind` | string | Qué tipo de actor registró el asiento. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema. |
| `reversedBy` | string (uuid) | El identificador de la reversión que deshace este asiento; null mientras no tiene ninguna. |
| `reverses` | string (uuid) | El identificador del asiento que deshace esta reversión; null para cualquier otro tipo. |
| `reversible` | boolean | Si el asiento se puede reversar por la API: false para una reversión, para un asiento ya reversado y para un asiento que registró una operación, incluida la captura de una reserva que viene de una operación, que solo esa operación deshace. |
| `sealNumber` | integer (int64) | El número del sello que contiene el asiento; null mientras espera un sello. |
| `tAccounts` | object[] | Las cuentas T del asiento, una por cuenta y moneda, en el orden en que cada una aparece por primera vez en las líneas. |
| `tAccounts[].account` | object | La cuenta, tal como está ahora. |
| `tAccounts[].account.code` | string | El código de la cuenta. |
| `tAccounts[].account.id` | string (uuid) | El identificador de la cuenta. |
| `tAccounts[].account.name` | string | El nombre de la cuenta, tal como está ahora. |
| `tAccounts[].account.origin` | string | Quién gestiona la cuenta. `system`: parte del plan con el que empieza cada organización, que por la API nunca cambia de nombre, ni se cierra, ni se reabre; `custom`: creada por la organización; `wallet`: la cuenta de una billetera, abierta con la billetera y que solo se cierra o se reabre a través de ella. |
| `tAccounts[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `tAccounts[].change` | integer (int64) | Lo que las líneas le hacen al saldo del lado de la naturaleza de la cuenta, en la unidad menor de su moneda: positivo cuando crece, negativo cuando baja. |
| `tAccounts[].credits` | object[] | Las líneas crédito de la cuenta en esta moneda, el lado derecho de la T, en el orden de registro. |
| `tAccounts[].credits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].credits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].credits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].currency` | string | La moneda, por su código ISO 4217. |
| `tAccounts[].debits` | object[] | Las líneas débito de la cuenta en esta moneda, el lado izquierdo de la T, en el orden de registro. |
| `tAccounts[].debits[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `tAccounts[].debits[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `tAccounts[].debits[].number` | integer (int32) | El número de la línea en su asiento. |
| `tAccounts[].effect` | string | Lo que las líneas le hacen al saldo. `increase`: crece; `decrease`: baja; `none`: no cambia. |
| `tAccounts[].normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `tAccounts[].totalCredits` | integer (int64) | La suma de las líneas crédito, en la unidad menor de su moneda. |
| `tAccounts[].totalDebits` | integer (int64) | La suma de las líneas débito, en la unidad menor de su moneda. |
| `tAccounts[].type` | string | La clase de la cuenta en el plan, la misma de su cuenta superior. `asset`: lo que la organización posee o le deben; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `totals` | object[] | Lo que mueve el asiento, un total por moneda, ordenados por moneda. |
| `totals[].amount` | integer (int64) | El total de las líneas débito del asiento en esta moneda, igual al total de sus líneas crédito, en la unidad menor de su moneda. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |

**Errores**

Propios: [`entry-not-found`](../problems.md#entry-not-found) (404), [`entry-from-operation`](../problems.md#entry-from-operation) (409), [`reversal-not-reversible`](../problems.md#reversal-not-reversible) (409), [`entry-already-reversed`](../problems.md#entry-already-reversed) (409), [`account-closed`](../problems.md#account-closed) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-reversal-0001' -H 'Content-Type: application/json' "$API/entries/019ae000-0000-7000-8000-000000000030/reverse" \
  -d '{"description":"The cleaning supplies were charged to the wrong branch"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000040",
  "kind": "reversal",
  "description": "The cleaning supplies were charged to the wrong branch",
  "recordedAt": "2026-12-02T15:13:10Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": "019ae000-0000-7000-8000-000000000030",
  "reversedBy": null,
  "reversible": false,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000040",
          "number": 1,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000040",
          "number": 2,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```

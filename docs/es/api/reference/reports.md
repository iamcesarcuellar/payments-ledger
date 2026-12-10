# Reportes

[English](../../../api/reference/reports.md) <!-- source: sha256 72a4ad27ff8dc4bf -->

El extracto, el balance de prueba, la liquidación de un comercio y su resumen de retenciones.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/reports/merchant-settlement`](#get-apiv1reportsmerchant-settlement) | Lee la liquidación de un comercio para un periodo |
| [`GET /api/v1/reports/merchant-settlement.csv`](#get-apiv1reportsmerchant-settlementcsv) | Descarga la liquidación de un comercio en CSV |
| [`GET /api/v1/reports/statement`](#get-apiv1reportsstatement) | Lee una página del extracto de una cuenta |
| [`GET /api/v1/reports/statement.csv`](#get-apiv1reportsstatementcsv) | Descarga el extracto de una cuenta en CSV |
| [`GET /api/v1/reports/trial-balance`](#get-apiv1reportstrial-balance) | Lee el balance de prueba de una moneda |
| [`GET /api/v1/reports/trial-balance.csv`](#get-apiv1reportstrial-balancecsv) | Descarga el balance de prueba de una moneda en CSV |
| [`GET /api/v1/reports/withholding-summary`](#get-apiv1reportswithholding-summary) | Lee el resumen de retenciones de un comercio para un año |

## `GET /api/v1/reports/merchant-settlement`

**Lee la liquidación de un comercio para un periodo**

Lee, en una sola instantánea del libro mayor, cada línea de la cuenta de la billetera de un comercio en el periodo, cada una en su lugar: los pagos acreditados, con la comisión, el IVA sobre la comisión y las retenciones registradas para ellos, las devoluciones y los reembolsos, las dispersiones solicitadas, canceladas, pagadas, rechazadas y devueltas, y todo lo demás. La respuesta ata el saldo inicial, más lo que se sumó, menos lo que se restó, al saldo final en el libro mayor, muestra lo que el plazo de liberación todavía aparta al final, y lista cada operación con sus identificadores. No lleva el nombre de ningún pagador ni ningún documento. Es un informe gerencial de este producto, no un estado financiero ni un certificado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | consulta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `added` | integer (int64) | Todo lo que subió el saldo de la billetera, en la unidad menor de su moneda: el neto de los pagos, las dispersiones canceladas, rechazadas o devueltas que volvieron a la billetera, y los demás créditos. |
| `asOf` | string (date-time) | Cuándo se tomó la instantánea del reporte. |
| `balanced` | boolean | Si se cumple cada igualdad. |
| `checks` | object[] | Las igualdades del reporte, en este orden: `opening_plus_additions_minus_subtractions_equals_closing`, `closing_equals_ledger_balance` solo cuando el periodo llega hasta ahora, y `payment_charges_as_recorded`. |
| `checks[].holds` | boolean | Si los dos lados son iguales. |
| `checks[].left` | integer (int64) | El lado izquierdo, en la unidad menor de la moneda; para `payment_charges_as_recorded`, cuántos pagos coinciden. |
| `checks[].name` | string | La igualdad. `opening_plus_additions_minus_subtractions_equals_closing`: el saldo inicial, más `added`, menos `subtracted`, da el saldo final; `closing_equals_ledger_balance`, solo cuando el periodo llega hasta ahora: el saldo final es igual al saldo contable de la billetera; `payment_charges_as_recorded`: lo que cada pago dejó en la billetera es el neto registrado para él, su monto menos su comisión, su IVA y sus retenciones. |
| `checks[].right` | integer (int64) | El lado derecho, en la unidad menor de la moneda; para `payment_charges_as_recorded`, cuántos pagos se contaron. |
| `closingBalance` | integer (int64) | El saldo de la billetera al final del periodo, a partir de las líneas del libro mayor, en la unidad menor de su moneda. |
| `computedClosing` | integer (int64) | `openingBalance` más `added` menos `subtracted`, en la unidad menor de su moneda. |
| `from` | string (date-time) | El inicio del periodo, incluido. |
| `ledgerBalance` | integer (int64) | El saldo contable de la billetera en la misma instantánea, en la unidad menor de su moneda; solo cuando el periodo llega hasta ahora, null en otro caso. |
| `openingBalance` | integer (int64) | El saldo de la billetera al inicio del periodo, en la unidad menor de su moneda. |
| `operations` | object[] | Las operaciones del periodo, por el momento en que se registraron y luego por el identificador del asiento. |
| `operations[].creditedTo` | string | Adónde volvió el dinero de una dispersión cancelada, rechazada o devuelta; null para los demás tipos. `wallet`: la billetera; `payouts_to_return`: la cuenta de las dispersiones que se le deben devolver al titular de una billetera cerrada. |
| `operations[].entryId` | string (uuid) | El identificador del asiento de la operación. |
| `operations[].entryKind` | string | El tipo del asiento. `manual`: registrado a mano a través de la API; `reversal`: deshace otro asiento; `hold_capture`: mueve lo que apartó una reserva; `incoming_payment`: acredita un pago que liquidó el riel simulado de pagos inmediatos; `payment_return`: devuelve un pago por el riel, o lo que se le cobró a un pago devuelto; `payout_request`: saca una dispersión de su billetera; `payout_cancellation`: devuelve una dispersión cancelada antes de cualquier lote; `payout_settlement`: salda una dispersión que pagó el banco simulado; `payout_rejection`: devuelve una dispersión que rechazó el banco; `payout_return`: devuelve una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: salda una diferencia que encontró la conciliación. |
| `operations[].fee` | integer (int64) | La comisión cobrada sobre el pago, en la unidad menor de su moneda; null salvo que la operación sea un pago. |
| `operations[].gross` | integer (int64) | El monto del pago antes de los cargos, o el monto de la devolución o del reembolso, en la unidad menor de su moneda; null para los demás tipos. |
| `operations[].operationId` | string (uuid) | El identificador del pago, la devolución, el reembolso o la dispersión; para `other`, de aquello de lo que viene su asiento, null para un asiento manual o una reversión. |
| `operations[].paymentId` | string (uuid) | El identificador del pago, para un pago, una devolución o un reembolso; null en otro caso. |
| `operations[].payoutAmount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda; null salvo que la operación sea una dispersión. |
| `operations[].recordedAt` | string (date-time) | Cuándo se registró el asiento. |
| `operations[].type` | string | Qué es la operación. `payment`: un pago acreditado a la billetera; `return`: un pago devuelto por el riel; `refund`: un reembolso de un pago; `payout_requested`: una dispersión que salió de la billetera; `payout_cancelled`: una dispersión cancelada y devuelta; `payout_paid`: una dispersión que pagó el banco simulado; `payout_rejected`: una dispersión que rechazó el banco; `payout_returned`: una dispersión que el banco devolvió después de pagarla; `other`: cualquier otra cosa que movió la billetera, como un asiento manual o una reversión. |
| `operations[].vat` | integer (int64) | El IVA sobre la comisión del pago, en la unidad menor de su moneda; null salvo que la operación sea un pago. |
| `operations[].walletEffect` | integer (int64) | Lo que la operación le hizo al saldo de la billetera, en la unidad menor de su moneda: más de 0 cuando lo subió, menos de 0 cuando lo bajó, 0 cuando no lo movió. |
| `operations[].withholdings` | integer (int64) | Lo que se retuvo del pago, en la unidad menor de su moneda; null salvo que la operación sea un pago. |
| `otherCredits` | object | Cualquier otra cosa que subió el saldo de la billetera, como un asiento manual o una reversión: cuántas líneas, y cuánto. |
| `otherCredits.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `otherCredits.count` | integer (int64) | Cuántas operaciones. |
| `otherDebits` | object | Cualquier otra cosa que bajó el saldo de la billetera: cuántas líneas, y cuánto. |
| `otherDebits.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `otherDebits.count` | integer (int64) | Cuántas operaciones. |
| `payments` | object | Los pagos acreditados a la billetera en el periodo, con lo que se les cobró. |
| `payments.count` | integer (int64) | Cuántos pagos se le acreditaron a la billetera en el periodo. |
| `payments.fee` | integer (int64) | Las comisiones cobradas sobre ellos, en la unidad menor de su moneda. |
| `payments.gross` | integer (int64) | Lo que trajeron esos pagos antes de los cargos, en la unidad menor de su moneda. |
| `payments.net` | integer (int64) | Lo que dejaron en la billetera: lo que el asiento de cada pago le hizo a su saldo, sumado, en la unidad menor de su moneda. |
| `payments.vat` | integer (int64) | El IVA sobre esas comisiones, en la unidad menor de su moneda. |
| `payments.withholdings` | integer (int64) | Lo que se les retuvo, en la unidad menor de su moneda. |
| `payouts` | object | Las dispersiones de la billetera en el periodo, por paso. |
| `payouts.cancelled` | object | Las dispersiones que se cancelaron antes de cualquier lote y cuyo dinero volvió a la billetera: cuántas, y cuánto. |
| `payouts.cancelled.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.cancelled.count` | integer (int64) | Cuántas operaciones. |
| `payouts.paid` | object | Las dispersiones que pagó el banco simulado: cuántas, y cuánto. No mueven la billetera. |
| `payouts.paid.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.paid.count` | integer (int64) | Cuántas operaciones. |
| `payouts.rejected` | object | Las dispersiones que rechazó el banco simulado: cuántas, y cuánto, ya sea que volvieran a la billetera o, por estar cerrada la billetera, fueran a las dispersiones por devolver. |
| `payouts.rejected.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.rejected.count` | integer (int64) | Cuántas operaciones. |
| `payouts.rejectedToWallet` | object | La parte de `rejected` que volvió a la billetera. |
| `payouts.rejectedToWallet.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.rejectedToWallet.count` | integer (int64) | Cuántas operaciones. |
| `payouts.requested` | object | Las dispersiones solicitadas: cuántas, y lo que sacaron de la billetera. |
| `payouts.requested.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.requested.count` | integer (int64) | Cuántas operaciones. |
| `payouts.returned` | object | Las dispersiones que el banco simulado devolvió después de pagarlas: cuántas, y cuánto, ya sea que volvieran a la billetera o, por estar cerrada la billetera, fueran a las dispersiones por devolver. |
| `payouts.returned.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.returned.count` | integer (int64) | Cuántas operaciones. |
| `payouts.returnedToWallet` | object | La parte de `returned` que volvió a la billetera. |
| `payouts.returnedToWallet.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `payouts.returnedToWallet.count` | integer (int64) | Cuántas operaciones. |
| `refunds` | object | Los reembolsos de los pagos de la billetera: cuántos, y lo que sacaron de la billetera. |
| `refunds.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `refunds.count` | integer (int64) | Cuántas operaciones. |
| `releaseHeld` | integer (int64) | Lo que las reservas del plazo de liberación todavía apartan al final del periodo, en la unidad menor de su moneda: parte del saldo, pero no disponible. |
| `releaseHolds` | integer (int32) | Cuántas de las reservas del plazo de liberación siguen activas al final. |
| `returns` | object | Las devoluciones de los pagos de la billetera: cuántas, y lo que sacaron de la billetera. |
| `returns.amount` | integer (int64) | Lo que suman, en la unidad menor de su moneda. |
| `returns.count` | integer (int64) | Cuántas operaciones. |
| `subtracted` | integer (int64) | Todo lo que bajó el saldo de la billetera, en la unidad menor de su moneda: devoluciones, reembolsos, dispersiones solicitadas y los demás débitos. |
| `to` | string (date-time) | El fin del periodo, excluido; null cuando el periodo llega hasta `asOf`. |
| `wallet` | object | La billetera del comercio. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera. |
| `wallet.currency` | string | La moneda, por su código ISO 4217. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement?walletId=019ae000-0000-7000-8000-000000000052&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001",
    "currency": "COP"
  },
  "from": "2026-12-02T15:00:00Z",
  "to": null,
  "asOf": "2026-12-02T15:19:20Z",
  "openingBalance": 0,
  "payments": {
    "count": 6,
    "gross": 49220000,
    "fee": 770640,
    "vat": 146421,
    "withholdings": 738300,
    "net": 47564639
  },
  "returns": {
    "count": 2,
    "amount": 15159197
  },
  "refunds": {
    "count": 2,
    "amount": 3500000
  },
  "payouts": {
    "requested": {
      "count": 3,
      "amount": 77000000
    },
    "cancelled": {
      "count": 0,
      "amount": 0
    },
    "paid": {
      "count": 3,
      "amount": 77000000
    },
    "rejected": {
      "count": 0,
      "amount": 0
    },
    "rejectedToWallet": {
      "count": 0,
      "amount": 0
    },
    "returned": {
      "count": 1,
      "amount": 15000000
    },
    "returnedToWallet": {
      "count": 1,
      "amount": 15000000
    }
  },
  "otherCredits": {
    "count": 3,
    "amount": 475800000
  },
  "otherDebits": {
    "count": 1,
    "amount": 235000000
  },
  "added": 538364639,
  "subtracted": 330659197,
  "computedClosing": 207705442,
  "closingBalance": 207705442,
  "ledgerBalance": 207705442,
  "releaseHeld": 32405442,
  "releaseHolds": 4,
  "checks": [
    {
      "name": "opening_plus_additions_minus_subtractions_equals_closing",
      "left": 207705442,
      "right": 207705442,
      "holds": true
    },
    {
      "name": "closing_equals_ledger_balance",
      "left": 207705442,
      "right": 207705442,
      "holds": true
    },
    {
      "name": "payment_charges_as_recorded",
      "left": 6,
      "right": 6,
      "holds": true
    }
  ],
  "balanced": true,
  "operations": [
    {
      "type": "other",
      "operationId": null,
      "paymentId": null,
      "entryId": "019ae000-0000-7000-8000-000000000118",
      "entryKind": "manual",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": null,
      "fee": null,
      "vat": null,
      "withholdings": null,
      "payoutAmount": null,
      "walletEffect": 235000000,
      "creditedTo": null
    },
    {
      "type": "payment",
      "operationId": "019ae000-0000-7000-8000-000000000119",
      "paymentId": "019ae000-0000-7000-8000-000000000119",
      "entryId": "019ae000-0000-7000-8000-000000000120",
      "entryKind": "incoming_payment",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": 8500000,
      "fee": 132000,
      "vat": 25080,
      "withholdings": 127500,
      "payoutAmount": null,
      "walletEffect": 8215420,
      "creditedTo": null
    },
    {
      "type": "payment",
      "operationId": "019ae000-0000-7000-8000-000000000121",
      "paymentId": "019ae000-0000-7000-8000-000000000121",
      "entryId": "019ae000-0000-7000-8000-000000000122",
      "entryKind": "incoming_payment",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": 14250000,
      "fee": 201000,
      "vat": 38190,
      "withholdings": 213750,
      "payoutAmount": null,
      "walletEffect": 13797060,
      "creditedTo": null
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/reports.json) las trae enteras.

## `GET /api/v1/reports/merchant-settlement.csv`

**Descarga la liquidación de un comercio en CSV**

Escribe la misma liquidación como un archivo CSV llamado `merchant-settlement-<account code>-<start day>-<end day, or now>.csv`. Sus columnas son record, name, count, amount, left, right, holds, operation_type, operation_id, payment_id, entry_id, entry_kind, recorded_at, gross, fee, vat, withholdings, payout_amount, wallet_effect y credited_to. La columna `record` dice qué es cada fila: un `summary` (name, count y amount) por cifra, en este orden: opening_balance, payments_gross, payments_fee, payments_vat, payments_withholdings, payments_net, returns, refunds, payouts_requested, payouts_cancelled, payouts_paid, payouts_rejected, payouts_rejected_to_wallet, payouts_returned, payouts_returned_to_wallet, other_credits, other_debits, added, subtracted, computed_closing, closing_balance, ledger_balance (solo cuando el periodo llega hasta ahora) y release_held (cuyo conteo es el de las reservas); luego un `check` (name, left, right y holds) por igualdad; luego un `operation` por operación, en las columnas desde operation_type en adelante. Los montos están en la unidad menor de la moneda, y un texto que empieza como una fórmula de hoja de cálculo empieza con un apóstrofo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | consulta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `text/csv`)

Sin cuerpo.

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement.csv?walletId=019ae000-0000-7000-8000-000000000052&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

record,name,count,amount,left,right,holds,operation_type,operation_id,payment_id,entry_id,entry_kind,recorded_at,gross,fee,vat,withholdings,payout_amount,wallet_effect,credited_to
summary,opening_balance,,0,,,,,,,,,,,,,,,,
summary,payments_gross,6,49220000,,,,,,,,,,,,,,,,
summary,payments_fee,6,770640,,,,,,,,,,,,,,,,
summary,payments_vat,6,146421,,,,,,,,,,,,,,,,
summary,payments_withholdings,6,738300,,,,,,,,,,,,,,,,
summary,payments_net,6,47564639,,,,,,,,,,,,,,,,
summary,returns,2,15159197,,,,,,,,,,,,,,,,
summary,refunds,2,3500000,,,,,,,,,,,,,,,,
summary,payouts_requested,3,77000000,,,,,,,,,,,,,,,,
summary,payouts_cancelled,0,0,,,,,,,,,,,,,,,,
summary,payouts_paid,3,77000000,,,,,,,,,,,,,,,,
```

(las primeras 12 líneas de 48)

## `GET /api/v1/reports/statement`

**Lee una página del extracto de una cuenta**

Lee el extracto de una cuenta auxiliar, o de la cuenta de una billetera, para el periodo, a partir de la proyección de movimientos en una sola instantánea. La respuesta tiene el saldo antes del periodo, los débitos y los créditos del periodo, el saldo a su fin del lado de la naturaleza de la cuenta, la igualdad que los ata, hasta dónde cubre la proyección el periodo, y una página de movimientos, cada uno con el saldo después de él. Es un informe gerencial de este producto, no un estado financiero.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | consulta | string (uuid) | La cuenta auxiliar del extracto; envía este parámetro o `walletId`, no los dos. |
| `walletId` | consulta | string (uuid) | La billetera de cuya cuenta es el extracto; envía este parámetro o `accountId`, no los dos. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 100 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountCode` | string | El código de la cuenta en el plan de cuentas. |
| `accountId` | string (uuid) | El identificador de la cuenta. |
| `accountName` | string | El nombre de la cuenta en el plan de cuentas. |
| `check` | object | La igualdad del periodo, `opening_plus_movements_equals_closing`: el saldo inicial, más lo que lo subió, menos lo que lo bajó, da el saldo final. El saldo final se calcula así, de modo que la igualdad siempre se cumple: muestra la aritmética. Los saldos se comprueban contra el libro mayor con `closing_balances_equal_ledger_balances`, del balance de prueba. |
| `check.holds` | boolean | Si los dos lados son iguales. |
| `check.left` | integer (int64) | El lado izquierdo, en la unidad menor de la moneda; para `closing_balances_equal_ledger_balances`, cuántas cuentas auxiliares coinciden. |
| `check.name` | string | La igualdad. `opening_plus_movements_equals_closing`, en un extracto: el saldo inicial, más lo que lo subió, menos lo que lo bajó, da el saldo final. En un balance de prueba: `period_debits_equal_credits`: los débitos del periodo son iguales a sus créditos; `opening_debit_balances_equal_credit_balances`: al inicio, los saldos de las cuentas de naturaleza débito suman lo mismo que los de las cuentas de naturaleza crédito; `closing_debit_balances_equal_credit_balances`: lo mismo al final; `closing_balances_equal_ledger_balances`, solo cuando el periodo llega hasta ahora: el saldo final de cada cuenta auxiliar es igual a su saldo contable. |
| `check.right` | integer (int64) | El lado derecho, en la unidad menor de la moneda; para `closing_balances_equal_ledger_balances`, cuántas cuentas auxiliares hay. |
| `closingBalance` | integer (int64) | El saldo al final del periodo, del lado de la naturaleza de la cuenta, en la unidad menor de su moneda. |
| `coverage` | object | Hasta dónde cubre el periodo la proyección de movimientos. |
| `coverage.checkedAt` | string (date-time) | Cuándo se comprobó la cobertura. |
| `coverage.complete` | boolean | Si el extracto está completo: el periodo terminó hace al menos un margen (5 segundos, salvo que se configure otra cosa), y la proyección tiene cada línea de la cuenta registrada antes de su fin. |
| `coverage.projectionStatus` | string | El estado de la proyección de movimientos. `ready`: no corre ninguna reconstrucción; `rebuilding`: se está reconstruyendo desde el inicio de su tópico. |
| `coverage.reason` | string | Por qué el extracto no está completo; null cuando lo está. `period_not_ended`: el periodo termina después de ahora menos el margen; `projection_behind`: a la proyección todavía le falta una línea de la cuenta registrada antes del fin. |
| `coverage.upToDate` | string (date-time) | Hasta cuándo tiene la proyección cada línea de la cuenta: cuándo se registró la línea más antigua que le falta, o ahora menos el margen cuando no le falta ninguna más antigua. |
| `credits` | integer (int64) | Lo que suman las líneas crédito de la cuenta en el periodo, en la unidad menor de su moneda. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `debits` | integer (int64) | Lo que suman las líneas débito de la cuenta en el periodo, en la unidad menor de su moneda. |
| `from` | string (date-time) | El inicio del periodo, incluido. |
| `items` | object[] | Los movimientos de la página, primero el más antiguo, cada uno con el saldo después de él. |
| `items[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `items[].balanceAfter` | integer (int64) | El saldo de la cuenta después de esta línea, del lado de su naturaleza, en la unidad menor de su moneda. |
| `items[].entryId` | string (uuid) | El identificador del asiento al que pertenece la línea. |
| `items[].entryKind` | string | El tipo del asiento. `manual`: registrado a mano a través de la API; `reversal`: deshace otro asiento; `hold_capture`: mueve lo que apartó una reserva; `incoming_payment`: acredita un pago que liquidó el riel simulado de pagos inmediatos; `payment_return`: devuelve un pago por el riel, o lo que se le cobró a un pago devuelto; `payout_request`: saca una dispersión de su billetera; `payout_cancellation`: devuelve una dispersión cancelada antes de cualquier lote; `payout_settlement`: salda una dispersión que pagó el banco simulado; `payout_rejection`: devuelve una dispersión que rechazó el banco; `payout_return`: devuelve una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: salda una diferencia que encontró la conciliación. |
| `items[].lineNumber` | integer (int32) | El número de la línea dentro de su asiento, desde 1. |
| `items[].origin` | object | De dónde viene el asiento: el tipo `hold` para una captura, `incoming_payment`, `payment_return`, `payout` o `reconciliation_resolution`. Null para un asiento manual y para una reversión. |
| `items[].origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el de la dispersión o el del ajuste. |
| `items[].origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `items[].recordedAt` | string (date-time) | Cuándo se registró el asiento. |
| `items[].reverses` | string (uuid) | El identificador del asiento que este reversa; null salvo que el asiento sea una reversión. |
| `items[].side` | string | El lado de la línea. `debit`: debita la cuenta; `credit`: acredita la cuenta. Una línea del lado de la naturaleza de la cuenta sube su saldo; una del otro lado lo baja. |
| `movements` | integer (int64) | Cuántas líneas de la cuenta tiene el periodo entero, en todas las páginas juntas. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |
| `normalSide` | string | El lado que sube el saldo de la cuenta. `debit`: en los activos y los gastos; `credit`: en los pasivos, el patrimonio y los ingresos. |
| `openingBalance` | integer (int64) | El saldo antes del periodo, del lado de la naturaleza de la cuenta, en la unidad menor de su moneda. |
| `to` | string (date-time) | El fin del periodo, excluido: el `to` que se pidió, o el instante de la solicitud cuando se omitió. |
| `walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-not-found`](../problems.md#account-not-found) (404), [`statement-account-required`](../problems.md#statement-account-required) (400), [`report-period-too-long`](../problems.md#report-period-too-long) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/statement?walletId=019ae000-0000-7000-8000-000000000043&from=2026-12-02T15:00:00Z&limit=3"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "accountCode": "2200.0000002",
  "accountName": "Café Demo Manila",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "currency": "COP",
  "normalSide": "credit",
  "from": "2026-12-02T15:00:00Z",
  "to": "2026-12-02T15:19:00Z",
  "openingBalance": 0,
  "debits": 172116234,
  "credits": 271300000,
  "closingBalance": 99183766,
  "movements": 33,
  "check": {
    "name": "opening_plus_movements_equals_closing",
    "left": 99183766,
    "right": 99183766,
    "holds": true
  },
  "coverage": {
    "complete": false,
    "reason": "period_not_ended",
    "upToDate": "2026-12-02T15:18:55Z",
    "checkedAt": "2026-12-02T15:19:00Z",
    "projectionStatus": "ready"
  },
  "items": [
    {
      "entryId": "019ae000-0000-7000-8000-000000000140",
      "lineNumber": 2,
      "entryKind": "manual",
      "origin": null,
      "reverses": null,
      "side": "credit",
      "amount": 118000000,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 118000000
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000141",
      "lineNumber": 2,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000142"
      },
      "reverses": null,
      "side": "credit",
      "amount": 1250000,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 119250000
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000141",
      "lineNumber": 3,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000142"
      },
      "reverses": null,
      "side": "debit",
      "amount": 11250,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 119238750
    }
  ],
  "nextCursor": "EXAMPLE-cursor-8"
}
```

## `GET /api/v1/reports/statement.csv`

**Descarga el extracto de una cuenta en CSV**

Escribe el extracto entero del periodo, a partir de una sola instantánea de la proyección de movimientos, como un archivo CSV llamado `statement-<account code>-<start day>-<end day, or now>.csv`; un extracto que pasaría de 100.000 filas, salvo que se configure otra cosa, se rechaza antes de escribir nada. Sus columnas son account_id, account_code, currency, normal_side, record, instant, entry_id, line_number, entry_kind, origin_type, origin_id, reverses_entry_id, debit, credit y balance, y cada fila repite las cuatro primeras. La columna `record` dice qué es cada fila: `opening` (instant: el inicio; balance: el saldo antes del periodo), un `movement` por cada línea de la cuenta, primero la más antigua (con su asiento, su débito o su crédito, y el saldo después de ella), `totals` (los débitos y los créditos del periodo), `closing` (instant: el fin; balance: el saldo final) y, por último, `complete` (instant: el fin) o `incomplete` (instant: hasta cuándo está al día la proyección, con el motivo en entry_kind). Los montos están en la unidad menor de la moneda, y un texto que empieza como una fórmula de hoja de cálculo empieza con un apóstrofo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | consulta | string (uuid) | La cuenta auxiliar del extracto; envía este parámetro o `walletId`, no los dos. |
| `walletId` | consulta | string (uuid) | La billetera de cuya cuenta es el extracto; envía este parámetro o `accountId`, no los dos. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `text/csv`)

Sin cuerpo.

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-not-found`](../problems.md#account-not-found) (404), [`statement-account-required`](../problems.md#statement-account-required) (400), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/statement.csv?walletId=019ae000-0000-7000-8000-000000000043&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

account_id,account_code,currency,normal_side,record,instant,entry_id,line_number,entry_kind,origin_type,origin_id,reverses_entry_id,debit,credit,balance
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,opening,2026-12-02T15:00:00Z,,,,,,,,,0
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000140,2,manual,,,,,118000000,118000000
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,,1250000,119250000
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,3,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,11250,,119238750
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,5,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,2138,,119236612
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,7,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,18750,,119217862
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,,4800000,124017862
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,3,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,43200,,123974662
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,5,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,8208,,123966454
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,7,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,72000,,123894454
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000145,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000146,,,980000,124874454
```

(las primeras 12 líneas de 38)

## `GET /api/v1/reports/trial-balance`

**Lee el balance de prueba de una moneda**

Lee las líneas propias del libro mayor en una sola instantánea, nunca la proyección de movimientos: para cada cuenta auxiliar de la moneda, su saldo al inicio del periodo, sus débitos y sus créditos en él y su saldo al final, cada uno del lado de la naturaleza de la cuenta, con un subtotal para cada cuenta agrupadora hasta las cinco clases. La respuesta agrega los totales del periodo y las igualdades del reporte, cada una con sus dos lados. Cuando el periodo llega hasta ahora, cada cuenta auxiliar también lleva su saldo contable, y una igualdad más compara los dos. Es un informe gerencial de este producto, hecho con su plan de cuentas de ejemplo, no un estado financiero.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `currency` | consulta | string, obligatorio | La moneda, por su código ISO 4217: tres letras, en mayúsculas o minúsculas. Obligatoria. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `asOf` | string (date-time) | Cuándo se tomó la instantánea del reporte. |
| `balanced` | boolean | Si se cumple cada igualdad. |
| `checks` | object[] | Las igualdades del reporte, en este orden: `period_debits_equal_credits`, `opening_debit_balances_equal_credit_balances`, `closing_debit_balances_equal_credit_balances` y, cuando el periodo llega hasta ahora, `closing_balances_equal_ledger_balances`. |
| `checks[].holds` | boolean | Si los dos lados son iguales. |
| `checks[].left` | integer (int64) | El lado izquierdo, en la unidad menor de la moneda; para `closing_balances_equal_ledger_balances`, cuántas cuentas auxiliares coinciden. |
| `checks[].name` | string | La igualdad. `opening_plus_movements_equals_closing`, en un extracto: el saldo inicial, más lo que lo subió, menos lo que lo bajó, da el saldo final. En un balance de prueba: `period_debits_equal_credits`: los débitos del periodo son iguales a sus créditos; `opening_debit_balances_equal_credit_balances`: al inicio, los saldos de las cuentas de naturaleza débito suman lo mismo que los de las cuentas de naturaleza crédito; `closing_debit_balances_equal_credit_balances`: lo mismo al final; `closing_balances_equal_ledger_balances`, solo cuando el periodo llega hasta ahora: el saldo final de cada cuenta auxiliar es igual a su saldo contable. |
| `checks[].right` | integer (int64) | El lado derecho, en la unidad menor de la moneda; para `closing_balances_equal_ledger_balances`, cuántas cuentas auxiliares hay. |
| `closingCreditBalances` | integer (int64) | La suma de los saldos finales de las cuentas auxiliares de naturaleza crédito (pasivos, patrimonio e ingresos), en la unidad menor de su moneda. |
| `closingDebitBalances` | integer (int64) | La suma de los saldos finales de las cuentas auxiliares de naturaleza débito (activos y gastos), en la unidad menor de su moneda. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `from` | string (date-time) | El inicio del periodo, incluido. |
| `openingCreditBalances` | integer (int64) | La suma de los saldos iniciales de las cuentas auxiliares de naturaleza crédito (pasivos, patrimonio e ingresos), en la unidad menor de su moneda. |
| `openingDebitBalances` | integer (int64) | La suma de los saldos iniciales de las cuentas auxiliares de naturaleza débito (activos y gastos), en la unidad menor de su moneda. |
| `rows` | object[] | Las filas, por código de cuenta: cada cuenta auxiliar de la moneda, abierta o cerrada, y el subtotal de cada cuenta agrupadora que tiene una de ellas debajo. |
| `rows[].accountId` | string (uuid) | El identificador de la cuenta. |
| `rows[].closingBalance` | integer (int64) | El saldo al final del periodo, del lado de la naturaleza de la cuenta y en negativo del otro lado, en la unidad menor de su moneda. El de una cuenta agrupadora es la suma de los de sus cuentas auxiliares. |
| `rows[].code` | string | El código de la cuenta en el plan de cuentas. |
| `rows[].credits` | integer (int64) | Los créditos del periodo, en la unidad menor de su moneda. Los de una cuenta agrupadora son la suma de los de sus cuentas auxiliares. |
| `rows[].debits` | integer (int64) | Los débitos del periodo, en la unidad menor de su moneda. Los de una cuenta agrupadora son la suma de los de sus cuentas auxiliares. |
| `rows[].kind` | string | Qué es la fila. `group`: el subtotal de las cuentas auxiliares bajo una cuenta agrupadora; `posting`: una cuenta que recibe asientos. |
| `rows[].ledgerBalance` | integer (int64) | El saldo contable de la cuenta en la misma instantánea, del lado de su naturaleza, en la unidad menor de su moneda: su saldo guardado con los cambios todavía pendientes. Solo para una cuenta auxiliar cuando el periodo llega hasta ahora; null en otro caso. |
| `rows[].level` | integer (int32) | Qué tan abajo cuelga la cuenta en el plan: 0 para las cinco clases, 1 para las cuentas justo debajo de ellas, y así sucesivamente. |
| `rows[].name` | string | El nombre de la cuenta en el plan de cuentas. |
| `rows[].normalSide` | string | El lado que sube el saldo de la cuenta. `debit`: en los activos y los gastos; `credit`: en los pasivos, el patrimonio y los ingresos. |
| `rows[].openingBalance` | integer (int64) | El saldo al inicio del periodo, del lado de la naturaleza de la cuenta y en negativo del otro lado, en la unidad menor de su moneda. El de una cuenta agrupadora es la suma de los de sus cuentas auxiliares. |
| `rows[].parentId` | string (uuid) | El identificador de la cuenta agrupadora de la que cuelga la cuenta; null para las cinco clases. |
| `rows[].purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `rows[].type` | string | La clase de la cuenta. `asset`: lo que la organización posee o se le debe; `liability`: lo que debe; `equity`: la participación de los socios; `income`: lo que gana; `expense`: lo que gasta. |
| `rows[].walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `to` | string (date-time) | El fin del periodo, excluido; null cuando el periodo llega hasta `asOf`. |
| `totalCredits` | integer (int64) | Los créditos del periodo de todas las cuentas auxiliares, en la unidad menor de su moneda. |
| `totalDebits` | integer (int64) | Los débitos del periodo de todas las cuentas auxiliares, en la unidad menor de su moneda. |

**Errores**

Propios: [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "currency": "COP",
  "from": "2026-12-02T15:00:00Z",
  "to": null,
  "asOf": "2026-12-02T15:19:10Z",
  "rows": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000005",
      "code": "1000",
      "name": "Assets",
      "purpose": "assets",
      "type": "asset",
      "kind": "group",
      "level": 0,
      "parentId": null,
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 3304900000,
      "credits": 492640000,
      "closingBalance": 2812260000,
      "ledgerBalance": null
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing",
      "purpose": "rail_clearing",
      "type": "asset",
      "kind": "posting",
      "level": 1,
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 418450000,
      "credits": 372190000,
      "closingBalance": 46260000,
      "ledgerBalance": 46260000
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "code": "1200",
      "name": "Payout bank",
      "purpose": "payout_bank",
      "type": "asset",
      "kind": "posting",
      "level": 1,
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 2886450000,
      "credits": 120450000,
      "closingBalance": 2766000000,
      "ledgerBalance": 2766000000
    }
  ],
  "totalDebits": 3953311595,
  "totalCredits": 3953311595,
  "openingDebitBalances": 0,
  "openingCreditBalances": 0,
  "closingDebitBalances": 2812260000,
  "closingCreditBalances": 2812260000,
  "checks": [
    {
      "name": "period_debits_equal_credits",
      "left": 3953311595,
      "right": 3953311595,
      "holds": true
    },
    {
      "name": "opening_debit_balances_equal_credit_balances",
      "left": 0,
      "right": 0,
      "holds": true
    },
    {
      "name": "closing_debit_balances_equal_credit_balances",
      "left": 2812260000,
      "right": 2812260000,
      "holds": true
    }
  ],
  "balanced": true
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/reports.json) las trae enteras.

## `GET /api/v1/reports/trial-balance.csv`

**Descarga el balance de prueba de una moneda en CSV**

Escribe el mismo balance de prueba como un archivo CSV llamado `trial-balance-<currency>-<start day>-<end day, or now>.csv`. Sus columnas son record, currency, code, name, type, kind, level, normal_side, opening_balance, debits, credits, closing_balance, ledger_balance y holds. La columna `record` dice qué es cada fila: un `account` por cada fila del reporte, luego un `totals` con los débitos y los créditos del periodo, luego un `check` por igualdad, con su nombre en code, su lado izquierdo en opening_balance, su lado derecho en closing_balance, y si se cumple en holds. Los montos están en la unidad menor de la moneda, y un texto que empieza como una fórmula de hoja de cálculo empieza con un apóstrofo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reports.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `currency` | consulta | string, obligatorio | La moneda, por su código ISO 4217: tres letras, en mayúsculas o minúsculas. Obligatoria. |
| `from` | consulta | string (date-time), obligatorio | El inicio del periodo, incluido. Obligatorio, como un instante; el periodo dura como mucho 366 días, salvo que se configure otra cosa. |
| `to` | consulta | string (date-time) | El fin del periodo, excluido; ahora si se omite. Es posterior a `from`. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `text/csv`)

Sin cuerpo.

**Errores**

Propios: [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance.csv?currency=COP&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

record,currency,code,name,type,kind,level,normal_side,opening_balance,debits,credits,closing_balance,ledger_balance,holds
account,COP,1000,Assets,asset,group,0,debit,0,3304900000,492640000,2812260000,,
account,COP,1100,Instant-payment rail clearing,asset,posting,1,debit,0,418450000,372190000,46260000,46260000,
account,COP,1200,Payout bank,asset,posting,1,debit,0,2886450000,120450000,2766000000,2766000000,
account,COP,2000,Liabilities,liability,group,0,credit,0,629713315,941340255,311626940,,
account,COP,2100,Customer wallets,liability,group,1,credit,0,0,0,0,,
account,COP,2100.0000003,Mariana Zapata,liability,posting,2,credit,0,0,0,0,0,
account,COP,2200,Merchant wallets,liability,group,1,credit,0,504430792,811320000,306889208,,
account,COP,2200.0000001,Flores Demo Santa Elena,liability,posting,2,credit,0,332314558,540020000,207705442,207705442,
account,COP,2200.0000002,Café Demo Manila,liability,posting,2,credit,0,172116234,271300000,99183766,99183766,
account,COP,2300,Payouts in transit,liability,posting,1,credit,0,125000000,125000000,0,0,
account,COP,2400,VAT payable,liability,posting,1,credit,0,47173,167455,120282,120282,
```

(las primeras 12 líneas de 30)

## `GET /api/v1/reports/withholding-summary`

**Lee el resumen de retenciones de un comercio para un año**

Reúne, para la billetera de un comercio y un año, los datos de la organización como agente de retención vigentes ahora, los datos del comercio y, por regla de retención y porcentaje, la base y lo que se retuvo de los pagos del comercio. Un pago cuenta en el año en que se acreditó, en la zona horaria America/Bogota, salvo que una devolución haya deshecho sus cargos. El documento del comercio sale enmascarado salvo que quien llama también tenga `personal.data.view`. El resumen no lleva firma y no es un certificado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `pricing.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | consulta | string (uuid), obligatorio | El identificador de la billetera del comercio. |
| `year` | consulta | integer (int32), obligatorio | El año, de 2000 a 9999. Va del 1 de enero al 31 de diciembre en la zona horaria America/Bogota. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `agent` | object | Los datos de la organización como agente de retención, en su versión vigente ahora. |
| `agent.address` | string | La dirección de la organización. |
| `agent.city` | string | La ciudad de la dirección. |
| `agent.legalName` | string | La razón social de la organización, de sus datos como agente de retención vigentes ahora. |
| `agent.nit` | string | El NIT de la organización: los dígitos, un guion y el dígito de verificación. |
| `city` | string | La ciudad de la dirección del agente de retención, la misma de `agent.city`. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `generatedAt` | string (date-time) | Cuándo se hizo el resumen. |
| `lines` | object[] | Una línea por regla de retención, nombre y porcentaje, primero la regla más antigua, luego por porcentaje y nombre; una lista vacía cuando ningún pago del año tuvo una retención. |
| `lines[].base` | integer (int64) | Lo que suman esos pagos, en la unidad menor de su moneda. |
| `lines[].concept` | string | El nombre de la regla en la versión que se aplicó. |
| `lines[].payments` | integer (int64) | A cuántos de los pagos del año se les aplicó la regla con este nombre y este porcentaje. |
| `lines[].rate` | integer (int32) | El porcentaje que se aplicó, en milésimas de punto porcentual (1200 es 1,2 %). |
| `lines[].ruleId` | string (uuid) | El identificador de la regla de retención. |
| `lines[].tax` | string | El impuesto a título del cual retiene la regla. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `lines[].withheld` | integer (int64) | Lo que la regla retuvo de esos pagos, en la unidad menor de su moneda. |
| `merchant` | object | El comercio: su billetera, el nombre de su titular y su documento. |
| `merchant.document` | object | El documento de identidad del titular, tal como está ahora. |
| `merchant.document.number` | string | El número del documento: completo cuando quien llama también tiene `personal.data.view`; si no, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `merchant.document.type` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `merchant.name` | string | El nombre del titular de la billetera, tal como está ahora. |
| `merchant.walletId` | string (uuid) | El identificador de la billetera del comercio. |
| `paymentConcept` | string | Qué fueron los pagos, como un código: siempre `incoming_instant_payments`, pagos entrantes del riel simulado de pagos inmediatos. |
| `payments` | integer (int64) | Cuántos de los pagos del comercio acreditados en el año, y no devueltos, tuvieron una retención. |
| `totalBase` | integer (int64) | Lo que suman esos pagos, en la unidad menor de su moneda. |
| `totalWithheld` | integer (int64) | Lo que se les retuvo, la suma del `withheld` de las líneas, en la unidad menor de su moneda. |
| `year` | integer (int32) | El año que cubre el resumen: los pagos acreditados del 1 de enero al 31 de diciembre en la zona horaria America/Bogota. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`merchant-document-required`](../problems.md#merchant-document-required) (422), [`withholding-agent-required`](../problems.md#withholding-agent-required) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/withholding-summary?walletId=019ae000-0000-7000-8000-000000000052&year=2026"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "year": 2026,
  "city": "Medellín",
  "agent": {
    "legalName": "Demo Marketplace SAS",
    "nit": "999000111-4",
    "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
    "city": "Medellín"
  },
  "merchant": {
    "walletId": "019ae000-0000-7000-8000-000000000052",
    "name": "Flores Demo Santa Elena",
    "document": {
      "type": "nit",
      "number": "999000222-3"
    }
  },
  "currency": "COP",
  "paymentConcept": "incoming_instant_payments",
  "payments": 4,
  "totalBase": 33530000,
  "totalWithheld": 502950,
  "lines": [
    {
      "ruleId": "019ae000-0000-7000-8000-000000000060",
      "tax": "income",
      "concept": "Income tax withholding (example rate)",
      "rate": 1500,
      "payments": 4,
      "base": 33530000,
      "withheld": 502950
    }
  ],
  "generatedAt": "2026-12-02T15:19:30Z"
}
```

# Cambios incompatibles declarados a propósito

[English](../../api/declared-changes.md) <!-- source: sha256 cc062fbed2d4562d -->

Los cambios de `/api/v1` que notaría un programa cliente existente, para quien escribe un programa cliente de la API.
`make test-contracts` compara el documento OpenAPI de una rama con el de main y falla con uno que no esté declarado aquí
(ADR 142); [Qué cambia dentro de /api/v1](README.md#qué-cambia-dentro-de-apiv1), en la guía, dice qué cambios son
incompatibles y cuáles no. Declarar uno aquí es una decisión tomada a propósito, con su fecha y su motivo, antes de la
primera versión publicada o con una versión nueva de la API: cada línea de abajo nombra las operaciones y el cambio, con
las palabras de oasdiff donde oasdiff lo reporta.

### 10 de diciembre de 2026

- POST /api/v1/webhooks un cuerpo sin `url`, `description` o `eventTypes` se rechaza con `400 invalid-request`, con el
  puntero del campo

  La operación comprueba su cuerpo como lo declara el documento (ADR 295). Una `url` ausente era
  `422 webhook-url-invalid` antes; una vacía lo sigue siendo.

- GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code `payment-amount-out-of-range` nombra el parámetro
  (`parameter: amount`) en lugar de apuntar dentro de un cuerpo (`pointer: #/amount`)

- POST /api/v1/wallets `document-invalid` apunta a `#/holder/document/number`, donde la solicitud lleva el número, en
  lugar de `#/number`

- GET /api/v1/accounts/{accountId}/movements/summary con `from` y sin `to`, un inicio en el presente o después se
  rechaza nombrando `from`, el parámetro que la solicitud envió, en lugar de `to`

- GET /api/v1/reconciliation/proof antes del primer archivo conciliado de la organización responde el saldo de su cuenta
  de compensación como en tránsito, también antes de que el libro mayor lea por primera vez su buzón en el riel; antes
  respondía ceros

- GET /api/v1/reports/merchant-settlement y su CSV: una dispersión cancelada dentro del periodo después de que su
  billetera se cerró muestra el paso `payout_cancelled`, abonado a `payouts_to_return`, adonde fue su dinero

  oasdiff no ve ninguno de estos, porque ninguna forma cambia; cada uno se declara porque un programa cliente podría
  notarlo (ADR 295). Todo `401 invalid-credentials` lleva ahora `WWW-Authenticate: Bearer realm="payments-ledger"`, como
  lo llevan las demás respuestas `401` de la API.

### 9 de diciembre de 2026

- Cinco records tenían en el documento los campos de otro record, en cada operación que los lee o los responde, una
  línea por cambio como lo nombra oasdiff:
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/generation` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/measuredAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/name` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/rebuildFinishedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/rebuildStartedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/state` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/generation` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/measuredAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/name` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/rebuildFinishedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/rebuildStartedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/state` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/available` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/held` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/available` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/balance` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/held` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/available` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/held` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/available` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/held` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/available` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/balance` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/held` from the response with the `200` status
  - GET /api/v1/health removed the optional property `invariants/evaluation` from the response with the `200` status
  - GET /api/v1/health removed the optional property `invariants/failures` from the response with the `200` status
  - GET /api/v1/health the `invariants/rules` response's property `type/format` changed from `array<object>` to `integer/int32` for status `200`
  - POST /api/v1/holds/{holdId}/capture added the new required request property `destinations/items/accountId`
  - POST /api/v1/holds/{holdId}/capture added the new required request property `destinations/items/amount`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/accountNumber`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/accountType`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/bankCode`
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/kind` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/document` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/id` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/kind` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/kind` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/kind` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/document` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/id` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/kind` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/document` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/externalReference` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/id` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/kind` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/document` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/externalReference` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/id` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/kind` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/document` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/externalReference` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/id` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/kind` from the response with the `200` status

  El documento guardaba un esquema por cada nombre simple de un record, y cinco pares de records con el mismo nombre y
  otros campos compartían uno: el titular de una cuenta de destino quedaba descrito con los campos del titular de una
  billetera, los destinos de la captura de una reserva con los de una cuenta de destino, los totales de un asiento con
  los de una cuenta, la proyección de los movimientos con la de la salud del sistema, y las invariantes de la salud con
  la respuesta propia de las invariantes. La API siempre leyó y respondió los campos de cada record; ahora el documento
  nombra cada record aparte y dice sus campos (ADR 286). Un programa cliente generado antes a partir del documento
  encontraba campos que nunca llegaban, y habría enviado unos destinos de captura que la API rechaza: nada de lo que hace
  la API cambió.

- GET /api/v1/auth/csrf deleted the `query` request parameter `token`

  El documento mostraba, como parámetro obligatorio de la consulta, el token CSRF que Spring Security le da al método de
  la operación: la API nunca leyó uno de la consulta (ADR 286).

### 4 de diciembre de 2026

- GET /api/v1/organization/security-events added the new `password_changed` enum value to the `items/items/kind` response property for the response status `200`
- GET /api/v1/organization/security-events added the new `password_change_failed` enum value to the `items/items/kind` response property for the response status `200`

  Una persona ahora cambia su propia contraseña (`PUT /api/v1/me/password`, ADR 205), y la bitácora de seguridad guarda
  cada cambio y cada contraseña actual equivocada, como guarda los inicios de sesión. Un programa cliente que decide según
  cada tipo que conoce encuentra dos más.

- Cada operación que escribe: un rechazo de la base de datos por una regla que la operación no espera se responde con
  `500 internal-error`

  La creación de una cuenta de usuario, la creación de un token, la creación de una cuenta, la creación de un titular y
  su documento, y la reversión de un asiento respondían su propio `409` ante cualquier rechazo de la base de datos del
  mismo tipo, sin importar qué regla lo hubiera rechazado. Ahora lo responden solo cuando la regla que rechazó es aquella
  de la que trata el caso; cualquier otra es un error del servidor, que queda en el registro y se cuenta (ADR 206).
  oasdiff no lo ve, porque ninguna forma cambia; se declara porque un programa cliente podría notarlo.

### 2 de diciembre de 2026

- POST /api/v1/organization/members API removed without deprecation

  Un miembro se agregaba con la dirección de correo electrónico de una cuenta de usuario registrada, y la respuesta decía
  si alguien se había registrado con esa dirección. En su lugar, las personas entran por una invitación,
  `/api/v1/organization/invitations`, que responde lo mismo se haya registrado o no alguien con esa dirección de correo
  electrónico (ADR 156).

- POST /api/v1/organization/tokens the `scopes` request property's maxItems was set to `64`

  Cada lista que recibe una solicitud tiene un máximo (ADR 162). Hay 39 permisos, así que un token que nombre cada uno
  una vez queda muy por debajo de él.

- components `DocumentResponse` `number`, `PaymentKeyResponse` y `KeyResponse` `value` de una llave de documento,
  `PayerResponse` `account`, y `DestinationResponse` `accountNumber` y el `documentNumber` de su titular se enmascaran,
  en cada operación que los responde

  Los documentos de identidad y las cuentas bancarias salen enmascarados, sin importar quién pregunte, como `****` y sus
  últimos caracteres (ADR 180): en las billeteras y sus titulares, las llaves, los pagos, las cuentas de destino y las
  dispersiones, incluidas las respuestas repetidas. El archivo del lote para el banco y el código QR de una llave los
  llevan completos, como antes. oasdiff no lo ve, porque ninguna forma cambia; se declara porque un programa cliente que
  lee los valores lo notaría.

- GET /api/v1/reports/withholding-summary el `document.number` del comercio se enmascara salvo que quien lee tenga
  `personal.data.view`

  El resumen es donde se necesita completo el documento de un comercio, para su certificado; sale completo para los
  propietarios y los administradores y para un token al que se le conceda el permiso nuevo (ADR 180).

- El enum de los permisos agregó los valores `personal.data.view` y `security.view`, en cada respuesta que lista
  permisos, una línea por respuesta tal como la nombra oasdiff:
  - POST /api/v1/auth/login added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/login added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/register added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/register added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/me added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/me added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/organization added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - GET /api/v1/organization added the new `security.view` enum value to the `permissions/items` response property for the response status `200`
  - PATCH /api/v1/organization added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - PATCH /api/v1/organization added the new `security.view` enum value to the `permissions/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `personal.data.view` enum value to the `grantable/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `personal.data.view` enum value to the `peopleOnly/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `security.view` enum value to the `grantable/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `security.view` enum value to the `peopleOnly/items` response property for the response status `200`
  - GET /api/v1/organizations added the new `personal.data.view` enum value to the `items/items/permissions/items` response property for the response status `200`
  - GET /api/v1/organizations added the new `security.view` enum value to the `items/items/permissions/items` response property for the response status `200`
  - POST /api/v1/organizations added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - POST /api/v1/organizations added the new `security.view` enum value to the `permissions/items` response property for the response status `200`

  Dos permisos: ver completo el documento de un comercio en su resumen de retenciones, que se le puede conceder a un
  token, y leer la bitácora de seguridad, que solo tienen las personas (ADR 180, 181). Un programa cliente que lista los
  permisos encuentra dos valores nuevos; el documento lista todos los permisos en cada lista, así que `security.view`
  también aparece entre los valores de `grantable`, aunque nunca se le concede a ningún token.

- GET /api/v1/entries y las demás operaciones que responden la `description` de un asiento o de una reserva: los
  asientos y las reservas registrados para pagos, reembolsos, devoluciones y dispersiones nombran el pago por el
  identificador del riel y la cuenta de destino por su banco, ya no por el nombre del pagador o del titular

  Un asiento nunca cambia, así que el nombre de una persona en él nunca se podría corregir ni borrar (ADR 180). Los
  asientos registrados antes conservan sus descripciones. El evento `movement.recorded` no lleva descripción.

- GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId} el valor `unreachable` del `outcome` de un intento reemplazó
  los valores `timeout` y `connection_error`, y en ese caso su `durationMs` y su `error` son null

  Un intento que no llegaba a su destino decía por qué y cuánto esperó: suficiente para hacer un mapa de qué escucha
  dónde dentro de una red (ADR 172). Ahora solo dice que no llegó, también para los intentos hechos antes del cambio.
  oasdiff no lo ve, porque el documento no lista valores de `outcome`; se declara porque un programa cliente que los lee
  lo notaría.

- POST /api/v1/webhooks un destino cuyo host se resuelve dentro de una red, o no se resuelve, se rechaza con
  `webhook-url-not-allowed`

  Fuera de una pila local o de las pruebas, los webhooks se envían solo a direcciones públicas (ADR 170). Un destino de
  ese tipo se aceptaba antes; uno creado entonces se conserva, y sus intentos se rechazan antes de conectarse y se
  muestran como `unreachable`.

- GET /api/v1/reports/statement.csv, GET /api/v1/reports/trial-balance.csv y GET
  /api/v1/reports/merchant-settlement.csv un texto que empieza por `=`, `+`, `-`, `@`, un tabulador o un retorno de carro
  empieza con un apóstrofo

  Para que una hoja de cálculo no lo ejecute como una fórmula (ADR 166). Los montos y los demás números no cambian.

# Tipos de problema

[English](../../api/problems.md) <!-- source: sha256 9cd46ba8e5824dff -->

El catálogo de los errores de la API: cada tipo de problema que la API y sus simuladores pueden responder, con su estado
HTTP, su título y lo que significa, y luego, tipo por tipo, cuándo llega y qué hace al respecto un programa cliente. Es
para quien escribe un sistema que se conecta a la API y tiene que distinguir un error de otro.
[La referencia de la API](reference/README.md) lista los tipos que puede responder cada operación, y
[la guía de la API](README.md#errores) dice en qué orden se verifica una solicitud.

Cada error de la API es un problema RFC 9457 (`application/problem+json`). El miembro `type` es la dirección de la
versión en inglés de esta página, seguida de `#` y uno de los identificadores de abajo; los programas cliente deben
decidir según ese identificador, nunca según `title` ni `detail`. Los errores sin un tipo documentado usan
`about:blank` y se describen solo por su estado HTTP. Algunos tipos agregan miembros propios, que se describen abajo;
un miembro `pointer` es un JSON Pointer dentro del cuerpo de la solicitud, como `#/lines/1/amount`.

<!-- list: problems -->
| Identificador | Estado | Título | Significado |
| --- | --- | --- | --- |
| [invalid-request](#invalid-request) | 400 | La solicitud no es válida | Uno o más campos no son válidos |
| [malformed-request](#malformed-request) | 400 | No se pudo leer el cuerpo de la solicitud | Falta el cuerpo, no es JSON válido o tiene un valor del tipo equivocado |
| [invalid-parameter](#invalid-parameter) | 400 | Parámetro no válido | Falta un parámetro de consulta o de ruta, o no es válido |
| [password-too-long](#password-too-long) | 400 | Contraseña demasiado larga | La contraseña es más larga que la más larga permitida |
| [password-too-short](#password-too-short) | 400 | Contraseña demasiado corta | La contraseña es más corta que la más corta permitida |
| [password-too-common](#password-too-common) | 400 | Contraseña demasiado común | La contraseña es una de las más comunes, una repetición, o la propia dirección o el nombre de la persona |
| [organization-required](#organization-required) | 400 | Se requiere una organización | Falta el encabezado `Organization-Id` |
| [statement-account-required](#statement-account-required) | 400 | Se requiere una cuenta | Un extracto nombra una cuenta o una billetera, no las dos |
| [idempotency-key-required](#idempotency-key-required) | 400 | Se requiere una clave de idempotencia | La operación exige una `Idempotency-Key`, y la solicitud no tiene ninguna |
| [idempotency-key-invalid](#idempotency-key-invalid) | 400 | Clave de idempotencia no válida | El encabezado `Idempotency-Key` no tiene la forma documentada |
| [rail-message-invalid](#rail-message-invalid) | 400 | Mensaje no válido | Un mensaje a los endpoints del riel no es el mensaje ISO 20022 o JSON que se espera |
| [bank-file-invalid](#bank-file-invalid) | 400 | Archivo no válido | Simulador: el cuerpo no es un archivo de lote que lea el banco simulado |
| [authentication-required](#authentication-required) | 401 | Se requiere autenticación | La solicitud no tiene una sesión válida ni un token de API |
| [token-invalid](#token-invalid) | 401 | Token de API no válido | El token de API es desconocido, está revocado o está vencido (la respuesta nunca dice cuál) |
| [invalid-credentials](#invalid-credentials) | 401 | Credenciales no válidas | Correo electrónico o contraseña equivocados |
| [rail-signature-invalid](#rail-signature-invalid) | 401 | Firma no válida | Un mensaje del riel no lleva una firma válida y reciente de un participante |
| [csrf-token-invalid](#csrf-token-invalid) | 403 | Token CSRF no válido | Falta el token CSRF o está equivocado |
| [access-denied](#access-denied) | 403 | Acceso denegado | El rechazo de último recurso de los filtros de seguridad, que hoy no responde ninguna regla de la API |
| [permission-denied](#permission-denied) | 403 | Permiso denegado | El rol de quien llama, o los alcances de un token de API, no conceden la acción |
| [person-required](#person-required) | 403 | Se requiere una persona | Solo una persona con sesión iniciada hace esto; un token de API no puede |
| [token-scope-not-held](#token-scope-not-held) | 403 | Alcance que no tienes | El creador de un token pide un permiso que su rol no concede |
| [own-proposal](#own-proposal) | 403 | Ajuste propuesto por ti | Quien propuso un ajuste, o creó el token que lo propuso, no lo aprueba ni lo rechaza |
| [not-the-proposer](#not-the-proposer) | 403 | No eres quien lo propuso | Solo quien propuso un ajuste lo retira |
| [current-password-incorrect](#current-password-incorrect) | 403 | Contraseña actual incorrecta | La contraseña actual que se dio para cambiarla está equivocada |
| [sample-account](#sample-account) | 403 | Cuenta de usuario de ejemplo | Una cuenta de usuario de ejemplo de la pila local conserva la contraseña de la demostración |
| [organization-not-found](#organization-not-found) | 404 | Organización no encontrada | Esa organización no está disponible para quien llama |
| [member-not-found](#member-not-found) | 404 | Miembro no encontrado | El usuario no es miembro de la organización |
| [invitation-not-found](#invitation-not-found) | 404 | Invitación no encontrada | No existe esa invitación abierta en la organización |
| [account-not-found](#account-not-found) | 404 | Cuenta no encontrada | No existe esa cuenta en la organización |
| [wallet-not-found](#wallet-not-found) | 404 | Billetera no encontrada | No existe esa billetera en la organización |
| [entry-not-found](#entry-not-found) | 404 | Asiento no encontrado | No existe ese asiento contable en la organización |
| [hold-not-found](#hold-not-found) | 404 | Reserva no encontrada | No existe esa reserva en la organización |
| [payment-not-found](#payment-not-found) | 404 | Pago no encontrado | No existe ese pago en la organización |
| [key-not-found](#key-not-found) | 404 | Llave no encontrada | No existe esa llave en la billetera |
| [withholding-rule-not-found](#withholding-rule-not-found) | 404 | Regla de retención no encontrada | No existe esa regla de retención en la organización |
| [refund-not-found](#refund-not-found) | 404 | Reembolso no encontrado | No existe ese reembolso del pago |
| [payout-not-found](#payout-not-found) | 404 | Dispersión no encontrada | No existe esa dispersión en la organización |
| [payout-destination-not-found](#payout-destination-not-found) | 404 | Cuenta de destino no encontrada | No existe esa cuenta bancaria entre las cuentas de destino de la billetera |
| [payout-batch-not-found](#payout-batch-not-found) | 404 | Lote no encontrado | No existe ese lote de dispersiones en la organización |
| [webhook-not-found](#webhook-not-found) | 404 | Webhook no encontrado | No existe ese destino del webhook en la organización |
| [webhook-delivery-not-found](#webhook-delivery-not-found) | 404 | Entrega no encontrada | El destino del webhook no tiene esa entrega |
| [rail-participant-not-found](#rail-participant-not-found) | 404 | Participante no encontrado | Simulador: no existe ese participante |
| [rail-key-not-resolved](#rail-key-not-resolved) | 404 | Llave no resuelta | Simulador: ninguna llave activa del directorio tiene ese tipo y ese valor |
| [rail-transfer-not-found](#rail-transfer-not-found) | 404 | Transferencia no encontrada | Simulador: no existe esa transferencia |
| [rail-fault-not-found](#rail-fault-not-found) | 404 | Falla simulada no encontrada | Simulador: no hay ninguna falla simulada de ese tipo |
| [bank-account-not-found](#bank-account-not-found) | 404 | Cuenta no encontrada | Simulador: el participante no tiene cuenta en el banco simulado |
| [bank-file-not-found](#bank-file-not-found) | 404 | Archivo no encontrado | Simulador: no existe ese archivo del banco simulado |
| [bank-batch-not-found](#bank-batch-not-found) | 404 | Lote no encontrado | Simulador: el banco simulado no recibió ese lote |
| [bank-fault-not-found](#bank-fault-not-found) | 404 | Falla simulada no encontrada | Simulador: el banco simulado no tiene ninguna falla simulada de ese tipo |
| [webhook-receiver-not-found](#webhook-receiver-not-found) | 404 | Receptor de webhooks no encontrado | Simulador: no hay ningún receptor de prueba de webhooks con ese nombre |
| [settlement-file-not-found](#settlement-file-not-found) | 404 | Archivo de liquidación no encontrado | No existe ese archivo de liquidación en la organización |
| [difference-not-found](#difference-not-found) | 404 | Diferencia no encontrada | No existe esa diferencia en la conciliación de la organización |
| [adjustment-not-found](#adjustment-not-found) | 404 | Ajuste no encontrado | No existe ese ajuste propuesto en la conciliación de la organización |
| [token-not-found](#token-not-found) | 404 | Token de API no encontrado | No existe ese token de API en la organización |
| [seal-not-found](#seal-not-found) | 404 | Sello no encontrado | No hay ningún sello con ese número en la organización |
| [rail-file-not-found](#rail-file-not-found) | 404 | Archivo de liquidación no encontrado | Simulador: no existe ese archivo de liquidación del riel simulado para el participante |
| [rail-mailbox-fault-not-found](#rail-mailbox-fault-not-found) | 404 | Falla simulada no encontrada | Simulador: el buzón del riel no tiene ninguna falla simulada de ese tipo |
| [email-already-registered](#email-already-registered) | 409 | Correo ya registrado | Existe un usuario con ese correo electrónico |
| [already-a-member](#already-a-member) | 409 | Ya es miembro | El usuario ya pertenece a la organización |
| [already-invited](#already-invited) | 409 | Ya tiene una invitación | La dirección tiene una invitación abierta a la organización |
| [last-owner](#last-owner) | 409 | Último propietario | El cambio dejaría a la organización sin propietario |
| [account-code-taken](#account-code-taken) | 409 | Código de cuenta en uso | Otra cuenta de la organización usa ese código |
| [parent-account-closed](#parent-account-closed) | 409 | Cuenta superior cerrada | La cuenta agrupadora superior está cerrada |
| [account-has-active-children](#account-has-active-children) | 409 | Cuenta con cuentas hijas activas | Una cuenta agrupadora se cierra solo después de cada cuenta que contiene |
| [system-account-locked](#system-account-locked) | 409 | Cuenta de sistema | Las cuentas de sistema no se renombran, ni se cierran ni se reabren |
| [wallet-account-locked](#wallet-account-locked) | 409 | Cuenta de billetera | Las cuentas de billetera solo cambian a través de su billetera |
| [wallet-already-exists](#wallet-already-exists) | 409 | La billetera ya existe | El titular ya tiene una billetera en esa moneda |
| [holder-kind-mismatch](#holder-kind-mismatch) | 409 | El tipo de titular no coincide | La referencia externa pertenece a un titular del otro tipo |
| [account-has-balance](#account-has-balance) | 409 | Cuenta con saldo | Una cuenta auxiliar o una billetera se cierra solo con saldo cero |
| [entry-already-reversed](#entry-already-reversed) | 409 | Asiento ya reversado | El asiento ya se reversó |
| [reversal-not-reversible](#reversal-not-reversible) | 409 | Las reversiones no se reversan | Una reversión nunca se reversa |
| [hold-not-active](#hold-not-active) | 409 | Reserva no activa | La reserva ya se capturó, se liberó o venció |
| [hold-expired](#hold-expired) | 409 | Reserva vencida | Llegó el vencimiento de la reserva: ya no se puede capturar |
| [holder-document-taken](#holder-document-taken) | 409 | Documento en uso | Otro titular de la organización tiene ese documento |
| [holder-document-already-set](#holder-document-already-set) | 409 | Documento ya registrado | El documento del titular ya se registró |
| [payment-not-returnable](#payment-not-returnable) | 409 | El pago no se puede devolver | Solo se devuelve un pago completado o un pago sin aplicar |
| [payment-already-returned](#payment-already-returned) | 409 | Pago ya devuelto | El pago ya se devolvió |
| [payment-return-in-progress](#payment-return-in-progress) | 409 | Devolución en curso | Una devolución del pago espera al riel |
| [payment-has-refunds](#payment-has-refunds) | 409 | Pago con reembolsos | Un pago con reembolsos pendientes o completados no se devuelve entero |
| [payment-not-refundable](#payment-not-refundable) | 409 | El pago no se puede reembolsar | Solo se reembolsa un pago completado, no devuelto y sin ninguna devolución pendiente |
| [refund-exceeds-payment](#refund-exceeds-payment) | 409 | El reembolso supera el pago | Los reembolsos del pago sumarían más que su monto |
| [payout-destination-already-exists](#payout-destination-already-exists) | 409 | La cuenta de destino ya existe | La cuenta bancaria ya es una cuenta de destino activa de la billetera |
| [payout-not-cancellable](#payout-not-cancellable) | 409 | La dispersión no se puede cancelar | Una dispersión se cancela solo antes de que un lote la tome |
| [key-already-registered](#key-already-registered) | 409 | Llave ya registrada | La llave está en uso en una billetera de la organización o en otra cuenta del directorio |
| [key-registration-in-progress](#key-registration-in-progress) | 409 | Registro en curso | Un registro de esa llave en la billetera sigue pendiente |
| [key-not-active](#key-not-active) | 409 | Llave no activa | Solo una llave activa se cancela o se muestra en un código QR, y una llave rechazada no se activa |
| [rail-message-rejected](#rail-message-rejected) | 409 | Mensaje rechazado | Un aviso de liquidación que el libro mayor rechaza |
| [hold-from-operation](#hold-from-operation) | 409 | La reserva la resuelve su operación | Una reserva que viene de una operación solo la resuelve esa operación o su vencimiento |
| [entry-from-operation](#entry-from-operation) | 409 | El asiento lo deshace su operación | Un asiento que registró una operación solo lo deshace esa operación |
| [webhook-not-active](#webhook-not-active) | 409 | Webhook no activo | El destino del webhook está pausado o desactivado para esta acción |
| [not-a-rail-participant](#not-a-rail-participant) | 409 | No es participante del riel | La organización todavía no es participante del riel: no tiene ningún archivo de liquidación |
| [difference-not-open](#difference-not-open) | 409 | Diferencia cerrada | Solo una diferencia abierta admite un ajuste propuesto |
| [adjustment-pending](#adjustment-pending) | 409 | Ajuste ya propuesto | La diferencia tiene un ajuste propuesto que espera su decisión |
| [adjustment-not-pending](#adjustment-not-pending) | 409 | Ajuste decidido | El ajuste propuesto ya se decidió o se canceló |
| [token-name-taken](#token-name-taken) | 409 | Nombre en uso | Otro token de API de la organización que no está revocado tiene ese nombre |
| [rail-end-to-end-id-reused](#rail-end-to-end-id-reused) | 409 | Identificador de extremo a extremo reutilizado | Simulador: un identificador de extremo a extremo usado otra vez con otro contenido |
| [rail-key-taken](#rail-key-taken) | 409 | Llave en uso | Simulador: la llave pertenece a otra cuenta del directorio |
| [bank-file-conflict](#bank-file-conflict) | 409 | Mensaje usado con otro contenido | Simulador: el banco simulado tiene un archivo con ese mensaje y otro contenido |
| [bank-deposit-reference-reused](#bank-deposit-reference-reused) | 409 | Referencia de consignación ya usada | Simulador: una referencia de consignación usada otra vez con otro monto |
| [request-too-large](#request-too-large) | 413 | Solicitud demasiado grande | El cuerpo es más grande de lo que puede llevar una solicitud |
| [currency-not-supported](#currency-not-supported) | 422 | Moneda no admitida | La moneda no es una de las monedas admitidas |
| [parent-account-not-found](#parent-account-not-found) | 422 | Cuenta superior no encontrada | La cuenta superior no existe en la organización |
| [parent-not-a-group](#parent-not-a-group) | 422 | La cuenta superior no es agrupadora | Solo las cuentas agrupadoras tienen cuentas hijas |
| [parent-reserved-for-wallets](#parent-reserved-for-wallets) | 422 | Cuenta superior solo para billeteras | Las cuentas agrupadoras de billeteras solo contienen cuentas de billetera |
| [idempotency-key-reused](#idempotency-key-reused) | 422 | Clave de idempotencia reutilizada | La clave se usó para otra solicitud |
| [too-few-lines](#too-few-lines) | 422 | Muy pocas líneas | Un asiento tiene al menos dos líneas |
| [too-many-lines](#too-many-lines) | 422 | Demasiadas líneas | Un asiento tiene como mucho 100 líneas |
| [entry-unbalanced](#entry-unbalanced) | 422 | El asiento no cuadra | Los débitos y los créditos difieren en una moneda |
| [unknown-account](#unknown-account) | 422 | Cuenta desconocida | Una línea, una reserva o un destino de una captura nombra una cuenta que no existe en la organización |
| [not-a-posting-account](#not-a-posting-account) | 422 | No es una cuenta auxiliar | Una línea nombra una cuenta agrupadora |
| [account-closed](#account-closed) | 422 | Cuenta cerrada | Una línea nombra una cuenta cerrada |
| [currency-mismatch](#currency-mismatch) | 422 | La moneda no coincide | Una línea o una reserva no está en la moneda de su cuenta |
| [amount-out-of-range](#amount-out-of-range) | 422 | Monto fuera de rango | Un monto o un total está fuera de los límites documentados |
| [insufficient-funds](#insufficient-funds) | 422 | Fondos insuficientes | Un asiento llevaría el saldo disponible de una cuenta por debajo de cero |
| [account-takes-no-holds](#account-takes-no-holds) | 422 | La cuenta no admite reservas | Las reservas van solo en cuentas auxiliares activas que no pueden quedar en negativo |
| [insufficient-available-funds](#insufficient-available-funds) | 422 | Fondos disponibles insuficientes | La reserva pide más de lo que la cuenta tiene disponible |
| [capture-exceeds-hold](#capture-exceeds-hold) | 422 | La captura supera la reserva | Una captura toma toda una reserva o menos |
| [capture-destinations-mismatch](#capture-destinations-mismatch) | 422 | Los destinos no suman lo capturado | Los destinos no suman el monto capturado |
| [hold-expiry-out-of-range](#hold-expiry-out-of-range) | 422 | Vencimiento fuera de rango | Una reserva dura de 1 minuto a 30 días |
| [document-invalid](#document-invalid) | 422 | Documento no válido | Un número de documento no tiene la forma de su tipo, o el dígito de verificación de un NIT está equivocado |
| [payment-amount-out-of-range](#payment-amount-out-of-range) | 422 | Monto fuera de rango | El monto de un código QR va de 1 unidad menor a COP 12.110.000, de forma predeterminada |
| [wallet-takes-no-keys](#wallet-takes-no-keys) | 422 | La billetera no admite llaves | Solo las billeteras activas en COP admiten llaves |
| [key-type-not-allowed](#key-type-not-allowed) | 422 | Tipo de llave no permitido | El tipo de llave no sirve para la billetera |
| [key-value-invalid](#key-value-invalid) | 422 | Valor de llave no válido | El valor de una llave de celular o de correo electrónico no es válido |
| [withholding-agent-required](#withholding-agent-required) | 422 | Se requieren los datos del agente de retención | Una regla se activa, y un resumen se genera, solo con los datos del agente de retención |
| [withholding-rates-exceed-total](#withholding-rates-exceed-total) | 422 | Las retenciones superan el total | Los porcentajes de las reglas de retención activas sumarían más de 100 % |
| [too-many-withholding-rules](#too-many-withholding-rules) | 422 | Demasiadas reglas de retención | Como mucho diez reglas de retención están activas a la vez |
| [release-delay-out-of-range](#release-delay-out-of-range) | 422 | Plazo de liberación fuera de rango | Un plazo de liberación es 0 o va de 1 minuto a 30 días |
| [wallet-not-a-merchant](#wallet-not-a-merchant) | 422 | No es la billetera de un comercio | Las excepciones, los plazos de liberación, los resúmenes de retenciones y las liquidaciones del comercio son para billeteras de comercios |
| [merchant-document-required](#merchant-document-required) | 422 | Se requiere el documento del comercio | Un resumen de retenciones necesita el documento de identidad del comercio |
| [wallet-takes-no-payouts](#wallet-takes-no-payouts) | 422 | La billetera no admite dispersiones | Solo las billeteras activas en COP agregan cuentas de destino y solicitan dispersiones |
| [payout-destination-document-required](#payout-destination-document-required) | 422 | Se requiere el documento del titular | Una cuenta de destino necesita el documento de identidad del titular |
| [payout-destination-inactive](#payout-destination-inactive) | 422 | Cuenta de destino desactivada | La cuenta de destino se desactivó |
| [payout-amount-out-of-range](#payout-amount-out-of-range) | 422 | Monto fuera de rango | Una dispersión va de COP 1.000 a COP 50.000.000 |
| [webhook-url-invalid](#webhook-url-invalid) | 422 | URL de webhook no válida | Un destino del webhook es una URL absoluta http o https |
| [webhook-url-not-allowed](#webhook-url-not-allowed) | 422 | URL de webhook no permitida | El host de un destino del webhook se resuelve, y solo a direcciones públicas |
| [webhook-event-type-not-offered](#webhook-event-type-not-offered) | 422 | Tipo de evento no ofrecido | Los webhooks reciben solo los eventos de los pagos, las devoluciones, los reembolsos, las dispersiones y la conciliación |
| [token-scope-people-only](#token-scope-people-only) | 422 | Alcance solo para personas | Un token pide un permiso que solo una persona puede tener |
| [token-expiry-out-of-range](#token-expiry-out-of-range) | 422 | Vencimiento fuera de rango | Un token vence de 1 minuto a 366 días a partir de ahora, o nunca |
| [report-period-too-long](#report-period-too-long) | 422 | Periodo demasiado largo | Un reporte cubre como mucho el periodo más largo |
| [report-too-many-rows](#report-too-many-rows) | 422 | Demasiadas filas | Un reporte llevaría más filas de las que lleva una respuesta |
| [rail-qr-code-invalid](#rail-qr-code-invalid) | 422 | Código QR no válido | Simulador: el contenido no es un código QR del riel simulado que se pueda pagar |
| [too-many-requests](#too-many-requests) | 429 | Demasiadas solicitudes | Demasiadas solicitudes, inicios de sesión fallidos o creaciones de cuentas de usuario en poco tiempo; la respuesta dice cuánto esperar |
| [internal-error](#internal-error) | 500 | Error interno | Una falla inesperada, registrada en el servidor |
| [rail-unavailable](#rail-unavailable) | 503 | Riel no disponible | El riel no respondió; el libro mayor resuelve con él, por sí mismo, una operación pendiente |
| [bank-unavailable](#bank-unavailable) | 503 | Banco no disponible | El banco no dio una respuesta utilizable; no se agregó ninguna cuenta de destino |
<!-- /list -->

### invalid-request

El cuerpo se leyó, pero algunos campos no cumplen sus restricciones. El miembro `errors` lista cada uno: `pointer` (un
JSON Pointer al campo), `code` (la restricción, como `NotBlank`, `Email` o `Size`) y `detail`. Las reglas que involucran
más de un campo usan códigos propios: `ParentPrefix` (el código de una cuenta debe ser el código de su cuenta superior,
un punto y de 1 a 12 letras o dígitos), `NotNull` en `currency` (una cuenta auxiliar necesita una) y `Null` en
`currency` o `balanceConstraint` (una cuenta agrupadora no tiene ninguno de los dos). Los destinos de una captura agregan
`NotHeldAccount` (el dinero capturado va a una cuenta distinta de la de la reserva) y `Unique` (la cuenta de cada destino
aparece una sola vez). Las tarifas agregan `NotNull` en `rate` y `fixedAmount` (una comisión activa tiene los dos) y en
`delaySeconds` (un plazo de liberación activo tiene uno), `NotAboveMaximum` en `minimumAmount` (el mínimo de una comisión
por encima de su máximo) y `AssertTrue` en `enabled` (un plazo de liberación desactivado para toda la organización). Un
alcance de un token que no es ningún permiso del producto se rechaza con `Known` en su puntero. La API propia de los
simuladores tiene códigos propios: `Enrollment` (una inscripción que no puede aceptar, o una referencia inscrita con otra
clave), `Deposit`, `Faults` y `Request` (un cuerpo que no puede aceptar) y `Fault` (un modo de una falla simulada que no
es `off`, `next` ni `on`). Cualquier texto que lleve el carácter U+0000, que la base de datos no puede guardar, se
rechaza con el código `Characters` en su puntero, antes de que se ejecute nada.

### malformed-request

El cuerpo está vacío, no es JSON o tiene un valor del tipo equivocado (un rol desconocido, por ejemplo).

### invalid-parameter

Un parámetro de consulta o de ruta falta, tiene el tipo equivocado (un identificador que no es un UUID), está fuera de
rango (un `limit` mayor que 200) o no es uno de sus códigos documentados. El miembro `parameter` lo nombra. Un cursor de
una lista que la API no devolvió se rechaza de la misma forma, y también un parámetro de consulta cuyo nombre o valor
lleva el carácter U+0000. Cada lista y cada reporte que recibe un periodo rechaza uno cuyo `from` no es anterior a su
`to`, con este problema en `to`.

### idempotency-key-required

Doce operaciones exigen el encabezado `Idempotency-Key`: registrar un asiento y reversar uno, crear una reserva y
capturar una, reembolsar un pago y devolver uno, solicitar una dispersión, registrar una llave, y proponer, aprobar,
rechazar y retirar un ajuste. La clave la elige el programa cliente, nueva para cada operación y la misma en cada
reintento de esa operación; [la referencia de la API](reference/README.md) dice, operación por operación, si la clave es
obligatoria, opcional o no se lee. No se ejecutó nada. Liberar una reserva es idempotente por naturaleza y no recibe
ninguna.

### idempotency-key-invalid

Una clave tiene de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones, como un UUID. Se puede enviar
tal cual o como una cadena de Structured Field (`Idempotency-Key: "8e03978e-40d5-43e8-bc93-6894a57f9324"`).

### password-too-long

Una contraseña tiene como mucho 128 caracteres, contados como puntos de código Unicode, salvo que el servidor esté
configurado de otra forma; el miembro `maxLength` da el límite. Una contraseña de más de 1.024 caracteres se rechaza
como `invalid-request` antes de esta comprobación. `GET /api/v1/auth/settings` da los límites de una contraseña, para
que un formulario pueda decirlos antes de que se envíe.

### password-too-short

Una contraseña tiene al menos 15 caracteres, contados como puntos de código Unicode, salvo que el servidor esté
configurado de otra forma; el miembro `minLength` da el límite. Cualquier carácter cuenta: no hay ninguna regla de
mayúsculas, dígitos o símbolos, y una frase de unas pocas palabras es una buena contraseña.

### password-too-common

La contraseña es una de las contraseñas que la gente más usa (la lista viene con el producto), una repetición de un
fragmento de hasta cuatro caracteres o de una contraseña común, o, sin distinguir mayúsculas de minúsculas y sin los
espacios a su alrededor, el propio correo electrónico de la persona, su parte antes de la @, su nombre o el nombre del
producto (`payments-ledger` o `paymentsledger`). Elige otra.

### organization-required

El endpoint actúa sobre una organización, y una solicitud con una sesión no dijo cuál: envía su identificador en el
encabezado `Organization-Id`. Un token de API actúa sobre su propia organización y puede omitir el encabezado.

### authentication-required

No hay sesión (o venció o se revocó) ni token de API. Vuelve a iniciar sesión, o envía un token de API en el encabezado
`Authorization`. Esta respuesta, `invalid-credentials` y `token-invalid` llevan
`WWW-Authenticate: Bearer realm="payments-ledger"`. Las
operaciones del worker, que no son parte de la API, responden el mismo tipo cuando falta su token de operaciones, con
`realm="payments-ledger-worker"`.

### invalid-credentials

El correo electrónico o la contraseña están equivocados. La respuesta no dice cuál, y es la misma tanto si alguien se
registró con esa dirección como si no.

### csrf-token-invalid

Cada escritura que no lleva un token de API, incluidos el inicio de sesión y la creación de la cuenta de usuario, debe
repetir la cookie CSRF en el encabezado `X-XSRF-TOKEN`, y solo allí: un token enviado como parámetro de la cadena de
consulta o de un formulario no se lee. A una solicitud con un token de API no se le pide uno. La cookie es `XSRF-TOKEN`
en HTTP plano y `__Host-XSRF-TOKEN` cuando las cookies son Secure. Llama a `GET /api/v1/auth/csrf` para obtenerla. El
token sigue igual hasta el siguiente inicio de sesión o la siguiente creación de una cuenta de usuario, que ponen uno
nuevo, o el cierre de sesión, que lo borra; una sesión que vence lo deja como está.

### access-denied

Un rechazo de los filtros de seguridad que ningún otro tipo explica, que se conserva como su último recurso. Hoy
ninguna regla de la API lo responde: un rol o un alcance que no concede una acción es `permission-denied`, una escritura
sin su token CSRF es `csrf-token-invalid`, y una solicitud sin credencial es `authentication-required`.

### permission-denied

Quien llama pertenece a la organización, pero su rol no concede la acción; o a un token de API le falta el alcance, el
rol de su creador ya no lo concede o solo una persona puede tenerlo. El `detail` dice cuál, y el miembro `permission`
nombra el permiso que falta.

### current-password-incorrect

`PUT /api/v1/me/password` recibió una contraseña actual que no es la de la cuenta de usuario, y nada cambió. La sesión
sigue. Cada una cuenta como un inicio de sesión fallido de la cuenta de usuario y de la dirección, así que, pasadas unas
pocas, el siguiente intento espera (`too-many-requests`), sea un inicio de sesión u otro cambio.

### sample-account

Las cuentas de usuario de ejemplo de la demostración, que solo existen en una pila local, conservan la contraseña que
publica la demostración: los datos de la demostración y sus ensayos inician sesión con ella. Una cuenta de usuario
propia puede cambiar su contraseña.

### organization-not-found

La organización no existe, o quien llama no es miembro: los dos casos se ven igual, para que nadie sepa de
organizaciones a las que no pertenece.

### member-not-found

El usuario no es miembro de la organización activa.

### invitation-not-found

La organización activa no tiene ninguna invitación abierta con ese identificador: nunca existió, es de otra
organización, o ya se aceptó o se canceló.

### account-not-found

No existe ninguna cuenta con ese identificador en la organización activa.

### wallet-not-found

No existe ninguna billetera con ese identificador en la organización activa.

### entry-not-found

No existe ningún asiento contable con ese identificador en la organización activa.

### hold-not-found

No existe ninguna reserva con ese identificador en la organización activa.

### email-already-registered

Ya existe un usuario con ese correo electrónico. Crear una cuenta de usuario es la única operación que lo dice, ya que
ningún correo confirma una dirección; las creaciones de cuentas de usuario se cuentan por dirección del programa cliente
(consulta [too-many-requests](#too-many-requests)).

### already-a-member

La dirección ya es la de un miembro de la organización activa: no hay nadie a quien invitar.

### already-invited

La organización activa ya tiene una invitación abierta para esa dirección. Cancélala para invitar a la dirección con
otro rol.

### last-owner

Una organización siempre conserva al menos un propietario: al último propietario no se le puede bajar de rol ni
quitar.

### account-code-taken

Los códigos son únicos dentro de una organización, y otra cuenta ya usa ese.

### parent-account-closed

Las cuentas se crean y se reabren solo dentro de una cuenta agrupadora activa. Primero reabre la cuenta superior.

### account-has-active-children

Una cuenta agrupadora se cierra solo cuando cada cuenta que contiene está cerrada.

### system-account-locked

Las cuentas de sistema pertenecen al plan de cuentas inicial, y otras partes del libro mayor las encuentran por su
función de sistema: nunca se renombran, ni se cierran ni se reabren por la API.

### wallet-account-locked

La cuenta pertenece a una billetera y solo cambia a través de ella, con `/api/v1/wallets/{id}`. El miembro `walletId`
nombra la billetera.

### wallet-already-exists

Un titular tiene como mucho una billetera por moneda, y la solicitud pidió esa otra vez: el mismo titular (encontrado
por su referencia externa) y la misma moneda. No se creó nada; el miembro `walletId` nombra la billetera que ya existe.

### holder-kind-mismatch

La referencia externa pertenece a un titular del otro tipo (un cliente cuando se pidió un comercio, o al revés). El
miembro `holderKind` dice de qué tipo es.

### account-has-balance

Cerrar una cuenta auxiliar o una billetera que tiene dinero lo ocultaría. Traslada el saldo a otra cuenta con un
asiento y luego ciérrala. Los miembros `accountId`, `currency` y `balance` (en unidades menores, del lado de la
naturaleza de la cuenta) describen lo que tiene.

### entry-already-reversed

Un asiento se reversa una sola vez, con un solo asiento que lo refleja. El miembro `reversalId` nombra esa reversión
(es null cuando dos reversiones del mismo asiento llegaron en el mismo momento).

### reversal-not-reversible

Una reversión deshace un error; reversarla ocultaría los dos. En su lugar, registra un asiento nuevo.

### hold-not-active

Una reserva se resuelve una sola vez: se captura, se libera o vence, y después nunca cambia. La captura pedida se
rechazó porque la reserva ya está resuelta, o la liberación, porque se capturó o venció (una reserva liberada
simplemente se responde tal como está). Los miembros `holdId` y `holdStatus` nombran la reserva y dicen cómo se
resolvió: `captured`, `released` o `expired`.

### hold-from-operation

La reserva viene de una operación: el plazo de liberación de un pago (tipo de origen `incoming_payment`), una
devolución (`payment_return`) o un reembolso (`payment_refund`). Solo el módulo que la creó la captura o la libera, para
que el libro mayor y el riel nunca discrepen sobre lo que está apartado; a su vencimiento, el worker de todos modos la da
por vencida, y su monto vuelve a estar disponible. Capturarla o liberarla a mano se rechaza. Los miembros `holdId`,
`originType` y `originId` nombran la reserva y la operación.

### entry-from-operation

El asiento lo registró una operación: un pago entrante (`incoming_payment`), una devolución (`payment_return`), un paso
de una dispersión (`payout`), un ajuste de la conciliación aprobado (`reconciliation_resolution`), o la captura de una
reserva que viene de una operación, la de una devolución o la de un reembolso. Reversarlo a mano movería dinero sin
avisarle al riel ni al banco; solo su propio módulo lo deshace (un pago se deshace con su devolución; una dispersión, con
las respuestas del banco). Los asientos manuales, y las capturas de reservas creadas a mano, se reversan por la API. El
miembro `entryId` nombra el asiento, y `originType` y `originId`, la operación (para una captura, la operación de la que
viene su reserva).

### hold-expired

Llegó el vencimiento de la reserva, así que ya no se puede capturar, la haya marcado o no el worker como vencida: lo
que reserva vuelve a estar disponible cuando el worker la marca como vencida, algo que el worker revisa cada 5 segundos
salvo que se configure de otra forma. Los miembros `holdId` y `expiresAt` nombran la reserva y su vencimiento.

### request-too-large

El cuerpo es más grande de lo que puede llevar una solicitud: 1 MiB en la API, 32 MiB en el simulador. Un cuerpo que
declara su longitud se rechaza antes de leerse, y uno que se envía sin ella se corta donde pasa el límite. El miembro
`maxBytes` da el límite. Un cuerpo JSON además anida como mucho 32 niveles, y cada lista que recibe una solicitud tiene
un máximo propio; un cuerpo que pasa esos límites es un `malformed-request` o un `invalid-request`.

### currency-not-supported

La moneda no es una de las que lista `GET /api/v1/currencies`.

### parent-account-not-found

El `parentId` de la cuenta nueva no existe en la organización activa.

### parent-not-a-group

Solo las cuentas agrupadoras tienen cuentas hijas; la cuenta superior es una cuenta auxiliar.

### parent-reserved-for-wallets

Las cuentas agrupadoras de las billeteras de clientes y de comercios solo contienen las cuentas de billetera que crean
las billeteras. En su lugar, crea una billetera con `POST /api/v1/wallets`.

### idempotency-key-reused

La clave ya se usó, en las últimas 24 horas y en la misma organización (o, para crear una, por la misma persona), en
una solicitud en la que quien llama, la operación o el cuerpo eran otros (comparados por una huella del JSON canónico).
No se ejecutó nada. A una solicitud que solo reintenta la primera, con la misma clave y el mismo cuerpo, se le responde
en cambio con la primera respuesta, marcada con el encabezado `Idempotent-Replayed: true`.

### too-few-lines

Un asiento contable tiene al menos dos líneas. El miembro `minimum` dice cuántas.

### too-many-lines

Un asiento contable tiene como mucho 100 líneas. El miembro `maximum` dice cuántas.

### entry-unbalanced

En cada moneda de un asiento, las líneas de débito suman lo mismo que las de crédito. El miembro `currency` nombra la
moneda que no cuadra; `debits`, `credits` y `difference` (débitos menos créditos) están en su unidad menor.

### unknown-account

Una línea, una reserva o un destino de una captura nombra una cuenta que no existe en la organización activa. El
miembro `pointer` apunta a ese `accountId`, y `accountId` lo repite.

### not-a-posting-account

Solo las cuentas auxiliares reciben asientos; las cuentas agrupadoras reúnen otras cuentas y no tienen ninguno propio.
Los miembros `pointer` y `accountId` nombran la línea y la cuenta.

### account-closed

La cuenta está cerrada y no recibe ningún asiento hasta que se reabra. Los miembros `pointer` y `accountId` nombran la
línea y la cuenta.

### currency-mismatch

Cada línea y cada reserva están en la moneda de su cuenta, y también cada destino de una captura. El miembro `pointer`
apunta al `currency` de la línea o de la reserva, o al `accountId` del destino; `accountId` nombra la cuenta, y
`accountCurrency`, la moneda que tiene.

### amount-out-of-range

Los montos son enteros JSON de la unidad menor de la moneda (centavos para COP): de 1 a 999.999.999.999.999 por línea,
y el total de un asiento en cada moneda, dentro del mismo límite. Un número decimal donde se espera un entero es un
`malformed-request`. Los miembros `pointer`, `minimum` y `maximum` ubican el monto y los límites. Las reservas, las
capturas y sus destinos obedecen los mismos límites y responden el mismo tipo. También lo responde un asiento que
llevaría el total de débitos o de créditos de una cuenta más allá de 9.007.199.254.740.991, el entero más grande que un
número JSON lleva con exactitud; entonces el problema no tiene `pointer` ni `minimum`: `accountId` nombra la cuenta y
`maximum` es 9.007.199.254.740.991. Eso se cumple en cada cuenta, incluidas las que pueden quedar en negativo, y una
cuenta cuyos movimientos pendientes no se pudieron incorporar dentro de ese límite no recibe más asientos (ADR 132).

### insufficient-funds

La cuenta no puede quedar en negativo (las billeteras, por ejemplo), y el asiento llevaría su saldo disponible por
debajo de cero: su saldo menos lo que apartan sus reservas. Un asiento no puede gastar dinero reservado hasta que su
reserva se capture, se libere o venza. La base de datos lo rechazó y no se registró nada. Los miembros `accountId` y
`currency` nombran la cuenta y la moneda. Una dispersión lo responde cuando la billetera no tiene disponible su monto: el
dinero apartado por el plazo de liberación o por cualquier otra reserva no sale.

### account-takes-no-holds

Las reservas se crean solo en cuentas auxiliares que no pueden quedar en negativo (las billeteras, por ejemplo) y que
están activas. El miembro `reason` dice por qué esta no admite ninguna: `group` (las cuentas agrupadoras no tienen
dinero propio), `closed` (primero reábrela) o `no_balance_constraint` (la cuenta puede quedar en negativo, así que no se
podría apartar nada en ella). Los miembros `pointer` y `accountId` nombran el campo y la cuenta. Una cuenta que no
existe responde `unknown-account`, y una en otra moneda, `currency-mismatch`.

### insufficient-available-funds

La reserva pide más de lo que la cuenta tiene disponible: su saldo menos lo que sus otras reservas ya apartan. La base
de datos la rechazó y no se reservó nada. Los miembros `accountId`, `currency` y `amount` (en unidades menores) nombran
la cuenta y lo que se pidió. Una devolución y un reembolso lo responden cuando la billetera no tiene disponible lo que
devuelven, sin enviar nada al riel.

### capture-exceeds-hold

Una captura toma toda una reserva o menos, nunca más. El miembro `pointer` es `#/amount`; `amount` es lo que pidió la
captura, y `held`, lo que aparta la reserva, los dos en unidades menores.

### capture-destinations-mismatch

Los destinos de una captura reciben exactamente lo que ella toma de la cuenta de la reserva. El miembro `pointer` es
`#/destinations`; `captured` y `destinations` son los dos totales en unidades menores, y `difference` es los destinos
menos lo capturado.

### hold-expiry-out-of-range

`expiresIn` es un número de segundos de 60 (1 minuto) a 2.592.000 (30 días); sin él, una reserva dura 604.800 segundos
(7 días). El miembro `pointer` es `#/expiresIn`, y `minimum` y `maximum` repiten los límites.

### document-invalid

El número del documento de un titular debe tener la forma de su tipo: una CC o una CE tiene de 3 a 10 dígitos sin un
cero a la izquierda; un NIT tiene de 5 a 15 dígitos seguidos de su dígito de verificación (con o sin un guion antes), que
debe ser el que el algoritmo del dígito de verificación del NIT da para ese número; un PP tiene de 5 a 20 letras y
dígitos. Los puntos y los espacios se quitan. El miembro `reason` es `format` o `check_digit`; `documentType` nombra el
tipo, y `pointer` dice dónde llevaba la solicitud el número: `#/number` para el documento de un titular,
`#/holder/document/number` cuando una billetera se crea con él (`POST /api/v1/wallets`), y `#/nit` para los datos del
agente de retención (`POST /api/v1/pricing/agent`).

### holder-document-taken

Un tipo y un número pertenecen como mucho a un titular de una organización, y otro titular ya los tiene.

### holder-document-already-set

El documento de un titular se registra una sola vez y después no cambia. Registrar otra vez el mismo documento responde
la billetera tal como está; este es distinto. El miembro `documentType` nombra el tipo que tiene el titular.

### payment-not-found

No existe ningún pago entrante con ese identificador en esta organización.

### payment-not-returnable

Solo se devuelve un pago completado (su dinero está en la billetera) o uno sin aplicar (su dinero espera en la cuenta
2600). Los miembros `paymentId` y `paymentStatus` nombran el pago y dicen en qué estado está.

### payment-already-returned

Un pago se devuelve una sola vez, entero, y este ya se devolvió. El miembro `paymentId` lo nombra.

### payment-return-in-progress

Una devolución de este pago se envió y espera la respuesta del riel; mientras tanto, su dinero sigue apartado. El
miembro `returnId` nombra la devolución, y `paymentId`, el pago. Vuelve a pedir el pago en un momento.

### payment-amount-out-of-range

El `amount` de un código QR va de 1 unidad menor a COP 12.110.000 (1.211.000.000 unidades menores), salvo que el
servidor esté configurado con otro máximo. Los miembros `minimum` y `maximum` repiten los límites en unidades menores, y
`parameter` es `amount`, el parámetro de la consulta que lo llevaba. Una transferencia que el riel entrega por encima del máximo no se rechaza con este tipo: el
libro mayor se la rechaza al riel con el motivo AM02.

### withholding-rule-not-found

No existe ninguna regla de retención con ese identificador en esta organización.

### withholding-agent-required

Una regla de retención se activa, y el resumen de retenciones de un comercio se genera, solo cuando la organización ya
registró sus datos como agente de retención (razón social, NIT con su dígito de verificación, dirección y ciudad) con
`POST /api/v1/pricing/agent`.

### withholding-rates-exceed-total

Los porcentajes de las reglas de retención activas, cada uno según su versión vigente, sumarían más de 100 % (100.000
milésimas de punto porcentual). El miembro `total` da lo que sumarían los porcentajes, y `maximum`, el límite, los dos
en milésimas de punto porcentual, y `pointer` es `#/rate`.

### too-many-withholding-rules

Como mucho diez reglas de retención están activas a la vez, para que el asiento de un pago, con un par de líneas por
cargo, quede muy por debajo de las 100 líneas que puede tener un asiento. Primero desactiva otra regla. El miembro
`maximum` repite el límite, y `pointer` es `#/enabled`.

### release-delay-out-of-range

Un plazo de liberación es de 0 segundos (el dinero está disponible en cuanto se acredita el pago) o va de 60 segundos
(1 minuto) a 2.592.000 segundos (30 días), la vida más corta y la más larga de una reserva. Los miembros `minimum` y
`maximum` repiten el rango en segundos, y `pointer` es `#/delaySeconds`.

### wallet-not-a-merchant

Solo los comercios pagan comisiones, tienen un plazo de liberación para su dinero, reciben resúmenes de retenciones y
tienen un reporte de liquidación del comercio: las excepciones a la comisión o al plazo de liberación de la
organización, y los resúmenes, se piden para la billetera de un comercio. El miembro `walletId` nombra la billetera.

### merchant-document-required

Un resumen de retenciones nombra al comercio por su documento de identidad, y el titular de la billetera todavía no
tiene ninguno. Regístralo con `PUT /api/v1/wallets/{walletId}/holder/document`. El miembro `walletId` nombra la
billetera.

### key-not-found

No existe ninguna llave con ese identificador en la billetera.

### wallet-takes-no-keys

Las llaves van solo en billeteras activas en COP, la única moneda del riel de pagos inmediatos simulado. El miembro
`walletId` nombra la billetera, y `reason` es `closed` o `currency` (`currency` cuando aplican los dos).

### key-type-not-allowed

Una llave `document` toma el número del documento del titular, así que primero el titular necesita un documento
(`reason`: `no_document`); un `merchant_code` es solo de los comercios (`reason`: `not_a_merchant`). El miembro
`keyType` nombra el tipo de llave, y `pointer` es `#/type`.

### key-value-invalid

Una llave `mobile` es un número de celular colombiano, 10 dígitos que empiezan por 3 (los espacios, los paréntesis, los
guiones y un +57 al comienzo se quitan); una llave `email` es una dirección con una @ y un punto después de ella, de
como mucho 64 caracteres una vez quitados los espacios a su alrededor, que se guarda en minúsculas. El miembro `keyType`
nombra el tipo de llave, y `pointer` es `#/value`. El libro mayor escribe por sí mismo el valor de los otros tipos, y
una solicitud que da uno es `invalid-request`.

### key-already-registered

La llave ya está en uso: en una billetera de esta organización, incluida esta cuando la llave está activa o se está
cancelando en ella (entonces `walletId` nombra esa billetera), o en otra cuenta del directorio del riel (entonces no hay
`walletId`). El miembro `keyType` nombra el tipo de llave. Una llave pertenece a una sola cuenta a la vez. Un registro
enviado de nuevo con la misma Idempotency-Key que encuentra la llave que su primer envío activó en esta billetera recibe
esa llave como respuesta.

### key-registration-in-progress

Un registro de esa llave en esta billetera está pendiente y espera al riel: el de otra solicitud, o el de esta misma
solicitud cuando se envía otra vez con la misma Idempotency-Key más de 60 segundos después de la primera vez. El miembro
`keyId` nombra la llave. Vuelve a intentarlo en uno o dos minutos: de forma predeterminada, el libro mayor resuelve un
registro que el riel no terminó cuando ya tiene dos minutos.

### key-not-active

Solo una llave activa se cancela o se muestra en un código QR. Un código QR se rechaza para una llave que está
pendiente, en cancelación, cancelada o rechazada, y una cancelación, para una que está pendiente o rechazada; cancelar
una llave cancelada la responde tal como está. Un registro lo recibe cuando su llave se rechazó antes de que la
solicitud pudiera activarla, por otra solicitud con la misma Idempotency-Key o por el worker del libro mayor. El
miembro `keyId` nombra la llave, y `keyStatus` dice en qué estado está.

### rail-unavailable

El riel de pagos inmediatos no respondió a tiempo. Nada quedó a medias: una llave que el riel pudo haber registrado se
saca de su directorio, y el libro mayor pregunta por una operación que el riel pudo haber liquidado y la completa por sí
mismo. Vuelve a intentarlo en un momento. Leer ahora el buzón (`POST /api/v1/reconciliation/mailbox/read`) también lo
responde cuando el riel no responde; el worker vuelve a leer cada buzón por sí mismo. Listar los bancos, agregar una
cuenta de destino y cortar un lote de dispersiones lo responden cuando falla la inscripción de la organización en el
riel simulado: entonces nada se resuelve después, y la solicitud se envía otra vez.

### rail-signature-invalid

En los endpoints del riel (`/rail/v1`, en el libro mayor y en el simulador) y en los del banco simulado (`/bank/v1`): el
mensaje no lleva una firma válida de un participante, su firma se hizo a más de 30 segundos del reloj de quien lo
recibe, o está firmado a nombre de un participante que quien lo recibe no conoce. Allí la sesión del panel no cuenta
para nada. La respuesta lleva `WWW-Authenticate: Rail-Signature realm="rail"`. Consulta en el ADR 42 los encabezados y
lo que firman.

### rail-message-invalid

En los endpoints del riel: el cuerpo no es el mensaje que se espera allí (un pacs.008, pacs.002, pacs.004 o pacs.028
con la estructura que usa el riel simulado, o un registro de llave en JSON), o va dirigido a otro participante. También
se rechaza un aviso de liquidación al libro mayor cuyo TxSts no es ACSC ni RJCT. En los endpoints del banco simulado:
una solicitud JSON de la bandeja de salida o del estado de un lote que no se puede leer.

### rail-message-rejected

En los endpoints del riel del libro mayor: un aviso de liquidación que el libro mayor no aplica. El miembro `reason`
dice por qué: `unknown_payment` (ningún pago tiene esa transacción), `not_accepted` (el pago se rechazó o nunca se
aceptó) o `contradicts_outcome` (dice lo contrario de cómo ya terminó el pago). Esos avisos se cuentan.

### rail-participant-not-found

La API propia del riel simulado: ningún participante tiene ese identificador.

### rail-key-not-resolved

La API propia del riel simulado: ninguna llave activa del directorio tiene ese tipo y ese valor. Las llaves canceladas
nunca se resuelven.

### rail-transfer-not-found

La API propia del riel simulado: ninguna transferencia tiene ese identificador.

### rail-qr-code-invalid

La API propia del riel simulado: el contenido no se puede pagar. El miembro `reason` es `format` (no se divide en
objetos de datos), `crc` (su CRC-16 no coincide), `not_simulated_rail` (ninguna plantilla de cuenta del comercio con el
identificador del simulador), `amount` (un código dinámico sin un monto válido) o `amount_mismatch` (un pago de un
código dinámico con otro monto).

### rail-end-to-end-id-reused

La API propia del riel simulado: el participante externo ya envió una orden con ese identificador de extremo a extremo
y otro contenido (AM05, Duplication). El mismo identificador con el mismo contenido responde la misma transferencia.

### rail-fault-not-found

La API propia del riel simulado: las fallas simuladas son `reject`, `slow_delivery`, `slow_confirmation`, `duplicate`,
`drop_response` y `drop_confirmation`.

### rail-key-taken

En el endpoint del directorio del simulador: la llave pertenece a otra cuenta del directorio.

### refund-not-found

Ningún reembolso con ese identificador pertenece al pago.

### payment-not-refundable

Solo se reembolsa un pago completado: su dinero llegó a una billetera, no se devolvió entero y ninguna devolución
entera de él espera al riel. El miembro `reason` es `returned`, `return_in_progress` o `not_completed` (el dinero de un
pago sin aplicar espera en la 2600 y vuelve con una devolución); `paymentId` nombra el pago.

### refund-exceeds-payment

Lo que suman los reembolsos pendientes y completados de un pago nunca supera su monto, y este reembolso los llevaría
más allá. El miembro `refundable` dice cuánto queda por reembolsar, en unidades menores; `paymentId` nombra el pago, y
`pointer` es `#/amount`.

### payment-has-refunds

Un pago se reembolsa por partes o se devuelve entero: este tiene reembolsos pendientes o completados, así que no se
devuelve. El miembro `paymentId` lo nombra.

### payout-not-found

No existe ninguna dispersión con ese identificador en esta organización.

### payout-destination-not-found

Ninguna cuenta bancaria con ese identificador es una cuenta de destino de la billetera: no existe, o pertenece a otra
billetera.

### payout-batch-not-found

No existe ningún lote de dispersiones con ese identificador en esta organización.

### wallet-takes-no-payouts

Las cuentas de destino se agregan, y las dispersiones se solicitan, solo para billeteras activas en COP. El miembro
`reason` es `closed` o `currency`; `walletId` nombra la billetera.

### payout-destination-document-required

Una cuenta de destino copia el nombre y el documento de identidad del titular de la billetera, y el titular todavía no
tiene documento. Regístralo con `PUT /api/v1/wallets/{walletId}/holder/document`. El miembro `walletId` nombra la
billetera.

### payout-destination-inactive

La cuenta de destino se desactivó y ya no recibe dispersiones. El miembro `destinationId` la nombra, y `pointer` es
`#/destinationId`.

### payout-destination-already-exists

Esa cuenta bancaria (el mismo banco y el mismo número) ya es una cuenta de destino activa de la billetera. El miembro
`destinationId` la nombra.

### payout-amount-out-of-range

Una dispersión va de COP 1.000 a COP 50.000.000 (de 100.000 a 5.000.000.000 unidades menores), reglas de este producto
fijadas por parámetros. Los miembros `minimum` y `maximum` repiten los límites en unidades menores, y `pointer` es
`#/amount`.

### payout-not-cancellable

Una dispersión se cancela solo mientras ningún lote la haya tomado. El miembro `payoutStatus` dice en qué estado está;
`payoutId` la nombra. Cancelar una dispersión cancelada la responde tal como está.

### bank-unavailable

El banco simulado no dio un directorio utilizable cuando se le pidió uno: ninguna respuesta a tiempo, un error, una
respuesta sin una firma válida o un cuerpo que el libro mayor no pudo leer. No se agregó ninguna cuenta de destino,
aunque la organización pudo haberse vuelto participante del riel simulado. Vuelve a intentarlo en un momento.

### bank-file-invalid

En los endpoints del banco simulado (`/bank/v1`): el cuerpo no es un pain.001.001.09 que el banco lea. Necesita una o
más transacciones en COP, cada una con un banco del beneficiario, una cuenta, un nombre y un identificador de extremo a
extremo propio, y un número de transacciones y una suma de control que coincidan con ellas.

### bank-file-conflict

En los endpoints del banco simulado: el banco recibió un archivo con ese identificador de mensaje y otro contenido. El
mismo mensaje con los mismos bytes responde el mismo acuse de recibo. El miembro `messageId` nombra el mensaje.

### bank-deposit-reference-reused

La API propia del banco simulado: la cuenta tiene una consignación con esa referencia y otro monto. Una referencia se
usa una sola vez por cuenta; la misma referencia y el mismo monto responden la misma consignación.

### bank-account-not-found

La API propia del banco simulado: el participante no es cliente del banco. Solo lo son los participantes del libro
mayor en el simulador, y su cuenta se abre con su primera consignación o su primer lote.

### bank-file-not-found

La API propia del banco simulado, o sus endpoints: ningún archivo tiene ese identificador, o no es un archivo publicado
de la bandeja de salida de quien llama. La API propia del banco sirve solo los archivos que publicó: un lote que recibió
lleva documentos y cuentas de los titulares, y solo está completo en el libro mayor (ADR 180).

### bank-batch-not-found

En los endpoints del banco simulado: el banco no recibió de quien llama ningún lote con ese identificador de mensaje.

### bank-fault-not-found

La API propia del banco simulado: sus fallas simuladas son `late_report`, `duplicate_report`, `lost_report` y
`return_paid`.

### webhook-not-found

No existe ningún destino del webhook con ese identificador en la organización.

### webhook-delivery-not-found

El destino del webhook no tiene ninguna entrega con ese identificador.

### webhook-not-active

El destino del webhook está pausado o desactivado, así que la acción no aplica: un destino desactivado no se pausa, y
una entrega se reenvía solo a un destino activo; pausar un destino pausado lo responde tal como está. Primero reanúdalo.
El miembro `webhookId` nombra el destino, y `webhookStatus` dice en qué estado está (`paused` o `disabled`).

### webhook-url-invalid

Un destino del webhook es una URL absoluta `http` o `https` de como mucho 2.000 caracteres una vez quitados los
espacios a su alrededor, con un host, y sin información de usuario, fragmento ni espacios en blanco; una `url` vacía
también recibe esta respuesta, y una ausente es `invalid-request`, como lo es una `description` o una `eventTypes`
ausente. Adónde puede apuntar la dirección es la comprobación siguiente:
[webhook-url-not-allowed](#webhook-url-not-allowed).

### webhook-url-not-allowed

El host de un destino del webhook debe resolverse, y solo a direcciones públicas: una dirección dentro de una red
(privada, de loopback, de enlace local, compartida, reservada, de multidifusión o para documentación), o un nombre que
se resuelve a una, se rechaza, y también un nombre que no se resuelve, con la misma respuesta. Cada intento comprueba
otra vez el host, con las direcciones a las que se resuelve en ese momento, y se conecta solo a esas (ADR 170). Una pila
local nombra los receptores que tiene dentro y a los que llama, y solo una pila local puede hacerlo. No se creó nada.

### webhook-event-type-not-offered

Un destino recibe los eventos de los pagos, sus devoluciones, los reembolsos, las dispersiones y la conciliación
(`GET /api/v1/webhooks/event-types` los lista); los movimientos, las reservas y los sellos no se ofrecen, y un tipo que
no está en el catálogo de eventos se rechaza. El miembro `eventTypes` lista los tipos que se rechazaron. No se creó
nada.

### webhook-receiver-not-found

La API propia del simulador: ningún receptor de prueba de webhooks tiene ese nombre. Darle a un receptor su secreto
(`PUT /api/v1/webhook-receivers/<name>`) lo crea.

### settlement-file-not-found

Ningún archivo de liquidación de la organización tiene ese identificador: los archivos de la conciliación son los que
se toman del buzón de la organización en el riel.

### difference-not-found

Ninguna diferencia de la conciliación de la organización tiene ese identificador.

### adjustment-not-found

Ningún ajuste propuesto de la conciliación de la organización tiene ese identificador.

### own-proposal

Quien propuso un ajuste, o creó el token de API que lo propuso, nunca lo aprueba ni lo rechaza: lo decide otro miembro
con `reconciliation.approve`, y la base de datos también rechaza un ajuste decidido por quien lo propuso. El miembro
`adjustmentId` lo nombra. Una organización con un solo miembro no puede aprobar nada. Nada cambió.

### not-the-proposer

Solo quien propuso un ajuste lo retira, mientras está pendiente: el miembro o el token de API que lo propuso, y no el
miembro que creó ese token. El miembro `adjustmentId` lo nombra.

### not-a-rail-participant

`POST /api/v1/reconciliation/mailbox/read`: la organización todavía no es participante del riel simulado, así que el
riel no tiene buzón ni archivo de liquidación para ella. Se vuelve participante la primera vez que el libro mayor
necesita el simulador para ella: cuando registra una llave, lista los bancos a los que van las dispersiones, agrega una
cuenta de destino o corta un lote con dispersiones, lo que ocurra primero.

### difference-not-open

Solo una diferencia abierta admite un ajuste propuesto. El miembro `differenceId` la nombra, y `closedHow` dice cómo se
cerró: `adjusted`, `late` o `reversed`. No se propuso nada.

### adjustment-pending

La diferencia tiene un ajuste propuesto que espera la decisión de otro miembro; admite otro una vez que ese se rechace
o se retire. Los miembros `differenceId` y `adjustmentId` los nombran. No se propuso nada.

### adjustment-not-pending

El ajuste propuesto se aprobó, se rechazó, se retiró o se canceló porque su diferencia se cerró sola (tardía o
reversada). El miembro `adjustmentStatus` dice cuál; `adjustmentId` lo nombra. Nada cambió.

### rail-file-not-found

El simulador: ningún archivo de liquidación del riel simulado tiene ese identificador, para el participante que
pregunta (su buzón lista sus propios archivos) o en la API propia del simulador.

### rail-mailbox-fault-not-found

La API propia del simulador: el buzón del riel tiene una sola falla simulada, `repeated_file`.

### token-invalid

La solicitud lleva un encabezado `Authorization: Bearer` cuyo token de API no es válido: desconocido, revocado, vencido,
sin la forma que usa el producto, o su creador ya no es miembro de la organización. La respuesta es la misma para cada
motivo, a propósito. Una solicitud con un encabezado Bearer se autentica solo con el token: una cookie de sesión que
llegue con ella nunca se usa en su lugar.

### person-required

La operación es algo que una persona hace por sí misma (su perfil en `GET /api/v1/me`, su propia contraseña, las
organizaciones a las que pertenece, crear una organización), y la llamó un token de API. Los tokens actúan solo dentro
de su organización.

### token-scope-not-held

Un token nunca hace más que el miembro que lo crea: la solicitud pide alcances que el rol del creador no concede. El
miembro `scopes` los lista. No se creó nada.

### token-scope-people-only

La solicitud pide alcances que solo una persona puede tener: gestionar los miembros y la propiedad de la organización,
ver y gestionar los tokens de API, leer la bitácora de seguridad, y aprobar o rechazar ajustes de la conciliación
(ADR 102). El miembro `scopes` los lista. No se creó nada. `GET /api/v1/organization/tokens/scopes` lista lo que un
token puede y no puede tener.

### token-expiry-out-of-range

Un token vence al menos un minuto después de crearse y como mucho 366 días después, salvo que el servidor esté
configurado de otra forma, o nunca (omite `expiresAt` o déjalo en null). Los miembros `minimumSeconds` y `maximumDays`
repiten el rango.

### token-name-taken

Dos tokens de una organización que no están revocados nunca comparten un nombre. El miembro `name` lo repite. Revoca el
otro, o elige otro nombre.

### token-not-found

Ningún token de API de la organización activa tiene ese identificador.

### statement-account-required

Un extracto es de una cuenta auxiliar (`accountId`) o de una billetera (`walletId`, su cuenta): envía exactamente uno de
los dos.

### report-period-too-long

Un reporte cubre como mucho el periodo más largo que permite el servidor (366 días, salvo que se configure de otra
forma). El miembro `maxDays` lo dice. Pide un periodo más corto.

### report-too-many-rows

Una respuesta de un reporte, JSON o CSV, lleva como mucho el número de filas que permite el servidor (100.000, salvo
que se configure de otra forma). El miembro `rows` dice cuántas llevaría, y `maxRows`, el límite. Pide un periodo más
corto. No se escribió nada: un CSV se rechaza antes de su primer byte.

### seal-not-found

Ningún sello de la organización activa tiene ese número.

### too-many-requests

Demasiadas solicitudes en poco tiempo, contadas por sesión, por token de API y, sin ninguno de los dos, por dirección;
o demasiados inicios de sesión fallidos de una cuenta de usuario o desde una dirección; o demasiadas creaciones de
cuentas de usuario desde una dirección. No se hizo nada. El encabezado `Retry-After` y el miembro `retryAfter` dan los
segundos de espera. Los inicios de sesión fallidos esperan más cada vez, hasta un cuarto de hora salvo que el servidor
esté configurado de otra forma, y nunca bloquean una cuenta de usuario para siempre; las creaciones de cuentas de
usuario desde una dirección también esperan más cada vez, hasta una hora.

### internal-error

Una falla inesperada. No se devuelve nada sobre su causa; el servidor la registra con el identificador de traza de la
solicitud.

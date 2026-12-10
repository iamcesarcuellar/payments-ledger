# 295. Cada respuesta dice lo que pasó, igual en cada camino

[English](../../adr/0295-every-answer-says-what-happened.md) <!-- source: sha256 b7409af87a8c1aa8 -->

- Estado: aceptada; modifica [ADR 7](0007-api-errors-problem-types.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Escribir la referencia de la API desde su código ([ADR 287](0287-the-api-is-described-beside-its-code.md)) leyó cada
respuesta al lado de los caminos que la dan, y encontró respuestas que decían otra cosa que lo que pasó: textos escritos
para el primer camino que los levantó, miembros que apuntaban adonde la solicitud no tenía nada, un `401` sin su desafío,
un cuerpo leído sin sus reglas declaradas, cifras en cero donde el libro mayor tenía dinero y una regla aplicada de dos
maneras por dos operaciones. Cada una estaba documentada tal como era, y ninguna movía dinero.

## Opciones consideradas

1. Dejar cada una como la describe la referencia.
2. Cambiar lo que dice cada una, para que la respuesta sea cierta en cada camino que la da, y conservar lo demás que la
   API responde.

## Decisión

La opción 2, caso por caso:

- **Textos.** `idempotency-key-required` dice que la operación exige el encabezado, no que mueve dinero;
  `system-account-locked` nombra la reapertura; `currency-mismatch` habla del monto, que una reserva también tiene;
  `key-already-registered` dice cuando la llave ya es de la billetera que la pide; `key-registration-in-progress` ya no
  dice que la tiene otra solicitud; un registro cuya llave se rechazó mientras tanto recibe un `key-not-active` propio,
  que lo dice; `hold-from-operation` dice que la reserva vence; `not-a-rail-participant` nombra cada manera de llegar a
  serlo; `webhook-url-invalid` nombra los espacios; `webhook-event-type-not-offered` nombra la conciliación.
- **Miembros.** `document-invalid` apunta adonde la solicitud llevaba el número (`#/holder/document/number` cuando se
  crea una billetera); `payment-amount-out-of-range`, sobre el parámetro de consulta del código QR, lo nombra en
  `parameter` en vez de `pointer`; el resumen de movimientos con un inicio en el presente o después y sin final rechaza
  `from`, el parámetro enviado.
- **Desafíos.** Cada `401` lleva `WWW-Authenticate`: `invalid-credentials`, el desafío Bearer de la API, y
  `rail-signature-invalid`, el esquema de los puntos de entrada del riel, `Rail-Signature realm="rail"`.
- **Reglas.** `POST /api/v1/webhooks` comprueba su cuerpo como está declarado: un campo que falta es
  `400 invalid-request`. El balance de prueba lee su moneda como la lee una reserva, en mayúsculas o en minúsculas.
- **Cifras.** El cuadre de la conciliación antes de la primera lectura del buzón muestra lo que tiene la cuenta de
  compensación, todo en tránsito, en vez de ceros. Una dispersión cancelada después de que su billetera se cerró muestra
  su paso en la liquidación del comercio. Un corte de dispersiones sin nada solicitado no le pregunta nada al simulador,
  así que no puede fallar por él.
- **Lo que se queda.** `access-denied` se queda como la última respuesta de los filtros de seguridad, con la prueba
  unitaria que la alcanza. Retirar una propuesta sigue siendo solo de quien la propuso, exactamente, como también lo
  exige la base de datos, mientras que decidirla excluye además a quien creó el token que la propuso: lo primero es un
  acto de quien propone, lo segundo mantiene separadas a dos personas. Estos se quedan como los describe la referencia,
  porque cambiarlos rompería lo que leen los programas cliente o le añadiría algo, o porque son ciertos y sus
  descripciones lo dicen: `before` y `nextBefore` de los sellos; `stale` siempre falso en la bandeja de salida; los
  `fees` de la actividad contados en líneas de comisión; el motivo de un extracto incompleto en la columna `entry_kind`
  de su CSV; la igualdad del extracto, que se cumple por construcción y lo dice; las cuentas en `left` y `right` de dos
  comprobaciones; un balance de prueba sin filas para una moneda que la organización no usa; los 50 periodos de falla
  más recientes de una invariante; los límites de 1.000 y 10.000 en las diferencias de un archivo de liquidación; el
  `fileLine` de una diferencia, cuyos `role` y `openDifferenceId` son nulos ahí; el `answered` de una lectura del buzón,
  y una lectura que se detiene en una entrada, que se ve como `entries` mayor que sus contadores y que la siguiente
  lectura vuelve a leer; el largo de las notas comprobado con sus espacios; una invitación que se vuelve membresía al
  iniciar sesión; una billetera para un titular que ya existe, que deja al titular como está; el `settledAt` de un pago
  como lo registró el libro mayor; las filas del registro de seguridad sin organización; una versión de comisión apagada
  cuyos límites se siguen comprobando; y la lista de bancos, que le pregunta al riel.

## Consecuencias

- Una respuesta, leída en cualquier camino que la da, dice lo que pasó ahí.
- Los cambios en los miembros y en el cuerpo del webhook se declaran como cambios del contrato, en
  [los cambios declarados](../api/declared-changes.md); los textos no son parte del contrato.
- Cada cambio tiene una prueba que falla sin él.

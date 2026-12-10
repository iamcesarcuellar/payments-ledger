# 40. Las llaves están en el libro mayor y en el directorio del riel, o en ninguno; los titulares llevan su documento

[English](../../adr/0040-payment-keys-and-holder-documents.md) <!-- source: sha256 4a78161cfe9905e3 -->

- Estado: aceptada; modificada por [ADR 138](0138-the-workers-jobs-take-one-item-at-a-time.md) y [ADR 291](0291-a-retry-that-meets-its-twins-key-answers-it.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los pagadores identifican una billetera por una llave: un número de documento, un número de celular, un correo
electrónico, un identificador alfanumérico o un código de comercio. En todo el directorio, una llave pertenece a una
sola cuenta de un solo participante, una cuenta puede tener varias, y el libro mayor y el riel deben estar de acuerdo
en qué llaves existen. Registrar y cancelar cruzan la red, y ninguna transacción puede esperar al riel. Una llave de
documento necesita el documento de identidad del titular, que los titulares de las cuentas no tenían.

## Opciones consideradas

1. Registrar primero en el riel y luego en el libro mayor.
2. Una sola transacción distribuida (confirmación en dos fases) entre el libro mayor y el riel.
3. Una fila de la llave que anota cada paso (pendiente, activa, en cancelación), una llamada al riel entre dos
   transacciones cortas, y un trabajo del worker que termina lo que una caída o un riel en silencio dejaron a medias.

## Decisión

La opción 3, en el módulo payments (`payments.wallet_keys`).

- **Reglas.** Solo las billeteras activas en COP admiten llaves. `document`: el número de documento del titular (debe
  tener uno). `mobile`: un celular colombiano, 10 dígitos que empiezan por 3. `email`: en minúsculas, de 64 caracteres
  como máximo. `alphanumeric`: lo genera el libro mayor, @ y letras o dígitos. `merchant_code`: lo asigna el libro
  mayor, 10 dígitos, solo para comercios. El tipo y el valor de una llave pertenecen a una sola llave viva de una
  organización (un índice único parcial); una llave que pertenezca a otra billetera, aquí o en el directorio, se
  rechaza con 409. Cerrar una billetera conserva sus llaves: los pagos a ella se rechazan (AC04).
- **Registro.** La llave se escribe pendiente, y esa transacción se confirma; el riel la registra (de forma
  idempotente: la misma cuenta otra vez no es problema); luego pasa a activa en una transacción que también guarda la
  respuesta bajo la clave Idempotency-Key de la solicitud (ADR 46). Si el riel dice que está en uso, la llave se
  rechaza. Si el riel no responde, el libro mayor le pide que olvide la llave y la rechaza; si eso tampoco tiene
  respuesta, la llave queda pendiente y el worker, dos minutos después, la saca del directorio y la rechaza. Un
  reintento de la misma solicitud encuentra su propia llave pendiente durante un minuto, mucho antes de que el worker
  la toque.
- **Cancelación.** La llave pasa a estar en cancelación (desde entonces ningún pago le llega), el riel la olvida y queda
  cancelada; sin respuesta, el worker termina la cancelación.
- **Documentos de los titulares.** En accounts, con el titular: CC, CE, NIT o PP y un número, único por organización,
  que se da cuando se crea la billetera o después, y que luego queda fijo (un trigger rechaza cambiarlo). Un NIT lleva
  su dígito de verificación, calculado con el algoritmo de la DIAN: de derecha a izquierda, cada dígito se multiplica
  por 3, 7, 13, 17, 19, 23, 29, 37, 41, 43, 47, 53, 59, 67 y 71, los productos se suman, y el residuo de dividir por 11
  es el dígito cuando es 0 o 1, y 11 menos el residuo en los demás casos. El módulo payments lee las billeteras y los
  documentos a través de `WalletDirectory`.

## Consecuencias

- En cualquier momento una llave está en los dos lugares, en ninguno, o en un paso corto y visible entre ellos que
  termina solo.
- Los estados de una llave los controla un trigger: de pendiente a activa o rechazada, de activa a en cancelación, de en
  cancelación a cancelada.
- El orden entre un reintento y el worker depende del tiempo (un minuto contra dos), no de un bloqueo.
- Un documento equivocado no se puede corregir por la API; eso necesita una decisión propia.

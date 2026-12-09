# 206. Un rechazo de la base de datos se responde según la regla que rechazó

[English](../../adr/0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md) <!-- source: sha256 466f55cac86111fd -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

La base de datos guarda las reglas que se deben cumplir haga lo que haga el código (ADR 128): claves únicas,
restricciones CHECK y triggers. Varios servicios comprueban primero una regla y además atrapan el rechazo de la base de
datos, para el caso en que dos solicitudes pasan la comprobación al mismo tiempo: una dirección de correo registrada
dos veces a la vez, el nombre de un token, el código de una cuenta, el documento de un titular, un asiento reversado
dos veces, un archivo bancario aplicado dos veces, un archivo de lote o una consignación recibidos dos veces en el
banco simulado.

El camino del dinero del libro mayor ya leía qué regla había rechazado sus sentencias (ADR 132). Los demás atrapaban
cada rechazo de su tipo y respondían con su propio problema, fuera cual fuera la regla que había rechazado: a un token
rechazado por una restricción CHECK sobre la longitud de su huella se le respondía `409`, como si otro token ya se
llamara así. Un defecto parecía un conflicto de quien llamaba, nadie se enteraba y ninguna señal lo contaba.

## Opciones consideradas

1. Seguir atrapando según el tipo de excepción.
2. Leer el nombre de la regla en el reporte de PostgreSQL (su campo de la restricción) y responder el caso solo cuando
   la regla es aquella de la que trata el caso; dejar que cualquier otro rechazo siga como un error inesperado.
3. Comprobar otra vez las reglas en una transacción nueva después de un rechazo, para distinguir los casos.

## Decisión

La opción 2. `DatabaseRefusals`, en `common`, lee el nombre de la restricción, o del índice único, en el reporte de
PostgreSQL, dondequiera que lo haya dejado el driver (la causa, una causa más profunda o la siguiente excepción de una
tanda). Cada manejador nombra la regla que espera, como una constante junto al código que depende de ella, y pregunta
si fue esa la que rechazó:

| Dónde | La regla que espera | Su respuesta |
|---|---|---|
| La creación de una cuenta de usuario | `users_email_key` | `409 email-already-registered` |
| La creación de un token | `api_tokens_live_name_key` | `409 token-name-taken` |
| La creación de una cuenta | `accounts_code_unique` | `409 account-code-taken` |
| La creación de un titular y su documento | `holders_document_unique` | `409 holder-document-taken` |
| La reversión de un asiento | `entries_reversed_once` | `409 entry-already-reversed` |
| Un archivo bancario de respuesta que se aplica | `bank_files_one_applied` | el archivo cuenta como ya aplicado (ADR 138) |
| Un archivo de lote que recibe el banco simulado | `files_received_once`, `batches_message_unique` | el acuse de recibo del primero |
| Una consignación en el banco simulado | `deposits_reference_unique` | la consignación ya escrita |

Cualquier otro rechazo sigue tal como está. La API lo responde con `500 internal-error`, que no dice nada de la base de
datos; la línea del registro conserva la excepción sin los valores de la fila (ADR 179); y la métrica del servidor HTTP
lo cuenta entre los errores del servidor, que leen los objetivos del camino del dinero. Un trabajo de fondo que se topa
con uno hace fallar su corrida, que cuentan sus propias señales.

La opción 3 cuesta una transacción por cada rechazo y aun así adivina. La opción 1 esconde defectos.

## Consecuencias

- Un rechazo por una regla inesperada es un error visible del servidor, nunca un conflicto que quien llama no pueda
  resolver.
- Una regla que se renombra en una migración sin su manejador convierte su caso en un error del servidor, que detectan
  las pruebas de las condiciones de carrera.
- Cada caso se prueba con una regla propia de la prueba que rechaza la escritura como lo haría una clave única: la
  respuesta es `500`, no nombra nada de la base de datos, y los errores del servidor cuentan uno más.

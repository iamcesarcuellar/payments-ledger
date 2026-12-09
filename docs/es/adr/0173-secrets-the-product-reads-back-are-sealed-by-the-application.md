# 173. La aplicación cifra los secretos que el producto vuelve a leer

[English](../../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) <!-- source: sha256 085ec6942e6c6698 -->

- Estado: aceptada; modifica [ADR 6](0006-plain-sql-migrations.md), [ADR 81](0081-webhooks.md) y
  [ADR 160](0160-example-secrets-stop-the-start-outside-the-local-stack.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Algunos secretos solo se comparan: las contraseñas, los tokens de API y las sesiones se guardan como hashes, y
una copia de la base de datos no entrega ninguno de ellos. Otros, el producto debe volver a leerlos completos,
para firmar con ellos: el secreto de cada destino del webhook, la clave de cada organización con el riel
(ADR 174) y, en el simulador, la clave de cada participante y el secreto de cada receptor de prueba. Se
guardaban tal cual, así que quien leyera la base de datos o una de sus copias de seguridad podía firmar
webhooks y mensajes del riel por cualquier organización.

## Opciones consideradas

1. Guardarlos tal cual y confiar en el cifrado del almacenamiento.
2. Cifrarlos en la base de datos (pgcrypto), con una clave que recibe la base de datos.
3. Cifrarlos en la aplicación con AES-256-GCM, con una clave que viene de la configuración y lleva un
   identificador, para que las claves se puedan rotar.
4. Guardarlos en un servicio de claves y traerlos cuando se necesiten.

## Decisión

La opción 3, con claves de la configuración de cada lado: las del libro mayor (`LEDGER_SECRETS_KEYS`,
`LEDGER_SECRETS_ACTIVEKEY`), que reciben la API, el worker y el trabajo de migración del libro mayor, y las
propias del simulador (`RAIL_SECRETS_KEYS`, `RAIL_SECRETS_ACTIVEKEY`).

- **Forma.** Un valor cifrado es
  `v1.<key id>.<base64url of a 12-byte nonce, the ciphertext and a 128-bit tag>`. Cada valor se cifra con un
  nonce aleatorio nuevo. Los datos asociados nombran el lugar del valor, `table.column:row`, así que un valor
  copiado en otra fila o en otra columna no se descifra allí.
- **Claves.** Un parámetro lista las claves como `id:value`, separadas por comas, cada una de 32 bytes
  aleatorios en Base64; la activa cifra, y cualquiera de la lista descifra. Una lista equivocada detiene el
  servicio antes de que arranque, y ningún mensaje nombra el valor de una clave. Fuera de una pila local o de las
  pruebas, las claves de ejemplo del repositorio también detienen el arranque (ADR 160).
- **Rotación.** Agrega una clave, ponla como activa y corre los trabajos de migración: cada uno vuelve a cifrar,
  en una transacción, cada valor cifrado con otra clave. Una vez que lo han hecho, la clave antigua se puede
  quitar de la lista.
- **Lo que se guardaba antes** se cifra una sola vez, en la primera corrida de los trabajos, con una migración
  del conjunto del libro mayor y otra del conjunto del simulador, en la transacción de cada migración; la
  migración que sigue a cada una rechaza, con una restricción check de la base de datos, cualquier valor que no esté
  cifrado. Un valor cifrado es más largo que cualquier secreto de 32 caracteres, así que la regla anterior sobre
  la longitud del secreto de un webhook le cede el lugar a esa restricción, y la aplicación sigue generando
  cada secreto.
- **Los hashes siguen siendo hashes.** Las contraseñas, los tokens de API y las sesiones no se tocan: nunca se
  vuelven a leer.

Cifrar en la base de datos (opción 2) enviaría la clave al servidor con cada sentencia, donde sus registros y
sus estadísticas pueden guardarla. Un servicio de claves (opción 4) le corresponde a la infraestructura, junto
con la custodia de las claves (ADR 175).

## Consecuencias

- Una copia de la base de datos, o una copia de seguridad, no firma nada sin la clave de la configuración; los
  servicios tienen la clave, así que quien lee su configuración la lee: guardarla aparte, en un servicio de
  claves o en un almacén de secretos, le corresponde a quien opera el producto.
- La clave del libro mayor y la del simulador son distintas, porque un riel real nunca tendría la clave del
  libro mayor.
- Las pruebas demuestran que cada valor cifrado se descifra solo en su lugar, que uno alterado no se descifra,
  que una rotación conserva cada valor, y que una base de datos tal como la dejaron los servicios se cifra una
  sola vez sin perder nada.

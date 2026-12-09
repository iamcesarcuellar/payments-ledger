# 161. Las solicitudes se cuentan por credencial y por dirección, en cada instancia

[English](../../adr/0161-requests-are-counted-per-credential-and-per-address.md) <!-- source: sha256 96ad642ddfdda1fe -->

- Estado: aceptada; modifica [ADR 101](0101-api-tokens-with-a-fingerprint-and-scopes.md)
- Fecha: 2 de diciembre de 2026

## Contexto

La API respondía todas las solicitudes que llegaran: una sesión, un token de API o una dirección podían tomar todos los
hilos y las conexiones de una instancia. Los inicios de sesión y las creaciones de cuentas de usuario tienen conteos
propios en la base de datos (ADR 155, 156), porque adivinar y registrarse es lo que repite un atacante; cualquier otra
solicitud necesita un límite que no cueste nada en el camino del dinero.

## Opciones consideradas

1. Contar cada solicitud en PostgreSQL: una escritura más por solicitud, en todos los caminos.
2. Contar en la memoria de cada instancia, con un bucket por credencial y por dirección.
3. Contar en el servidor web del panel: los sistemas con un token de API pueden llegar a la API por otro camino.
4. Contar en una caché compartida, un servicio más que operar.

## Decisión

Opción 2. Una sesión del panel y un token de API tienen cada uno un bucket de 300 solicitudes que se recarga a 20 por
segundo; una solicitud sin ninguno de los dos, incluida una con un token de API equivocado o con una sesión que
terminó, gasta el bucket de su dirección, de 60, que se recarga a 1 por segundo. Un bucket vacío responde
`429 too-many-requests` con `Retry-After` y el miembro `retryAfter`. Cada instancia guarda como mucho 100.000 buckets:
cuando está llena, olvida los buckets que ya se volvieron a llenar, y las claves nuevas comparten un bucket de su tipo
hasta que haya espacio. Los límites son parámetros (`ledger.identity.rate-limits`); `ledger.identity.requests.
limited` cuenta los rechazos por tipo.

## Consecuencias

- Con n instancias detrás de un balanceador, una credencial puede obtener hasta n veces la tasa. Los conteos de los
  inicios de sesión y de las creaciones de cuentas de usuario, en la base de datos, son exactos sin importar las
  instancias.
- Ante una avalancha de direcciones nuevas, las recién llegadas esperan juntas mientras las conocidas conservan sus
  propios buckets.
- La pila de pruebas, cuyas pruebas vienen todas de una dirección, y las pruebas, que sondean rápido,
  suben los límites por parámetro; los límites mismos se prueban en sus propias pruebas. El cargador de la
  demostración espera lo que dice `Retry-After`.

# La pila local

[English](../local-stack.md) <!-- source: sha256 794f851dd264bfca -->

Todo el producto en una sola máquina, para quien quiera correrlo: la API, el worker, el panel, el simulador del riel y
del banco, PostgreSQL y Kafka, cada uno en un contenedor. Necesitas Docker con Compose, y `make`.

`make demo` construye y arranca la pila y carga los datos de demostración, y se puede repetir sin riesgo; `make down`
lo detiene todo. Los demás comandos, entre ellos [los de la observabilidad](commands.md#obsérvalo), están en
[su grupo](commands.md#córrelo-en-esta-máquina). El producto también corre en un
[clúster local de Kubernetes](operations/cluster.md).

## Qué abrir

| Qué | Dónde |
| --- | --- |
| El panel | <http://127.0.0.1:8701> |
| La API | <http://127.0.0.1:8700/api/v1>, y su documento OpenAPI en `/api/v1/openapi` |
| La API propia del simulador | <http://127.0.0.1:8702/api/v1/transfers> |
| Grafana, después de `make obs-up` | <http://127.0.0.1:8703> |

En el panel, inicia sesión como `demo@example.com`, `admin@example.com`, `operator@example.com` o
`viewer@example.com`; la contraseña es `password`. Son cuentas de usuario de ejemplo, sintéticas: fuera de la pila
local, del clúster local y de las pruebas, la API se niega a arrancar mientras existan
([ADR 160](adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md)).

[Un paseo por el panel](panel.md) lo repasa, grupo por grupo.

## Qué tienen los datos de demostración

Sus cuatro personas se escriben en la base de datos; lo demás pasa por la API y por la del simulador, desde un
contenedor que se detiene cuando termina. Todo es sintético, y los porcentajes son de ejemplo.

- **Demo Marketplace SAS** tiene tres días conciliados: el primero sin ninguna diferencia; el segundo con una
  diferencia de cada tipo puesta por el simulador (la de monto distinto, resuelta; la duplicada, en espera de su
  aprobación; las demás, abiertas); y el tercero, cuya línea tardía cerró sola su diferencia.
- Una de sus dispersiones queda solicitada, para que su lote se pueda cerrar desde el panel (el worker también lo
  cierra en el corte, y `make demo` no la vuelve a solicitar una vez cerrado).
- Su destino del webhook apunta al receptor de prueba del simulador, y está suscrito a cada tipo de evento que se
  ofrecía a los webhooks cuando se creó: un destino conserva los tipos con los que se creó, y `make demo` lo vuelve a
  encontrar por su dirección.
- Tiene un token de API de solo lectura, `demo-backoffice`, cuyo secreto nunca se guardó.
- Las dos organizaciones de demostración terminan con sus invariantes evaluadas.
- Sus palabras están en inglés. Las imágenes del panel en español las escriben en español, en una pila propia
  ([ADR 284](adr/0284-the-demo-data-and-the-captures-in-each-language.md)).

## Cómo se opera

Las operaciones de los eventos, los sellos y las invariantes están en [su grupo](commands.md#opéralo); cada una
también corre en el [clúster local](operations/cluster.md#paso-a-paso) con `ON=cluster`, y
[el catálogo de eventos](events/README.md#consumidores) dice qué hacen las operaciones de los eventos.
`make seals-verify` imprime el primer sello de cada cadena que no coincide, y qué cambió, qué falta o qué sobra;
`make invariants` imprime las reglas que no se cumplen o que no se pueden evaluar ahora, con sus cifras
([invariantes](invariants.md)).

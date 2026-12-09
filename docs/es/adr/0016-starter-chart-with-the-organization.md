# 16. El plan de cuentas inicial se escribe con la organización, y un catálogo versionado actualiza los planes viejos

[English](../../adr/0016-starter-chart-with-the-organization.md) <!-- source: sha256 26de12d96a0466b6 -->

- Estado: aceptada; modificada por [ADR 236](0236-the-chart-upgrader-runs-every-minute.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Cada organización necesita sus cuentas de sistema desde su primer momento: una billetera creada un segundo
después de crear la cuenta de usuario debe encontrar su cuenta agrupadora de billeteras. El módulo de identidad
crea las organizaciones, y no debe depender del de cuentas. Más adelante se agregarán cuentas de sistema, y las
organizaciones que existan para entonces también deben recibirlas.

## Opciones consideradas

1. El módulo de identidad llama directamente al de cuentas cuando crea una organización.
2. Un evento posterior a la confirmación, con el plan escrito en una transacción propia.
3. Un evento publicado dentro de la transacción que crea la organización, que el módulo de cuentas responde de
   forma síncrona, más una versión del catálogo por plan, que la API pone al día cuando arranca.

## Decisión

La opción 3. El módulo de identidad publica `OrganizationCreated` desde el único lugar donde nacen las
organizaciones (la creación de una cuenta de usuario y la de una organización pasan las dos por él), después de
volcar sus filas. El módulo de cuentas responde con un `@EventListener` simple, en la misma transacción:
escribe la fila del plan y cada cuenta de sistema. Si eso falla, la organización tampoco se crea.

El catálogo es una lista en el código (`StarterChart`) con un número de versión. La fila de cada plan guarda la
versión que tiene. Para agregar una cuenta de sistema, un cambio la añade a la lista y sube la versión; cuando la
API arranca, antes de recibir tráfico, bloquea en tandas los planes desactualizados (`FOR UPDATE SKIP
LOCKED`, para que varias instancias puedan arrancar a la vez) y le agrega a cada uno lo que le falte. La migración
que creó el esquema de cuentas anotó cada organización existente en la versión 0, así que recibieron el plan
inicial completo de la misma forma. Los códigos exclusivos de las cuentas de sistema (ADR 14) hacen que una cuenta
agregada nunca choque con una que haya creado una organización.

## Consecuencias

- Ninguna organización existe sin su plan, y el módulo de identidad no sabe nada de las cuentas.
- El catálogo existe una sola vez, en el código; ninguna migración lo repite en SQL.
- Una organización creada por una instancia más vieja durante un despliegue gradual recibe las cuentas nuevas en
  el siguiente arranque de la API, no de inmediato.
- Las organizaciones se deben crear con los servicios del módulo de identidad: una fila insertada a mano no recibe
  plan.

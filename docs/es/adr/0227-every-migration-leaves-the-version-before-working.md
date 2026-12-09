# 227. Cada migración deja funcionando la versión anterior, y una comprobación lo exige

[English](../../adr/0227-every-migration-leaves-the-version-before-working.md) <!-- source: sha256 689f3a5970e64145 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 5 de diciembre de 2026

## Contexto

Un cambio de versión corre primero los trabajos de migración de la versión nueva, mientras la versión anterior sigue
sirviendo; luego, la versión anterior sirve al lado de la nueva sobre el esquema nuevo hasta el paso a la versión
nueva, unos seis minutos con las ventanas de operación, y otra vez si el cambio se deshace
([ADR 225](0225-versions-change-blue-green-not-by-percentages.md),
[ADR 234](0234-the-commands-of-the-changes-of-version.md)). Nada comprobaba que una migración mantuviera funcionando la
versión anterior: en el clúster local, una actualización con una migración que agrega una columna pasó, pero una que
renombrara una columna habría roto la versión que sirve hasta el paso a la versión nueva.

## Opciones consideradas

1. Una regla escrita, sin ninguna comprobación.
2. Leer cada migración en busca de sentencias que eliminen o renombren: una lista de sentencias nunca está completa, y
   una migración que cambia una restricción o el comportamiento de una función rompe el código viejo sin ninguna de las
   dos.
3. Correr las propias pruebas de la versión anterior contra el esquema nuevo.

## Decisión

Cada migración deja funcionando la versión anterior: un esquema primero se amplía (se agrega una columna, una tabla, un
índice, una restricción que el código viejo cumple), y solo se contrae en una versión posterior, una vez que ninguna
versión que corre usa lo que se va.

`make test-previous` (`deploy/test/previous.sh`) lo comprueba. Cuando ningún archivo de las migraciones cambió desde la
versión anterior, no corre nada. Si no, se crea una base de datos de pruebas, los trabajos de migración de esta versión
la llevan al esquema de esta versión (`ThisVersionSchemaTest`, con el tag `previous` y fuera de cualquier otra
corrida), y las propias pruebas de humo de la versión anterior corren sobre ella con su propio código, tomado de git:
sus respuestas de la API a cada operación que mueve dinero, el plan de cuentas, las reservas, las tarifas, los pagos,
las dispersiones, los webhooks, la conciliación, los tokens y los reportes. Sus propias migraciones encuentran una
historia por delante de ellas y la dejan como está (Flyway ignora las migraciones futuras).

La versión anterior es `origin/main` en una rama, y en main el commit en el que estaba main antes de subir
(`github.event.before`): la versión que sirvió hasta este cambio. El trabajo Contracts del CI corre la comprobación en
cada cambio.

## Consecuencias

- Probado dos veces a mano: una migración que agrega una columna dejó que la versión anterior pasara sus 141 pruebas de
  humo; una que renombró `ledger.entries.description` hizo fallar 89 de ellas, y el comando dijo por qué.
- Una versión que contrae el esquema tiene que venir después de una que dejó de usar lo que quita; si no, la
  comprobación rechaza la contracción.
- La comprobación demuestra que pasan las pruebas de la versión anterior, no que toda migración futura sea compatible:
  lo que esas pruebas no alcanzan no se comprueba.
- Una restricción agregada a una tabla con muchas filas se comprueba contra todas ellas bajo un bloqueo que detiene las
  escrituras de la versión anterior en esa tabla mientras corre la migración. En una tabla así, la regla pide dos
  pasos: la restricción agregada como `NOT VALID`, que comprueba solo las filas que se escriban desde entonces, y
  `VALIDATE CONSTRAINT` en una migración propia, que lee la tabla bajo un bloqueo que deja seguir las escrituras. Las
  tablas de una pila local son pequeñas, y ninguna migración de este producto lo ha necesitado todavía; la comprobación
  no ve cuánto dura un bloqueo.
- El ensayo de los cambios de versión lo comprueba una vez más en el clúster, con la versión anterior sirviéndole a la
  entrada sobre el esquema nuevo bajo carga ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).

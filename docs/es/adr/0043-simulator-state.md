# 43. El simulador guarda su estado en un esquema propio en el PostgreSQL de la pila

[English](../../adr/0043-simulator-state.md) <!-- source: sha256 aceedda80c70197f -->

- Estado: aceptada; modificada por [ADR 67](0067-the-simulated-bank.md), [ADR 69](0069-partial-returns-in-the-simulated-rail.md), [ADR 82](0082-webhook-test-receiver-in-the-simulator.md) y
  [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El simulador guarda los participantes, el directorio de llaves, las transferencias, las devoluciones, las posiciones y
los interruptores de las fallas simuladas, y todo eso debe sobrevivir a un reinicio de la pila. La pila no suma ningún
contenedor nuevo ni ninguna imagen base nueva, no publica ningún puerto nuevo, y el simulador no debe compartir
ninguna tabla con el libro mayor.

## Opciones consideradas

1. Solo en memoria.
2. Una base de datos propia en el mismo PostgreSQL, creada al arrancar.
3. Un esquema propio (`rail`) en la base de datos de la pila, que el simulador migra con su propio historial dentro.

## Decisión

La opción 3. El simulador migra el esquema `rail` con Flyway (`classpath:db/rail`, con la tabla del historial dentro
de `rail`), con independencia de las migraciones del libro mayor y de su numeración. Su código solo nombra tablas
`rail.`, y el código del libro mayor nunca nombra una. La base de datos hace cumplir lo que puede: una llave
activa una sola vez en todo el directorio; una transferencia que se liquida solo antes de su hora límite, según el
reloj de la base de datos en la sentencia que la liquida; un rechazo por tiempo solo después de la hora límite; una
transferencia que se resuelve una sola vez; una devolución que se escribe una sola vez, como mucho una liquidada por
transferencia y nunca por más de lo que la transferencia liquidó; posiciones que nunca quedan negativas en ninguno de
los dos lados.

## Consecuencias

- El estado del simulador sobrevive a `make down` y `make up`, junto con el del libro mayor.
- El rol local de la base de datos alcanza los dos esquemas; roles separados de mínimo privilegio, uno por servicio,
  mantendrían a cada uno en el suyo.
- Una base de datos aparte aislaría más a los dos, a costa de crearla por fuera de las migraciones.

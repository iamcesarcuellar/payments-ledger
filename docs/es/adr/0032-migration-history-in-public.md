# 32. El historial de las migraciones se queda en el esquema public

[English](../../adr/0032-migration-history-in-public.md) <!-- source: sha256 cf05081886f5e55f -->

- Estado: aceptada; modificada por [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Flyway guarda su tabla de historial en su esquema predeterminado y, sin configuración, ese esquema es el esquema actual
de la sesión. El usuario de la base de datos de la pila local se llama `ledger`, y la ruta de búsqueda predeterminada de
PostgreSQL es `"$user", public`. Las primeras migraciones corrieron antes de que existiera un esquema llamado `ledger`,
así que el historial quedó en `public`; cuando la migración V003 creó el esquema `ledger`, el esquema actual de cada
sesión nueva pasó a ser `ledger`, y la API se negó a arrancar: Flyway encontró un esquema que no estaba vacío y que no
tenía tabla de historial.

## Opciones consideradas

1. Decirle a Flyway qué esquema guarda su historial (`spring.flyway.default-schema: public`).
2. Fijar en `public` la ruta de búsqueda de cada conexión, en la URL de JDBC (`currentSchema=public`).
3. Cambiarle el nombre al usuario de la base de datos para que ya no coincida con un esquema.

## Decisión

La opción 1, en la configuración de la API, el único servicio que migra. Cada sentencia del código nombra su esquema,
así que la ruta de búsqueda de la sesión no decide nada más.

## Consecuencias

- La API vuelve a arrancar sobre una base de datos que una versión anterior migró, sin ningún cambio en la base de
  datos.
- Las sesiones todavía resuelven primero en `ledger` los nombres sin calificar; el código sigue calificando cada nombre.
- La opción 3 llega con los roles separados, de mínimo privilegio, de cada servicio, cuyos nombres no deberían coincidir
  con un esquema.

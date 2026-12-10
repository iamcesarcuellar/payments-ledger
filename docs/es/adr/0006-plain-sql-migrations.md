# 6. Migraciones de la base de datos en SQL simple, que la API ejecuta al arrancar

[English](../../adr/0006-plain-sql-migrations.md) <!-- source: sha256 251f1a6db04bfc7e -->

- Estado: aceptada; modificada por [ADR 173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md), [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md) y [ADR 191](0191-the-migration-is-a-step-of-its-own-in-the-chart.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El camino del dinero se apoya en lo que solo la base de datos puede garantizar: restricciones, tipos exactos, el
comportamiento de los bloqueos y, más adelante, tablas que rechazan UPDATE y DELETE. El esquema se debe poder
revisar como el SQL que PostgreSQL va a ejecutar, y se debe aplicar de la misma forma en un portátil, en el CI y en
un clúster.

## Opciones consideradas

1. Un esquema que Hibernate genera a partir de las entidades.
2. Change sets de Liquibase en XML o YAML.
3. Flyway con archivos de SQL simple. Su edición de código abierto es compatible con PostgreSQL 18 sin una
   cuenta de usuario.

## Decisión

La opción 3. Cada módulo de dominio lleva sus migraciones en `src/main/resources/db/migration`, numeradas en
una sola secuencia global (`V001__identity.sql`, ...), y cada módulo es dueño de un esquema de PostgreSQL
(`identity`, ...). `ledger-api` aplica las migraciones pendientes cuando arranca; el worker solo lee. Hibernate
nunca cambia el esquema (`ddl-auto: none`).

## Consecuencias

- El SQL que se revisa es exactamente lo que se ejecuta, con las restricciones incluidas.
- Una sola numeración para todos los módulos pide algo de cuidado cuando dos cambios llegan a la vez.
- Las migraciones solo van hacia adelante; un error se corrige con una migración nueva, nunca editando una vieja.

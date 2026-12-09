# 13. SQL explícito en el camino del dinero, Spring Data JPA para los datos administrativos

[English](../../adr/0013-explicit-sql-on-the-money-path.md) <!-- source: sha256 fb43c06099fcb9d6 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Miles de operaciones concurrentes van a leer y a bloquear las cuentas, los saldos, las reservas y los asientos.
Allí, que el resultado sea correcto depende de saber exactamente qué sentencias se ejecutan, en qué orden y con
qué bloqueos, y de restricciones que solo la base de datos puede hacer cumplir. Los datos de identidad (usuarios,
organizaciones, membresías) tienen poco volumen y se benefician de la comodidad de un mapeador de objetos.

## Opciones consideradas

1. Spring Data JPA en todas partes, con bloqueos pesimistas y consultas nativas donde haga falta.
2. jOOQ, que genera SQL tipado a partir del esquema.
3. SQL simple a través del `JdbcClient` de Spring en el camino del dinero, y Spring Data JPA para los módulos
   administrativos.

## Decisión

La opción 3. El módulo de cuentas, el primero en el camino del dinero, y cada módulo que viene después y que
mueve o guarda dinero (libro mayor, pagos, dispersiones, tarifas, conciliación) escriben su SQL a mano con
`JdbcClient`: transacciones cortas, bloqueos `FOR UPDATE` y `FOR SHARE` explícitos, tomados en un orden fijo (el
padre antes que su hijo), y nada se carga ni se vuelca a espaldas del código. El módulo de identidad conserva JPA.
Los dos comparten un `DataSource` y un gestor de transacciones, así que una escritura de JPA y una de JDBC se
pueden confirmar juntas; JPA vuelca sus cambios antes de que otros módulos escriban en la misma transacción.

## Consecuencias

- Cada sentencia se puede revisar como el SQL que ejecuta PostgreSQL, y aparece tal cual en los spans de JDBC.
- El mapeo de las filas se escribe a mano; una columna que se agrega a una tabla obliga a actualizar su mapeador.
- Ningún paso de generación de código y ninguna dependencia más: `JdbcClient` viene con Spring Framework.
- Donde el código de JPA publica algo a lo que reacciona un módulo de SQL en la misma transacción, JPA debe volcar
  primero sus cambios (ver el ADR 16).

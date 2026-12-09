# 152. PostgreSQL 19 espera hasta después de la primera versión

[English](../../adr/0152-postgresql-19-waits-until-after-the-first-version.md) <!-- source: sha256 7f775215e4146508 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El producto corre sobre PostgreSQL 18, fijado en el archivo de compose y en las imágenes que usan las pruebas.
PostgreSQL 19, una versión mayor nueva, salió mientras se construía el producto. Una versión mayor no lee los archivos
de datos de la anterior: pasarse a ella significa volcar y restaurar, o correr una herramienta de actualización contra
los datos detenidos, en cada base de datos que ya existe, incluida la de cada desarrollador.

## Opciones consideradas

1. Pasar a PostgreSQL 19 antes de la primera versión.
2. Quedarse en PostgreSQL 18, con sus versiones menores, hasta que salga la primera versión, y planear el paso después
   de ella.

## Decisión

La opción 2. Las versiones menores de PostgreSQL 18 se toman a medida que salen, como se actualiza cualquier imagen
fijada. El paso a 19 se considera después de la versión 1.0.0, con su propio procedimiento para los datos existentes.

## Consecuencias

- La primera versión sale sobre una versión mayor con un historial conocido y sus correcciones de seguridad.
- Las funcionalidades nuevas de PostgreSQL 19 no se usan.
- Cuando se dé el paso, necesita un procedimiento escrito para las bases de datos existentes y una corrida de todas
  las pruebas contra 19.

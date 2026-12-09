# 12. Datos de demostración sintéticos cargados con un script de SQL idempotente

[English](../../adr/0012-demo-data.md) <!-- source: sha256 c9c03960411fe57d -->

- Estado: reemplazada por [ADR 17](0017-demo-data-through-the-api.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una pila local necesita personas y organizaciones con las cuales iniciar sesión. Su carga se debe poder repetir sin
duplicados, no debe ir dentro de los servicios, y cada parte de ella debe verse sintética.

## Opciones consideradas

1. Un hook de arranque en la API que crea los datos cuando se activa un parámetro.
2. Llamadas a la API pública desde un script.
3. Un script de SQL con identificadores fijos y `ON CONFLICT DO NOTHING`, que se corre con `make demo`.

## Decisión

La opción 3: `deploy/local/demo-data.sql`, que se corre con `psql` en el contenedor de PostgreSQL después de que
la API haya aplicado sus migraciones. Los usuarios tienen un hash bcrypt precalculado de la contraseña de
demostración. Los datos que deben respetar las invariantes del libro mayor (asientos, saldos) se crearán, en
cambio, a través de la API, para que se les apliquen las mismas reglas que a todo lo demás.

## Consecuencias

- `make demo` se puede correr cuantas veces se quiera y nunca duplica una fila.
- El script depende del esquema y cambia con él.
- La contraseña de demostración es pública a propósito; el panel dice que el entorno tiene datos sintéticos.

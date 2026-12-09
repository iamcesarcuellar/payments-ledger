# 17. Datos de demostración: las personas por SQL, todo lo que tiene reglas del libro mayor a través de la API

[English](../../adr/0017-demo-data-through-the-api.md) <!-- source: sha256 3d2436f812a17ac1 -->

- Estado: reemplazada por [ADR 20](0020-demo-data-loader-in-a-container.md); reemplaza [ADR 12](0012-demo-data.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 12 cargaba los usuarios, las organizaciones y las membresías de demostración con un script de SQL
idempotente, y preveía que los datos con reglas del libro mayor pasarían por la API. Ahora las organizaciones
tienen esas reglas: cada una recibe su plan de cuentas en la transacción que la crea, y las billeteras crean
cuentas del libro mayor. Una organización insertada por SQL no tendría plan.

## Opciones consideradas

1. Seguir insertando las organizaciones por SQL y escribir también por SQL sus planes y sus billeteras.
2. Crear todo a través de la API, incluidos los usuarios.
3. Dejar SQL solo para las personas, y crear las organizaciones, los miembros y las billeteras a través de la API.

## Decisión

La opción 3. `deploy/local/demo-data.sql` inserta los cuatro usuarios de demostración con identificadores fijos
y el hash precalculado de la contraseña de demostración, como antes. Luego, `deploy/local/demo-data.sh` inicia
sesión como el propietario de demostración y, a través de la dirección del panel, crea las dos organizaciones,
agrega a los miembros y crea las billeteras. Los usuarios se quedan en SQL porque registrarse a través de la API
le daría a cada uno una organización propia. Cada paso se puede repetir sin riesgo: las organizaciones se buscan
por nombre, y los conflictos propios de la API (`already-a-member`, `wallet-already-exists`) significan que el dato
ya existe.

## Consecuencias

- Las organizaciones y las billeteras de demostración cumplen exactamente las reglas que cumple todo programa
  cliente.
- `make demo` necesita `curl` y `jq` además de Docker.
- Las organizaciones de demostración creadas en una base de datos nueva tienen identificadores aleatorios en lugar
  de fijos.

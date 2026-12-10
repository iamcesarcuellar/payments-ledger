# 20. Datos de demostración cargados por un script sin dependencias en un contenedor de un solo uso

[English](../../adr/0020-demo-data-loader-in-a-container.md) <!-- source: sha256 c07b579980acfc14 -->

- Estado: aceptada; reemplaza [ADR 17](0017-demo-data-through-the-api.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 17 creaba las organizaciones, los miembros y las billeteras de demostración por la API, con un script de shell
que necesitaba `curl` y `jq` en la máquina de quien corriera `make demo`. Quien clone el repositorio debería necesitar
Docker y `make`, nada más. Ahora la demostración también registra asientos, que no se deben duplicar cuando
`make demo` corre otra vez.

## Opciones consideradas

1. Conservar el script de shell y documentar `curl` y `jq` como requisitos.
2. Una imagen propia para el cargador, construida a partir de un Dockerfile nuevo.
3. Un script de Node simple, sin paquetes, que corre en un servicio de un solo uso sobre la imagen de Node ya fijada
   en `compose.yaml`.

## Decisión

Opción 3. `deploy/local/demo-data.mjs` usa solo lo que trae Node (`fetch`, un pequeño almacén de cookies). El
servicio `demo` está detrás del perfil `demo`, no publica ningún puerto, tiene un límite de memoria y ninguna política
de reinicio, monta el script de solo lectura y corre como el usuario sin privilegios de la imagen; `make demo` lo
corre con `docker compose run --rm` después de cargar a las personas por SQL, como antes. Inicia sesión como el
propietario de la demostración y trabaja a través de la dirección del panel dentro de la red de compose, como lo hace
un navegador.

Cada paso sigue siendo seguro de repetir: las organizaciones se encuentran por su nombre, los miembros y las
billeteras que ya existen responden 409, y cada asiento de la demostración lleva una clave de idempotencia fija y se
omite cuando ya existe un asiento con su descripción (las claves se respetan durante un día; las descripciones
permanecen).

## Consecuencias

- `make demo` solo necesita Docker y `make`, y no se construye ninguna imagen para él.
- El cargador sigue cada regla de la API, la idempotencia incluida, como cualquier otro programa cliente.
- Volver a correr `make demo` dentro de un día no provoca ni una sola repetición: las descripciones se encuentran
  primero.

# 301. La versión es un solo número, escrito por un solo comando

[English](../../adr/0301-the-version-is-one-number-written-by-one-command.md) <!-- source: sha256 99b40f1b5ecddcf5 -->

- Estado: aceptada
- Fecha: 10 de diciembre de 2026

## Contexto

La versión del producto estaba escrita en varios sitios, cada uno a mano: `0.1.0-SNAPSHOT` en el pom raíz del backend y
en el padre de cada uno de sus módulos, `0.1.0` en el `package.json` del panel y en el `version` y el `appVersion` del
chart. El documento de la API decía `v1`, la versión de sus rutas, no la del producto. Las imágenes toman la suya de
`LEDGER_VERSION`, que solo da la publicación de una versión
([ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)). Las pruebas del chart esperaban el tag
`0.1.0` en las imágenes, y el repositorio no tenía archivo de citas. Nada mantenía de acuerdo esos sitios: una
versión podía publicarse con uno de ellos atrasado.

## Opciones consideradas

1. Cada sitio a mano en cada versión, con una lista de los sitios en los documentos.
2. El comando propio de cada herramienta: el de Maven para los poms, el del gestor de paquetes para el panel, y el chart
   a mano. Tres comandos, uno de ellos fácil de olvidar, y el documento de la API sigue diciendo `v1`.
3. Un solo comando que escribe la versión en cada sitio, el documento de la API tomado de la construcción de la API, y
   una comprobación de `make lint` que falla mientras un sitio lleve otro número; la publicación rechaza un tag cuyo
   commit lleve otra versión.

## Decisión

La opción 3. `make version VERSION=<major.minor.patch>` escribe la versión en el pom raíz del backend y en el padre de
cada módulo, en el `package.json` del panel, en el `version` y el `appVersion` del chart, y en `CITATION.cff`
(`deploy/docs/version.mjs`); después `make openapi` escribe el documento de la API desde una API construida con ella, y
`make api-reference` su copia en español. La API lee la versión de su configuración, `spring.application.version`, que
Maven escribe con la versión del proyecto cuando construye; una aplicación que arranca sin esa configuración, como la de
las pruebas, dice `unreleased`, como lo dice una imagen construida sin versión.

La comprobación `version` de `make lint` falla con cada sitio que lleve otra versión que el pom raíz del backend, y
`release.yml` corre la misma comprobación con la versión de su tag antes de construir nada. Las pruebas del chart le dan
al chart números propios, así que no cambian de una versión a la siguiente. El chart que Terraform instala para los
brókeres conserva su propio número: no es el producto.

## Consecuencias

- Una versión se escribe una vez, y una que no quede escrita en todas partes hace fallar `make lint` y el análisis
  estático del CI.
- El documento de la API lleva la versión del producto, y sus rutas conservan `/api/v1`: un cliente reconoce un cambio
  incompatible de la API por su ruta ([qué cambia dentro de /api/v1](../api/README.md#qué-cambia-dentro-de-apiv1)), y
  una versión publicada por el documento. El cambio de la versión del documento no es incompatible:
  `make test-contracts` no reporta ninguno.
- La etiqueta `org.opencontainers.image.version` de las imágenes sigue saliendo de `LEDGER_VERSION`: `unreleased` en una
  construcción local, la versión del tag en la publicación, que se niega a publicar cuando el repositorio lleva otra.
- Los ejemplos de las pruebas del chart que dan un tag propio, como `0.1.0`, lo conservan: es un valor que da la
  prueba, no la versión del producto.

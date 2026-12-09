# 145. Los esquemas oficiales de ISO 20022 se descargan cuando corre la comprobación, nunca se copian

[English](../../adr/0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md) <!-- source: sha256 1ea048afd8072527 -->

- Estado: aceptada; modificada por [ADR 153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md)
- Fecha: 1 de diciembre de 2026

## Contexto

Los mensajes del riel simulado (pacs.008, pacs.002, pacs.004, pacs.028), los archivos del banco simulado (pain.001,
pain.002, camt.054) y el archivo de liquidación (camt.053) siguen la estructura de ISO 20022 en sus versiones exactas.
El ADR 39 estableció que la licencia de los esquemas permite usarlos para validar pero no redistribuirlos, así que no
pueden vivir en el repositorio ni en una imagen. El archivo oficial es un sitio de un tercero: puede ser lento,
cambiar sus direcciones o rechazar las descargas automáticas.

## Opciones consideradas

1. Copiar los esquemas al repositorio.
2. Validar contra un espejo de terceros de los esquemas.
3. Descargar los esquemas oficiales cuando corre la comprobación, a la carpeta de compilación de las pruebas, o
   tomarlos de una carpeta fuera del repositorio que una persona llenó desde el archivo oficial.

## Decisión

La opción 3, que se corre con `make test-iso20022`. La comprobación escribe un ejemplo de cada mensaje con el código
que lo escribe en los servicios (dos donde un escritor tiene otra rama, como aceptado y rechazado), y valida cada uno
con el validador del JDK contra el esquema de su versión exacta, con el acceso externo cerrado. Cada ejemplo queda en
la carpeta de compilación. `ISO20022_SCHEMAS=<folder>` toma los esquemas de una carpeta fuera del repositorio en
lugar de descargarlos; una carpeta dentro de él se rechaza.

Como depende del sitio de un tercero, la comprobación no es parte de `make test` y main no la exige: el CI la corre en
un flujo propio, a mano, mientras ese sitio rechace las descargas automáticas (ADR 150).

## Consecuencias

- Los esquemas nunca entran al repositorio ni a una imagen.
- Cuando el archivo oficial rechaza la descarga, la comprobación falla y lo dice, con lo que respondió el sitio y cómo
  validar con esquemas descargados a mano; nunca pasa sin validar.
- Cuando se tomó esta decisión, el archivo oficial respondía 403 a las solicitudes automáticas, así que la descarga no
  se pudo completar y los ejemplos todavía no se han validado contra los archivos oficiales. La comprobación tampoco
  sabe aún la dirección de cada esquema dentro del archivo; una vez descargados a mano los esquemas, sus direcciones
  se pueden anotar en la comprobación.

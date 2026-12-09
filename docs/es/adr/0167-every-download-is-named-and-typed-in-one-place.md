# 167. Cada descarga recibe su nombre y su tipo en un solo lugar

[English](../../adr/0167-every-download-is-named-and-typed-in-one-place.md) <!-- source: sha256 7176eb3663013951 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

La API sirve los reportes como CSV, y los lotes de dispersiones y los archivos de la conciliación como XML;
el simulador sirve sus archivos de liquidación y sus archivos bancarios. Cada controlador escribía su propio
`Content-Disposition`, a partir de valores como el código de una cuenta, una fecha o el identificador de un mensaje, y
algunas respuestas no tenían ni `nosniff` ni una regla para las cachés. El panel guardaba un archivo con el nombre que
diera el encabezado. Un nombre con una carpeta dentro, una comilla o un salto de línea podía poner un archivo en otro
lugar del disco de la persona, o falsificar un encabezado; un navegador podía adivinar que un archivo sin un tipo fijo
era una página.

## Opciones consideradas

1. Corregir cada controlador.
2. Una sola clase, `Downloads`, por la que sale cada archivo: con un tipo de contenido que determina la operación,
   como adjunto, con un nombre recortado a letras, dígitos, puntos, guiones y guiones bajos
   (120 caracteres como mucho, nunca oculto, nunca vacío), con `nosniff` y `no-store`; y una prueba que falla cuando
   cualquier otra clase le pone nombre a una descarga.

## Decisión

Opción 2. Ningún nombre viene de la solicitud tal como se envió: el servicio lo arma con sus propios valores y lo
recorta. El panel recorta de la misma forma el nombre que recibe antes de guardar el archivo, así que un encabezado
que llegó por otro camino sigue sin nombrar nada más que un archivo.

## Consecuencias

- Un nombre pierde cualquier otro carácter (un espacio se vuelve un guion); el contenido de los archivos no cambia.
- `DownloadsTest` comprueba los nombres, los cuatro tipos de archivo que sirve la API y la regla de que solo
  `Downloads` le pone nombre a uno; `web/src/lib/file-name.test.ts` comprueba el lado del panel.

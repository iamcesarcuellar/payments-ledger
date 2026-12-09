# 166. En un CSV, un texto que empieza como una fórmula se escribe como texto

[English](../../adr/0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) <!-- source: sha256 751c14f10fc819b3 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El extracto, el balance de prueba y la liquidación del comercio salen como archivos CSV, que la gente abre en una hoja
de cálculo. Algunos de sus textos vienen de los programas cliente: el nombre de un titular, una descripción, una
referencia. Una hoja de cálculo toma por una fórmula una celda que empieza con `=`, `+`, `-` o `@`, y en algunos
programas con un tabulador o un retorno de carro, y la ejecuta cuando se abre el archivo: un nombre como
`=HYPERLINK("http://…")` se vuelve un enlace que envía datos afuera, y los programas más viejos ejecutan comandos.

## Opciones consideradas

1. Dejar los archivos como están y advertirlo en la guía.
2. Rechazar esos nombres cuando se escriben.
3. Poner cada texto entre comillas: las hojas de cálculo leen de todos modos un campo entre comillas como una fórmula.
4. Escribir un apóstrofo antes de un texto que empieza con uno de esos caracteres, como las propias hojas de cálculo
   conservan una celda como texto.

## Decisión

Opción 4, en la única clase que escribe todos los CSV, `Csv`. Solo se neutralizan los textos: un número, un instante o
un identificador lo escribe su propio formateador y nunca pasa por el camino de los textos, así que un monto negativo
conserva su signo menos y sigue siendo un número. Rechazar los nombres (opción 2) rechazaría nombres legítimos,
como el de una tienda llamada `-Outlet`, y no cubriría los datos que vienen de otra parte.

## Consecuencias

- Un nombre que empieza con uno de esos caracteres se muestra con un apóstrofo antes: una hoja de cálculo lo oculta en
  la celda; un programa que lee el archivo como datos lo ve, y quita un apóstrofo inicial para recuperar el texto.
- Las respuestas JSON de la API conservan cada texto tal como es.
- `DownloadsTest` escribe fórmulas con `Csv` y con un balance de prueba cuya cuenta tiene por nombre una fórmula, y
  comprueba que los textos salen neutralizados mientras los montos siguen siendo números.

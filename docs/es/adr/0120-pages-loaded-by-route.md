# 120. Cada página del panel se carga la primera vez que se visita

[English](../../adr/0120-pages-loaded-by-route.md) <!-- source: sha256 35542005002cc61b -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El panel se compilaba en un solo archivo de JavaScript: quien lo abría descargaba cada pantalla, incluida la del
simulador, antes de ver la primera.

## Opciones consideradas

1. Mantener un solo archivo.
2. Dividirlo a mano en unos pocos grupos de páginas.
3. Dejar que cada ruta cargue su página la primera vez que se visita, con las rutas de carga diferida del router,
   para que el empaquetador haga un archivo por página.

## Decisión

La opción 3. El router declara cada página como una ruta de carga diferida; lo que necesita el arranque (el shell,
la sesión, la organización activa, las traducciones, el router y el cliente de consultas) se queda en el archivo de
entrada. Mientras una página carga, el shell muestra que está cargando; la primera página de una visita muestra el
estado de carga compartido. Medido en el contenedor de compilación del panel (el propio reporte de la compilación
de cada archivo, antes y después de este cambio):

| | Archivos de JavaScript cargados al arrancar | Tamaño | Gzip |
| --- | --- | --- | --- |
| Antes | 1 (`index`) | 1.002,29 kB | 267,35 kB |
| Después | 4 (`index`, `queries`, `useTranslation` y el runtime del empaquetador) | 686,57 kB | 215,94 kB |

Cada página es un archivo propio: son 34 (el del simulador, de 50,09 kB, se carga solo cuando se visita); en
total, 93 archivos de JavaScript.

## Consecuencias

- El arranque ya no trae el simulador ni una pantalla que nadie abrió.
- Lo que cuesta: la primera visita a una página espera su archivo; las traducciones de cada pantalla siguen en el
  archivo de entrada, y son la mayor parte de lo que pesa.

# 73. El archivo de un lote se descarga con el permiso que cierra los lotes

[English](../../adr/0073-batch-files-need-the-close-permission.md) <!-- source: sha256 cee32d832a4ee578 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El archivo de un lote lleva los nombres, los documentos de identidad y los números de cuenta bancaria de los titulares.
Cualquiera que pudiera ver las dispersiones, incluido el rol de observador, podía descargarlo.

## Opciones consideradas

1. Un permiso propio para el archivo.
2. El permiso que cierra los lotes, `payout.batches.close`, que tienen los propietarios y los administradores.

## Decisión

La opción 2. Descargar el archivo de un lote pide `payout.batches.close`; ver los lotes y sus huellas sigue pidiendo
`payouts.view`. El panel ofrece la descarga solo a quienes lo tienen.

## Consecuencias

- Los operadores y los observadores ya no leen en los archivos los documentos y los números de cuenta de los titulares.
- Lo que cuesta: un permiso ahora significa dos cosas; un rol que deba cerrar lotes pero no leer archivos necesitaría
  un permiso propio.

# 47. El panel llega al simulador por su propio origen y dibuja él mismo los códigos QR

[English](../../adr/0047-panel-and-simulator.md) <!-- source: sha256 e8e25c846c586c81 -->

- Estado: aceptada; modificada por [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md) y [ADR 247](0247-the-way-in-is-a-network-load-balancer.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El panel recibe dos funciones que no son de la API del libro mayor: una sección Simulador que maneja el riel simulado
(envía pagos desde su participante externo, enciende y apaga fallas simuladas, sigue las transferencias), y la imagen
de los códigos QR de una billetera, cuyo contenido entrega el libro mayor.

## Opciones consideradas

1. Llamar al simulador en su propio puerto desde el navegador, con CORS.
2. Reenviar `/simulator/api` por el servidor web del panel, como ya se hace con `/api`.
3. Hacer de la API del libro mayor un proxy del simulador.

Para la imagen: generarla en el servidor, o dibujarla en el navegador con una librería pequeña.

## Decisión

La opción 2: nginx reenvía `/simulator/api/` al `/api/` del simulador (nunca a los endpoints `/rail` de sus
participantes), así que el panel se queda en un solo origen y la API del libro mayor no sabe nada de las herramientas
del simulador. La sección se marca como un riel simulado con datos sintéticos, solo para uso local. Las imágenes de
los códigos QR se dibujan en el navegador con `uqr` (MIT, sin dependencias) como un solo trazado SVG; el libro mayor
devuelve solo el contenido.

## Consecuencias

- Sin CORS, sin un segundo origen, y la API del simulador queda fuera de la del libro mayor.
- Quien llega al panel llega a la API del simulador, que no tiene autenticación: aceptable solo para una herramienta
  local.
- Una dependencia pequeña en el panel, fijada con exactitud, como las demás.

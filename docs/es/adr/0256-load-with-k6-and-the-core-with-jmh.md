# 256. La carga con k6, y el núcleo con JMH

[English](../../adr/0256-load-with-k6-and-the-core-with-jmh.md) <!-- source: sha256 f982347a59612c1f -->

- Estado: aceptada; modificada por [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md)
- Fecha: 7 de diciembre de 2026

## Contexto

El producto dice que ningún saldo queda por debajo de lo que puede quedar y que cada evento tiene un efecto, sea cual sea
la carga. Los ensayos lo ponen bajo carga para comprobarlo, y ninguno dijo qué tan rápido responde, cuánto consume ni
qué cede primero. Eso pide una herramienta que envíe cada solicitud cuando le llega su momento, se hayan respondido o no
las anteriores, que anote cada una y que haga fallar una corrida frente a los objetivos propios del producto; y, para el
código dentro del proceso, una que mida llamadas de unos pocos microsegundos sin medir su propio ciclo.

## Opciones consideradas

1. Las cargas que ya tienen los ensayos: comprueban el producto, no guardan latencias y esperan cada respuesta antes de
   la solicitud siguiente, así que una respuesta lenta baja la carga que la habría mostrado.
2. Una herramienta de carga escrita aquí, en Node.
3. k6 para la carga, con scripts en JavaScript, y JMH para el código, la herramienta con la que OpenJDK se mide a sí
   mismo.
4. Un servicio de carga en la web: una cuenta de usuario, y resultados que salen de esta máquina.

## Decisión

La opción 3.

- **k6 2.4.0**, desde su imagen, fijada como todas las demás (`compose.yaml`, `x-base-images`), en un contenedor de la
  pila de pruebas; sus scripts están en `deploy/load`. Está bajo la AGPL 3.0 y corre al lado del producto, nunca dentro
  de él; su reporte anónimo de uso, encendido por defecto, está apagado (`K6_NO_USAGE_REPORT`).
- **Llegadas que no esperan ninguna respuesta** (los ejecutores arrival-rate de k6): una respuesta lenta se ve como una
  respuesta lenta.
- **JMH 1.37**, una librería de un módulo que solo compilan `make benchmarks` y `make lint` (ADR 259), bajo la GPL 2.0
  con la Classpath Exception: en ninguna imagen.
- **Todo lo demás, con lo que el repositorio ya tiene**: shell, y Node sin paquetes, en sus imágenes fijadas.

## Consecuencias

- Ninguna cuenta de usuario, ningún servicio y ningún dato que salga de la máquina.
- Una carga mide la máquina en la que corre: sus cifras son de un portátil, en un día, con lo demás que estaba corriendo
  (ADR 258).
- El CI corre una carga pequeña para mostrar que los comandos corren, y no mide nada (ADR 268).

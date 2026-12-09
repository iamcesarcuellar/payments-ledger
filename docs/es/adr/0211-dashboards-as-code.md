# 211. Los tableros como código

[English](../../adr/0211-dashboards-as-code.md) <!-- source: sha256 f7fcbb636f5c7184 -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Quien opera el producto necesita ver en una sola pantalla si está sano, y dónde se rompió cuando no lo está. Los
tableros armados a mano en la pantalla de Grafana viven en su base de datos: se pierden con el contenedor, cambian
de una máquina a otra y nadie los revisa. Un panel también puede no mostrar nada durante meses porque la consulta
nombra una métrica a la que le cambiaron el nombre, y nadie lo nota hasta el día en que se necesita.

## Opciones consideradas

1. Armarlos en Grafana y exportarlos de vez en cuando.
2. Escribirlos como JSON en el repositorio, aprovisionados por Grafana al arrancar, de solo lectura, y comprobados de
   forma mecánica contra una pila en marcha.
3. Generarlos desde código (una librería de paneles).

## Decisión

La opción 2. Seis tableros en `deploy/observability/grafana/dashboards`, en la carpeta *Payments ledger* de Grafana,
y cada uno responde una pregunta:

| Tablero | Su pregunta |
|---|---|
| Ledger overview | ¿Está sano? Los objetivos, el presupuesto que queda y qué tan rápido se consume, las alertas disparadas, el peor estado de cada parte. |
| Money path | ¿Funcionan las operaciones que mueven dinero, y son rápidas? Por ruta y estado, con su latencia y sus exemplars. |
| Events | ¿Llegan los hechos a sus lectores? La bandeja de salida, Kafka como lo ven los consumidores, el atraso, los reintentos, las fallas y la demora de cada consumidor, la proyección. |
| Background work | ¿Corre y va al día el trabajo que corre por sí solo? El estado de cada trabajo de fondo, lo que espera y por cuánto tiempo, las invariantes. |
| Dependencies | ¿Cómo están la base de datos y Kafka? Los pools, las sentencias, las llamadas al riel y al banco simulados. |
| Processes | ¿Cómo está cada proceso? Memoria, recolección de basura, procesador, hilos, archivos y registros, por servicio e instancia. |

Grafana los aprovisiona desde los archivos cuando arranca, sin ningún paso a mano, y no deja guardar ningún cambio: una
persona puede explorar y cambiar un panel en la pantalla, y el cambio se pierde con la página. El repositorio es la
única copia. El tablero de resumen es la página de inicio de Grafana.

`deploy/test/dashboards.mjs` es la comprobación mecánica, que corren, contra el propio contenedor de observabilidad
de la pila, `make test-stack` después de las pruebas de la pila y `make
test-dashboards` después de la carga de la demostración: cada tablero se sirve; cada panel tiene un título, una
descripción y una unidad; cada consulta se puede analizar en Prometheus, nombra solo métricas, etiquetas y valores de
una etiqueta que Prometheus tiene, y responde con datos a través de Grafana. Justo después de la carga de la
demostración, una serie aparece solo con la siguiente exportación de su servicio, una tasa solo después de dos, y una
serie grabada con la siguiente evaluación de Prometheus: la comprobación pregunta otra vez cada cinco segundos hasta
que cada consulta se cumple, durante tres minutos como mucho, y luego falla nombrando lo que no llegó. No mira ninguna
imagen.

La opción 1 se aparta del repositorio con la primera edición. La opción 3 agrega una herramienta y un lenguaje para
seis archivos.

## Consecuencias

- Una métrica a la que se le cambia el nombre en el código hace fallar la comprobación de los paneles que la leen,
  en el mismo cambio.
- Un panel cuyos datos llegan solo durante una falla (las alertas disparadas, un evento fallido) los cuenta con
  `or vector(0)`, así que muestra cero, no «no data», en una pila sana; la comprobación aun así exige que existan el
  nombre y las etiquetas de la métrica.
- Los tableros leen solo Prometheus; a las trazas y a los registros se llega desde ellos a través de los exemplars y
  del Explore de Grafana.

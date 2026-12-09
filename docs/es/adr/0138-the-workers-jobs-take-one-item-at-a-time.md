# 138. Los trabajos del worker toman lo que espera de uno en uno

[English](../../adr/0138-the-workers-jobs-take-one-item-at-a-time.md) <!-- source: sha256 135fc03eee4cf2b6 -->

- Estado: aceptada; modifica [ADR 40](0040-payment-keys-and-holder-documents.md) y [ADR 62](0062-files-through-an-outbox-and-a-status-query.md)
- Fecha: 28 de noviembre de 2026

## Contexto

La mayoría de los trabajos del worker ya tomaban sus organizaciones o sus filas de una en una: la que fallaba se
registraba y la siguiente seguía (el de los sellos, el del corte de los lotes, el de la conciliación, el que lee el
buzón, los que resuelven los pagos, las devoluciones y los reembolsos pendientes). Dos no lo hacían. El intercambio con
el banco (ADR 62) detenía un paso en el primer lote, organización o archivo que fallara con un error propio, y el
trabajo de las llaves pendientes (ADR 40) se detenía en la primera llave. Los dos empiezan cada corrida por las filas
más antiguas, así que una que falla siempre detenía cada corrida antes de las demás.

El intercambio también enviaba los lotes cerrados del más antiguo al más nuevo, por identificador, un número acotado
por corrida: una vez que el banco rechazaba de forma definitiva tantos lotes como ese límite, ningún lote más nuevo se
enviaría nunca.

## Opciones consideradas

1. Dejar los trabajos como estaban: quien opera el producto corrige la fila que bloquea a las demás.
2. Tomar cada ítem por separado, y enviar primero los lotes que nunca se intentaron, y luego el que se intentó hace más
   tiempo.
3. Además, pasar a un estado propio un lote que el banco sigue rechazando, después de cierto número de intentos.

## Decisión

Opción 2. Cada paso del intercambio y el trabajo de las llaves pendientes intentan cada ítem por separado: el que falla
con un error propio se registra como un error y se deja para la corrida siguiente, y el paso sigue con el ítem
siguiente. Un lote cuyo envío falló así queda anotado como un intento (`failed: the worker could not send the file`,
contado bajo el resultado `failed`), como uno que el banco rechazó o no respondió. Los lotes que esperan su envío van en
el orden de su último intento, primero los que nunca se intentaron.

La opción 3 cambia los estados del lote y sus eventos: un lote rechazado de forma definitiva se queda cerrado y se
vuelve a intentar en su turno, y el medidor de la acumulación, sus intentos y su último error lo muestran.

## Consecuencias

- Un lote, una organización, un archivo o una llave que falla no detiene a los demás, ni en esta corrida ni en las
  siguientes.
- Un lote que el banco sigue rechazando se vuelve a intentar después de cada uno más nuevo, nunca antes.
- Los trabajos que resuelven los pagos, las devoluciones y los reembolsos pendientes, y el trabajo de las llaves
  pendientes, siguen tomando primero las filas más antiguas, y los archivos recibidos del banco van en orden de
  organización: con más filas atascadas para siempre de las que toma una corrida, las más nuevas esperarían. No tienen
  una columna de su última revisión; bajo carga se mide si hace falta una.

# 62. Archivos por la bandeja de salida del banco, leída por cursor, y una consulta de estado; no avisos del banco

[English](../../adr/0062-files-through-an-outbox-and-a-status-query.md) <!-- source: sha256 e29289584ed363b2 -->

- Estado: aceptada; modificada por [ADR 138](0138-the-workers-jobs-take-one-item-at-a-time.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Un lote va al banco como un archivo; el banco responde, un día después, con archivos propios: un reporte de estado por
lote y avisos de las dispersiones que devuelve después de pagarlas. El libro mayor debe enviar cada lote hasta que el
banco lo tenga, aplicar cada respuesta una sola vez, sobrevivir a una caída entre tomar un archivo y aplicarlo, y
recuperar una respuesta que el banco nunca publicó.

## Opciones consideradas

1. El banco llama al libro mayor con cada respuesta, como el riel entrega sus mensajes.
2. El libro mayor sube cada archivo y lee la bandeja de salida del banco desde un cursor; cuando falta una respuesta,
   pregunta por el lote.
3. El libro mayor pregunta por cada dispersión por separado.

## Decisión

La opción 2, con cada solicitud y cada respuesta firmadas (ADR 42, 67), todo a cargo del worker, por fuera de cualquier
transacción mientras se le pregunta al banco.

- **Enviar.** El worker sube el archivo de cada lote cerrado; el lote y sus dispersiones pasan a enviados cuando el
  banco acusa recibo del archivo. Una subida fallida se envía otra vez con los mismos bytes, y el banco la responde
  igual (recibe cada mensaje una sola vez).
- **Tomar.** Para cada organización, el worker lee la bandeja de salida después de su cursor, descarga cada archivo,
  comprueba su SHA-256 y lo guarda completo, y mueve el cursor más allá de él en la misma transacción. El banco numera
  la bandeja de salida de cada cliente bajo el bloqueo de su cuenta, así que quien lee por cursor nunca se salta un
  archivo.
- **Aplicar.** Luego, cada archivo guardado se aplica una sola vez, transacción por transacción (ADR 64).
- **Preguntar.** Por un lote enviado hace más de `ledger.payouts.status-wait` (un minuto) y todavía sin respuesta, el
  worker le pregunta al banco cómo va, y vuelve a preguntar cada `status-interval` (30 segundos). Entonces el banco
  publica un reporte que había dejado sin publicar, y la siguiente lectura de la bandeja de salida lo toma.

## Consecuencias

- Ningún endpoint del libro mayor necesita que el banco pueda llegar a él, y tomar un archivo y aplicarlo son dos pasos
  que una caída no puede juntar ni perder.
- Las respuestas llegan dentro del intervalo del worker después de que el banco las publica.
- Por un lote que el banco tarda en responder se pregunta con regularidad hasta que tiene respuesta; el intervalo queda
  por ajustar bajo carga.
- La opción 1 necesitaría que el libro mayor aceptara un archivo completo en una sola solicitud y la respondiera a
  tiempo; la opción 3 multiplica las solicitudes por las dispersiones.

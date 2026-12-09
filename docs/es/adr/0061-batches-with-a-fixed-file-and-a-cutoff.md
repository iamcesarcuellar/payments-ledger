# 61. Lotes de dispersiones: un corte, un tamaño y un archivo que se genera una sola vez

[English](../../adr/0061-batches-with-a-fixed-file-and-a-cutoff.md) <!-- source: sha256 4b03b813ef035f51 -->

- Estado: aceptada; modificada por [ADR 72](0072-a-cut-batches-what-it-sees.md) y [ADR 114](0114-the-names-of-the-api.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Un riel por lotes paga lo que recibe en archivos, no un pago a la vez. El libro mayor debe decidir qué dispersiones van
en qué archivo, numerar los archivos y poder mostrar, meses después, exactamente los bytes que envió. Las dispersiones
se solicitan y se cancelan mientras un corte está en curso, y ninguna puede perderse, duplicarse ni enviarse cancelada.

## Opciones consideradas

1. Generar el archivo cada vez que se envía o se descarga, a partir de las dispersiones.
2. Generar el archivo una sola vez, cuando se hace el corte del lote, guardar sus bytes y su SHA-256, y enviar y servir
   esos.
3. Enviar cada dispersión al banco a medida que se solicita.

## Decisión

La opción 2.

- **El corte.** Un trabajo del worker hace el corte según una expresión cron en la hora de Colombia
  (`ledger.payouts.cutoff`, de forma predeterminada de lunes a viernes a las 15:00), y un miembro con
  `payout.batches.close` cierra el lote de inmediato (`POST /api/v1/payout-batches`). Los dos son el mismo corte.
- **Lo que hace el corte.** Toma las dispersiones solicitadas de la organización, las que se solicitaron hasta el
  momento en que empezó el corte, en orden de llegada, hasta el tamaño de un lote (`ledger.payouts.batch-size`, 500);
  las demás van en otros lotes del mismo corte. Cada lote es una transacción corta que bloquea el contador de lotes de la
  organización y luego las dispersiones que toma, en el orden de su identificador (ADR 66): a una dispersión que se está
  cancelando se la espera, y queda por fuera, cancelada; y una que se solicitó después de que empezó el corte espera al
  siguiente. Si no hay nada solicitado, no se arma ningún lote. Los lotes se numeran 1, 2, 3 dentro de la organización.
- **El archivo** se genera únicamente a partir del lote (ADR 67): su conteo y su suma de control y, por cada dispersión,
  su identificador, su monto y su cuenta de destino. Sus bytes y su SHA-256 se escriben con el lote; una restricción
  en la base de datos ata los dos, y una restricción diferida ata el conteo y la suma del lote a sus dispersiones.
  Descargarlo siempre da los mismos bytes, con un encabezado `Repr-Digest`.

## Consecuencias

- Lo que se envió se puede mostrar y comprobar, byte por byte, para siempre.
- Un corte nunca espera al banco: generar un archivo es un cálculo, y enviarlo es el paso siguiente del worker (ADR 62).
- El corte y el tamaño del lote son reglas de este producto, fijadas por parámetros, no normas de ningún banco.
- Guardar cada archivo cuesta sus bytes en la base de datos; un lote de 500 dispersiones queda muy por debajo de un
  megabyte.

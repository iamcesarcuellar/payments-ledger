# Después de que la base de datos vuelve atrás

[English](../../operations/restore.md) <!-- source: sha256 cb8bf5a0e7872aff -->

Una base de datos que se restaura a un momento anterior, después de un error, queda detrás de Kafka, del riel, del
banco y de los receptores de los webhooks: ellos conservan lo que pasó desde entonces. Esta página dice qué efecto
tiene eso, y qué debe hacer quien opera el producto. Se puso en práctica una vez, a pequeña escala, en la pila de la
prueba de carga, en un portátil (`make chaos-restore`, [ADR 269](../adr/0269-after-the-database-goes-back.md)).

## Lo que pasó

Una carga corrió durante un rato; en medio de ella, con los consumidores algunos eventos atrás, se tomó una
copia de la base de datos. Luego la base de datos volvió a la copia, y Kafka se quedó donde estaba.

<!-- figures: restore -->

| Qué | Antes | Al restaurar | Al reenviar | Después del procedimiento | Después de una reconstrucción |
| --- | --- | --- | --- | --- | --- |
| Asientos | 3.540 | 2.210 | 3.481 | 3.481 | 3.481 |
| Eventos | 8.309 | 5.104 | 7.931 | 7.935 | 7.935 |
| Sellos | 62 | 35 | 65 | 69 | 69 |
| Pagos entrantes | 333 | 185 | 195 | 195 | 195 |
| Líneas sin su movimiento | 0 | 94 | 94 | 0 | 0 |
| Movimientos sin su línea | 0 | 0 | 0 | 0 | 2.660 |
| Eventos sin publicar | 0 | 0 | 0 | 0 | 0 |
| Eventos publicados que un consumidor no ha aplicado | 0 | 197 | 197 | 0 | 0 |
| Webhooks recibidos de eventos que el libro mayor no tiene | 0 | 370 | 370 | 370 | 370 |
| Webhooks recibidos más de una vez | 0 | 0 | 11 | 11 | 23 |
| Transferencias liquidadas por el riel que el libro mayor no tiene | 0 | 148 | 148 | 148 | 148 |
| Invariantes que fallan | ninguno | projection-matches-ledger en 4 organizaciones | projection-matches-ledger en 4 organizaciones | ninguno | projection-matches-ledger en 4 organizaciones |

<!-- end figures -->

- **El libro mayor está entero.** La copia es un instante de la base de datos: en ella, cada asiento cuadra, y ningún
  saldo está por debajo de lo que puede estar.
- **Los programas cliente recuperan lo que se perdió**, si vuelven a pedirlo con las claves de idempotencia que habían
  usado: a lo que ya tiene, el libro mayor le da la respuesta que había dado, y lo demás lo hace otra vez. Los
  programas cliente habían recibido la respuesta de <!-- figure: restore/restore transfers -->1.401<!-- end -->
  transferencias, de las cuales, después de que volvieron a pedirlas,
  faltaban <!-- figure: restore/restore transfersMissing -->0<!-- end -->.
- **A los consumidores les faltan eventos.** Ya habían leído más allá de los que iban en camino hacia ellos en el
  momento de la copia, y Kafka no se los vuelve a dar. A la proyección de movimientos le faltan esos movimientos, y las
  invariantes lo dicen (`projection-matches-ledger`).
- **Kafka tiene eventos de lo que el libro mayor perdió.** Nadie los vuelve a leer, salvo que un consumidor se mueva
  hacia atrás, hasta antes de ellos, o que una proyección se reconstruya por relectura.
- **A los receptores de los webhooks se les avisó** de pagos y dispersiones que el libro mayor ya no tiene, y se les
  vuelve a avisar de algunos que sí tiene, con el mismo identificador de evento.
- **El riel liquidó transferencias que el libro mayor no conoce.** [La conciliación](../reconciliation.md) del día las
  encuentra: están en el archivo del riel, y faltan en el libro mayor.

## Qué hacer

<!-- given: 24 hours -->

Con la base de datos restaurada y la API arrancada, para que envíe lo que la copia aún tenía por enviar:

1. **Detén los workers.**
2. **Marca como aplicado lo que el libro mayor perdió**: cada evento que Kafka tiene desde un minuto antes de la copia
   en adelante, y que la bandeja de salida no tiene, en la bandeja de entrada de cada consumidor de su tópico. Así no
   tiene efecto, aunque se vuelva a leer. La bandeja de salida conserva sus eventos una semana: hazlo antes de que pase
   una.
3. **Mueve cada consumidor hacia atrás**, a un minuto antes de la copia, en todos sus tópicos (`kafka-consumer-groups.sh
   --reset-offsets --to-datetime`). Vuelve a leer lo que iba en camino; lo que ya había aplicado, su bandeja de entrada
   lo deja por fuera.
4. **Arranca los workers, con los trabajos de las dispersiones apagados** (`LEDGER_PAYOUTS_JOBS_ENABLED=false`). Un lote
   cortado después de la copia es uno que el libro mayor no tiene: sus dispersiones que la copia sí tiene se cortarían
   otra vez, en otro lote, y el banco las pagaría dos veces.
5. **Espera a que los consumidores se pongan al día, y evalúa las invariantes.** Todas se deben cumplir.
6. **Pídeles a los programas cliente que vuelvan a enviar** lo que se les respondió desde la copia, con las mismas
   claves de idempotencia, dentro de las 24 horas durante las que el libro mayor conserva una. Una clave de
   idempotencia más antigua que eso mueve su dinero otra vez: las de antes de la copia no se deben enviar.
   Después de eso, deja que cada programa cliente compare primero lo que tiene con lo que dice el libro mayor.
7. **Pregúntale al banco** qué lotes tomó desde la copia. En el libro mayor, por cada dispersión que el banco pagó en un
   lote que el libro mayor no tiene, cancela la dispersión si está ahí como solicitada, y saca su dinero con un asiento;
   luego deja que las dispersiones sigan.
8. **Concilia los días desde la copia**, y diles a los comercios qué webhooks hablan de lo que ya no está.

[deploy/chaos/restore.sh](../../../deploy/chaos/restore.sh) hace la parte de los eventos, los tres primeros y el quinto,
para su propia pila, donde se puede leer y de donde se puede tomar. En esa corrida marcó como
aplicados <!-- figure: restore/restore eventsMarked -->3.030<!-- end --> eventos; después, la proyección coincidía con el
libro mayor, ningún evento esperaba, y todas las invariantes se cumplían.

## Qué no hacer

**No reconstruyas una proyección por relectura.** Una reconstrucción vacía la bandeja de entrada de la proyección, con
sus marcas, y lee cada evento que Kafka tiene: vuelven los movimientos de lo que el libro mayor perdió, y las
invariantes no se cumplen. Eso es lo que muestra la última columna de la tabla. Sigue siendo un límite
([ADR 269](../adr/0269-after-the-database-goes-back.md);
[hoja de ruta](../roadmap.md#límites-conocidos-y-lo-que-los-levantaría)).

## Lo que no se puso en práctica

- La parte de las dispersiones del procedimiento: ningún lote fue al banco en esa corrida.
- Su orden: en esa corrida, los programas cliente volvieron a enviar antes de los tres primeros pasos, y no después del
  quinto.
- Una restauración de una base de datos administrada, una de días antes, y una copia tomada en medio de un cambio de
  versión.
- Qué pasa con [los sellos](../product.md#el-pasado-sellado) hechos desde la copia. Salieron como eventos, así que Kafka
  los tiene, y la cadena del libro mayor sigue desde la copia con otros de los mismos números.

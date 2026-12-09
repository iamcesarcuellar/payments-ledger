# La conciliación no se ejecuta

[English](../../../operations/runbooks/reconciliation-not-running.md) <!-- source: sha256 60ac8ef0905cd62c -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `ReconciliationNotRunning`

Gravedad: warning.

## Qué significa

Cada 30 segundos, el worker lee en el riel el buzón de archivos de liquidación de cada organización inscrita, guarda
cada archivo una vez, y concilia un archivo validado cuando el archivo anterior está conciliado y la copia del libro
mayor de la cuenta de compensación del riel está completa hasta el corte del archivo
([conciliación](../../reconciliation.md),
[ADR 90](../../adr/0090-settlement-files-through-a-mailbox-one-effect-each.md),
[ADR 92](../../adr/0092-matching-as-a-function-of-two-sets.md)). La salud del sistema sigue esto como el trabajo
`reconciliation-mailbox`, cuyos pendientes son los archivos validados que todavía no se han conciliado, cada uno en
espera desde que se guardó. Una corrida que no pudo leer el buzón de alguna organización, porque el riel no
respondió o la lectura falló, no termina bien: falla como `MailboxesUnread`
([ADR 220](../../adr/0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md)). La alerta se dispara cuando ese
trabajo lleva un minuto mal, y el trabajo también está mal cuando la conciliación no se mide
([cuándo está mal un trabajo](background-work.md#qué-significa)).

Mientras tanto, los archivos sin conciliar no abren ninguna diferencia, y el cuadre de la conciliación cuenta como en
tránsito lo que el libro mayor registró en la cuenta de compensación del riel después del corte del último archivo
conciliado y que todavía no se ha emparejado.

## Cómo se confirma

1. En el panel, la pantalla Salud del sistema (<http://127.0.0.1:8701/health>): el trabajo `reconciliation-mailbox`,
   su último éxito y su última falla, los archivos pendientes y desde cuándo, y los archivos que esperan al anterior.
2. En el panel, la sección Conciliación: cada archivo con su estado (Esperando el anterior, Validado, Rechazado,
   Conciliado), el motivo de un archivo rechazado en su página, y el cuadre de la conciliación.
3. `make events`: el consumidor `reconciliation-movements`, que lleva la copia del libro mayor, con su tópico de
   fallidos; su atraso y sus eventos fallidos están en la pantalla Salud del sistema.
4. En Explore, con Prometheus, el estado del trabajo (2 significa «mal») y lo que el cuadre de la conciliación deja
   sin explicar, que debe ser 0:

   ```
   max(ledger_health_state{part="job", name="reconciliation-mailbox"})
   ledger_reconciliation_unexplained
   ```

   Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Background work.
5. El simulador, que tiene los buzones del riel: `docker compose ps --all simulator` y
   `docker compose logs --since=15m simulator`.

## Qué hacer

- **El worker no está disponible**: `docker compose ps --all worker`; `make up` lo inicia.
- **El riel no responde**, y el buzón no se puede leer: un simulador detenido vuelve a arrancar con `make up`. El
  worker vuelve a leer cada buzón por sí solo; un propietario, un administrador o un operador puede leer de inmediato
  el buzón de la organización con **Leer el buzón ahora** en el panel.
- **La copia del libro mayor va atrasada**, y los archivos la esperan: un consumidor atrasado es el caso de
  [La bandeja de salida o un consumidor se atrasa](event-backlog.md); uno con eventos fallidos, el de
  [Un consumidor rechaza eventos](consumer-refusing-events.md) y, cuando la causa esté corregida,
  `make reprocess-failed CONSUMER=reconciliation-movements`.
- **Un archivo se guardó como rechazado**, lo que no dispara esta alerta: su motivo está en la página del archivo,
  en la sección Conciliación. Los archivos que le siguen esperan un archivo válido con su número, y el riel simulado
  nunca escribe otro archivo con ese número ([ADR 88](../../adr/0088-the-rail-settlement-day-and-its-file.md)):
  guarda el motivo y trátalo como un defecto del productor del archivo, el simulador, o del producto.
- Cuando los archivos se vuelvan a conciliar, `make invariants` comprueba que el cuadre de la conciliación no deja
  nada sin explicar.

## Cómo saber que ya pasó

- El trabajo `reconciliation-mailbox` muestra «Bien» en la pantalla Salud del sistema, y la alerta se resuelve en
  la primera evaluación de Prometheus que lee el nuevo estado del trabajo.
- La sección Conciliación muestra conciliados los archivos que esperaban, cada uno con su foto y sus diferencias.
- `ledger_reconciliation_unexplained` es 0, y `make invariants` termina sin error.

## Qué no hacer

- No cambies archivos, cursores, diferencias ni ajustes con SQL.
- No apruebes ajustes para apurar la conciliación: cada ajuste lo propone un miembro y lo aprueba o lo rechaza otro,
  por sus propios méritos.
- No te saltes los eventos de la copia, no apagues el trabajo y no desactives la alerta.

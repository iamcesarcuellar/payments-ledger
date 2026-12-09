# 90. Archivos de liquidación por un buzón leído por cursor, cada uno con un solo efecto, validado entero antes de aplicar nada

[English](../../adr/0090-settlement-files-through-a-mailbox-one-effect-each.md) <!-- source: sha256 f56a6ff41bafc587 -->

- Estado: aceptada; modifica [ADR 2](0002-module-boundaries.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Cada cierre del día del riel (ADR 88) deja un archivo en el buzón de cada participante. El libro mayor debe tomar cada
archivo una vez, sin importar cuántas veces lo publique el riel o lea el libro mayor, rechazar un archivo que
contradiga uno guardado, nunca aplicar un archivo que no cuadre, y esperar cuando un archivo llega antes que aquel al
que sigue. Ninguna transacción puede esperar al riel.

## Opciones consideradas

1. El riel llama de vuelta al libro mayor con cada archivo.
2. El libro mayor lee el buzón desde un cursor, descarga cada archivo fuera de toda transacción y lo guarda en una
   transacción corta propia, como lee la bandeja de salida del banco simulado (ADR 62).

## Decisión

Opción 2, en el módulo reconciliation, detrás de una interfaz propia (`SettlementFiles`: el buzón después de un cursor,
una descarga, la lectura de un archivo), cuya única implementación es la del simulador (`SimulatorSettlementFiles`),
firmada con el secreto de cada participante (ADR 42) a través del `RailSignatures` del adaptador del riel y leída con
su `Xml`, que rechaza las declaraciones de tipo de documento y las entidades externas. El participante de cada
organización viene del `RailParticipants` de payments.

- **Cuándo.** El worker lee el buzón de cada organización inscrita en el riel cada
  `ledger.reconciliation.jobs.mailbox-interval` (30 s); un miembro lo lee de inmediato con
  `POST /api/v1/reconciliation/mailbox/read`. Ninguna de las dos lecturas concilia: lo hace el worker (ADR 92).
- **Un solo efecto.** Cada entrada del buzón después del cursor se descarga y se comprueba contra su SHA-256; luego,
  con la fila de conciliación de la organización bloqueada, se registra una vez por su lugar en el buzón, y el cursor
  avanza más allá de ella: un archivo guardado por primera vez (`stored`), el mismo mensaje con el mismo contenido
  (`repeated`: se cuenta, sin efecto) o el mismo mensaje o el mismo número con otro contenido (`conflict`: se rechaza).
  Un archivo se guarda una vez, entero, con su SHA-256 y sus líneas, que nunca cambian.
- **La validación**, entera y antes de que nada se aplique: el archivo es del participante de la organización y está
  en COP; su conteo, sus sumas y su saldo final coinciden con sus líneas; su periodo termina después de empezar; su
  número sigue al del archivo anterior, y abre con el saldo final de ese archivo (el primero abre en cero). Uno que no
  cuadra se guarda como `rejected`, con el motivo; uno cuyo archivo anterior no ha llegado se guarda como
  `waiting_previous` y se valida cuando llega; uno válido queda `validated`, y se concilia una vez.

## Consecuencias

- Ningún endpoint del libro mayor tiene que estar al alcance del riel; una publicación repetida o diez lecturas a la
  vez no cambian nada.
- Lo que cuesta: los archivos llegan dentro del intervalo del worker, salvo que alguien lea el buzón; un archivo
  guardado como rechazado detiene los archivos que vienen después de él, que esperan uno válido con su número (los
  archivos corregidos y los reclamos al riel todavía no son parte de este producto). La opción 1 necesitaría que el
  libro mayor aceptara y respondiera archivos enteros a tiempo.

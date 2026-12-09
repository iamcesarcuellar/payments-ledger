# 30. Las reservas vencen en su fecha para las capturas; el worker vuelve a dejar disponible el dinero

[English](../../adr/0030-hold-expiry.md) <!-- source: sha256 4b12179eec2595aa -->

- Estado: aceptada; modifica [ADR 29](0029-single-partial-capture.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Cada reserva debe terminar aunque nadie la resuelva, y el plazo de liberación de los comercios dependerá de eso: su
dinero entra reservado y queda disponible en su fecha. Pasada su fecha, una reserva no se debe capturar, haya corrido
ya algo o no, y el dinero nunca debe quedar disponible antes de tiempo por error. Un despliegue de tres servicios no
tiene un planificador dentro de la base de datos.

## Opciones consideradas

1. Vencer al acceder: quien lee o escribe una reserva pasada su fecha la resuelve.
2. Un planificador dentro de PostgreSQL (`pg_cron`), una extensión que la imagen no trae.
3. Un trabajo en el worker que da por vencidas las reservas por tandas, mientras las capturas comprueban la fecha por
   sí mismas.

## Decisión

Opción 3.

- **Duraciones.** De 1 minuto a 30 días (720 horas), 7 días cuando no se da ninguna, desde el instante en que el
  libro mayor crea la reserva; una restricción check repite el rango. La API recibe `expiresIn` en segundos y
  responde `expiresAt`: una duración relativa al instante del propio servidor no puede quedar fuera del rango por el
  reloj de un programa cliente, como sí podría una hora absoluta calculada con ese reloj. Fuera del rango es 422
  `hold-expiry-out-of-range`. El punto de entrada de Java recibe un `Duration`.
- **El trabajo.** `ledger.jobs.HoldExpirer`, encendido solo en el worker (`ledger.holds.expiry.enabled`), corre cada
  5 segundos. Cada tanda de hasta 500 es una transacción: las reservas que ya vencieron, bloqueadas con
  `FOR UPDATE SKIP LOCKED` (el vencimiento más antiguo primero); sus saldos, bloqueados en el orden de las cuentas;
  lo que tenían reservado, otra vez disponible; y las reservas, marcadas `expired` en el instante de la corrida, un
  instante que una restricción check mantiene en su vencimiento o después.
- **Entre la fecha y el trabajo.** La reserva sigue contando como reservada: el error queda del lado seguro. Ya no se
  puede capturar: la captura comprueba la fecha (409 `hold-expired`) y una restricción check mantiene cada captura
  antes del vencimiento de su reserva. Todavía se puede liberar a mano, lo que deja su dinero disponible de
  inmediato.
- **Telemetría.** `ledger.holds.resolved` cuenta los vencimientos (resultado `expired`) como cuenta las capturas y
  las liberaciones; cada corrida reporta las reservas que esperan después de su vencimiento y cuánto ha esperado la
  más antigua (`ledger.holds.expiry.pending`, `ledger.holds.expiry.oldest.age`).

La opción 1 deja el dinero reservado mientras nadie mire, y hace que las lecturas escriban. La opción 2 agrega una
extensión y pone el trabajo donde el código no puede seguirlo.

## Consecuencias

- El dinero vuelve unos segundos después de la fecha, nunca antes.
- Un worker detenido mantiene el dinero reservado por más tiempo, nunca lo gasta; el medidor de la edad sigue
  creciendo.
- Un plazo de liberación de más de 30 días, o una reserva que deba durar más que el máximo, necesita una decisión
  nueva.
- Las reservas cortas (un minuto) sirven a los pagos inmediatos; la duración por defecto les conviene a las compras
  en dos fases.

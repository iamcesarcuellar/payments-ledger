# 95. Dos personas para cada ajuste, y la base de datos rechaza que sea una sola

[English](../../adr/0095-two-people-for-every-adjustment.md) <!-- source: sha256 74e8766a9328bda7 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un asiento de ajuste cambia lo que el libro mayor dice que tiene la organización.
Ningún ajuste debería registrarlo una persona sola, y esa regla se debe cumplir aunque el código
que está por encima de la base de datos tuviera un defecto.

## Opciones consideradas

1. Un miembro con un permiso registra el ajuste.
2. Un miembro propone y otro aprueba, y el servicio lo comprueba.
3. Como la 2, y la base de datos rechaza un ajuste que decida quien lo propuso.

## Decisión

Opción 3. «Doble aprobación» significa aquí esto y nada más: un miembro propone, otro aprueba, y la base de datos
rechaza que sean el mismo.

- **Proponer.** Un miembro con `reconciliation.resolve` (propietario, administrador y operador)
  propone el ajuste de una diferencia abierta, con una nota de hasta 500 caracteres; la propuesta nombra las dos
  cuentas y el monto del asiento, que fija la diferencia (ADR 94).
  Como mucho, una propuesta pendiente por diferencia (un índice único parcial).
- **Decidir.** Otro miembro con `reconciliation.approve` (propietario y administrador) la aprueba (el asiento se
  registra de inmediato) o la rechaza con una nota. Quien la propuso recibe 403 own-proposal,
  y la tabla también lo rechaza: en un ajuste aprobado o rechazado,
  quien lo decide es distinto de quien lo propuso (una restricción check). Si se rechaza o se retira,
  la diferencia sigue abierta y admite otra propuesta.
- **Retirar.** Solo quien la propuso, mientras está pendiente (si no, 403 not-the-proposer).
- **Cancelar.** El sistema cancela, con el motivo, una propuesta pendiente de una diferencia que se cierra sola.
- **Reintentos.** Proponer, aprobar, rechazar y retirar llevan un Idempotency-Key; cada cambio bloquea primero la
  fila de conciliación de la organización, así que diez aprobaciones a la vez dejan un asiento (y el libro mayor
  mantiene un asiento por ajuste).
- **Un miembro.** Una organización con un solo miembro no puede aprobar nada: esa es la regla.

## Consecuencias

- No existe ningún ajuste que una persona haya decidido sola, haga lo que haga el código.
- Lo que cuesta: una organización necesita dos miembros con los roles adecuados para resolver diferencias, y cada
  propuesta espera al segundo. La opción 2 haría que la regla dependiera solo del código.
- No se presenta como cumplimiento de ninguna norma ni de ningún estándar de control.

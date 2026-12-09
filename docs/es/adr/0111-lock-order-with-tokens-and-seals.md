# 111. Un solo orden de los bloqueos con los tokens y los sellos

[English](../../adr/0111-lock-order-with-tokens-and-seals.md) <!-- source: sha256 f5e037326a18b4c9 -->

- Estado: aceptada; modifica [ADR 99](0099-lock-order-with-reconciliation.md); modificada por [ADR 181](0181-security-events-are-kept-in-a-trail-that-only-grows.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Los tokens de API agregan una fila que tocan las solicitudes (su último uso) y que las personas revocan; los sellos
agregan la cabeza de la cadena de cada organización y filas nuevas que apuntan a asientos. Ninguno de los dos puede
hacer esperar al camino del dinero.

## Opciones consideradas

1. Tomar los bloqueos nuevos donde cada camino los necesite, y reintentar los interbloqueos.
2. El orden del ADR 99, con las filas nuevas puestas donde ningún camino del dinero se las encuentra.

## Decisión

La opción 2, en READ COMMITTED.

- **La fila de un token** se escribe sola: su último uso, en una transacción propia, durante la autenticación y antes
  de la transacción de la solicitud; su revocación por una persona la bloquea (`FOR UPDATE`) a ella y a nada más;
  quitar a un miembro bloquea primero la fila de la organización, como todo cambio de membresía, y luego revoca los
  tokens de ese miembro.
- **Un sello** bloquea la cabeza de la cadena de su organización (`FOR UPDATE`), luego lee asientos y líneas sin
  bloqueos, y luego inserta el sello, sus totales y sus miembros (la clave foránea de los miembros hacia los asientos
  toma bloqueos key-share, con los que nada del camino del dinero entra en conflicto: los asientos nunca se
  actualizan) y su evento (una fila nueva, ADR 84). No toma ningún bloqueo de saldos, reservas, pagos, dispersiones ni
  conciliación, y ningún camino del dinero toma el bloqueo de un sello.
- **Los reportes** no toman ningún bloqueo: leen en una instantánea REPEATABLE READ.

## Consecuencias

- Ningún interbloqueo entre tokens, sellos, reportes y todo lo que ordena el ADR 99, por construcción; ninguna
  transacción de dinero espera un sello ni un reporte.
- Lo que cuesta: dos procesos de sellado de una misma organización se turnan; una revocación y un último uso del mismo
  token pueden esperarse uno al otro un instante.

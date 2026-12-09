# 109. Lo que la verificación detecta, y lo que no

[English](../../adr/0109-what-the-verification-detects.md) <!-- source: sha256 7af54a956cd7922c -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un sello vale lo que comprueba su verificación, y sus límites se deben decir con claridad.

## Opciones consideradas

1. Comprobar solo la última huella.
2. Volver a calcular todo a partir de los asientos tal como están ahora, sello por sello, y nombrar cada hallazgo.

## Decisión

La opción 2. Una verificación lee una organización en una sola instantánea y, para cada sello en orden, vuelve a
calcular: que su número siga al del anterior y que nombre la huella de ese sello (`chain_broken`); su digest de
digests y su huella encadenada a partir de sus propios campos (`seal_altered`); el digest de cada asiento a partir del
asiento y sus líneas tal como están ahora (`entry_changed`, o `entry_missing` cuando el asiento ya no está); sus
totales (`totals_changed`); los asientos que la base de datos pone en él frente a los que lista (`entry_extra`,
`entry_unplaced`); y que la cabeza de la cadena nombre el último sello (`head_mismatch`). Responde con el primer sello
que no coincide y con cada hallazgo (hasta 100). Un asiento sellado después del sello anterior al suyo, y registrado
más de `ledger.seals.late-entry-margin` (un minuto) antes de que ese sello se hiciera, es una advertencia, no una
discrepancia.

`make seals-verify` la corre en el contenedor del worker sobre todas las organizaciones (o una, `ORGANIZATION=<id>`),
imprime el resultado y termina con un error cuando algo no coincide (ADR 83); `GET /api/v1/seals/verification`
verifica la organización activa, para los propietarios y los administradores.

Lo que es: evidencia de alteración. Muestra después que un asiento sellado no cambió. No impide cambiarlo, no es una
firma digital, no lleva la marca de tiempo de un tercero ni ningún ancla externa, y no detecta a quien controle
la base de datos, reescriba la cadena entera y no se enfrente a una copia de la última huella (la copia del ADR 108 es
la que lo enfrenta).

## Consecuencias

- Un monto, una cuenta, una descripción o un actor cambiados, un asiento borrado o agregado, o un sello editado se
  nombran con su sello y su asiento.
- Lo que cuesta: verificar lee cada asiento sellado de la organización; los asientos que aún no se han sellado se
  reportan como en espera, no como verificados.

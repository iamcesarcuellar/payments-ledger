# 107. Una forma canónica fija, versionada, y una cadena por organización

[English](../../adr/0107-the-canonical-form-and-the-chain.md) <!-- source: sha256 292bd027967da9df -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un sello debe cubrir cada campo de cada asiento y de cada línea que contiene, para que cualquier cambio se vea, y las
huellas se deben calcular de la misma forma para siempre. Las organizaciones sellan a ritmos distintos y nunca deben
esperarse unas a otras.

## Opciones consideradas

1. El JSON del asiento tal como lo responde la API.
2. Una forma de texto fija, con una versión, que calcula el libro mayor.
3. Una cadena para toda la base de datos.

## Decisión

La opción 2, con una cadena por organización.

- **La forma canónica de un asiento, versión 1**: texto UTF-8, un campo por línea, cada una terminada en un salto de
  línea, en este orden: `ledger-entry/1`, luego `id`, `organization`, `kind`, `description` (como literal de cadena
  JSON), `line_count`, `recorded_at` (UTC, milisegundos), `recorded_by`, `origin_type`, `origin_id`, `reverses` (vacío
  si no hay), y un `line=number|account|currency|side|amount` por cada línea del asiento, en el orden de su número. Su
  SHA-256 es el digest del asiento.
- **Un sello** guarda los digests de sus asientos en el orden de sus identificadores, el SHA-256 de esos digests
  (`entries_sha256`), su número, cuándo y quién lo hizo, cuántos asientos y líneas cubre, su primer y su último
  asiento y sus totales por moneda. Su huella encadenada es el SHA-256 de su propia forma canónica: `ledger-seal/1`,
  `organization`, `number`, `previous` (la huella del sello anterior, vacía en el primero), `sealed_at`, `sealed_by`,
  `entry_count`, `line_count`, `first_entry`, `last_entry`, un `total=currency|debits|credits` por moneda, en orden, y
  `entries_sha256`.
- La base de datos comprueba lo que puede: la longitud de los digests, que `entries_sha256` sea el SHA-256 de los
  digests, que los números sigan desde 1 y que cada sello nombre la huella del anterior; los sellos, sus totales y sus
  miembros solo se insertan.
- Un cambio de la forma es una versión nueva, nunca una edición: cada sello dice con qué versión se hizo.

## Consecuencias

- Cualquier cambio en un asiento sellado, en una línea o en los campos propios de un sello cambia un digest del que
  depende la cadena.
- Las organizaciones nunca se esperan unas a otras, y una cadena se verifica por separado.
- Lo que cuesta: la forma canónica es código que nunca debe cambiar en la versión 1; los sellos guardan el digest de
  cada asiento (32 bytes cada uno), y eso es lo que le permite a una verificación nombrar el asiento que cambió.

# 136. Las sesiones se borran una semana después de terminar

[English](../../adr/0136-old-sessions-are-deleted.md) <!-- source: sha256 2748f95794d31f17 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Una sesión termina cuando se revoca (al cerrar sesión, o al quitar a un miembro) o cuando pasa su límite de inactividad
o su límite absoluto (ADR 4). Una sesión terminada se rechaza de inmediato, pero su fila se quedaba para siempre en
`identity.sessions`.

## Opciones consideradas

1. Conservar todas las sesiones.
2. Borrarlas cuando terminan.
3. Borrarlas un tiempo después de que terminan, desde el worker.

## Decisión

Opción 3. El worker borra, cada hora y por tandas, las sesiones que se revocaron, o cuyo límite absoluto pasó, hace más
de un periodo de conservación (`ledger.identity.sessions.purge.retention`, una semana de forma predeterminada), con SQL
explícito desde el paquete `jobs` de identity; la API nunca lo hace. La semana deja a mano una sesión reciente para
quien investiga un inicio de sesión.

## Consecuencias

- La tabla guarda las sesiones de las últimas semanas, no las de cada día que corrió el producto.
- Una sesión borrada responde como siempre respondió una terminada: 401.

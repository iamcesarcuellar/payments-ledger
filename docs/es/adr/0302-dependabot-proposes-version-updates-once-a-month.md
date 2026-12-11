# 302. Dependabot propone las actualizaciones de versión una vez al mes

[English](../../adr/0302-dependabot-proposes-version-updates-once-a-month.md) <!-- source: sha256 82990ad3c278be36 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) y
  [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)
- Fecha: 11 de diciembre de 2026

## Contexto

Dependabot leía los cuatro ecosistemas del repositorio cada lunes
([ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md),
[ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)): Maven, los paquetes del panel, las bases
de las imágenes con la fijación de FFmpeg, y las acciones de GitHub. Ninguno de sus pull requests se fusiona: cada
actualización se aplica a mano en una rama, pasa por el CI y llega a main por fast-forward. Cada ronda pide una rama,
una corrida del CI y una revisión, y con la versión 1.0.0 publicada nadie atiende el repositorio cada semana: una ronda
que espera queda atrás de la siguiente, y los pull requests que quedan abiertos envejecen frente a un main que avanza.

Las actualizaciones que cierran una vulnerabilidad no dependen de ese calendario. Las actualizaciones de seguridad de
Dependabot están encendidas en los ajustes del repositorio y llegan cuando se levanta una alerta, y `make audit` hace
fallar cada push con un hallazgo conocido de gravedad alta o crítica
([ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md)).

## Opciones consideradas

1. Mantener la ronda semanal.
2. Una ronda mensual, con los mismos grupos, límites y actualizaciones en espera.
3. Ninguna actualización de versión: cada dependencia se actualiza a mano cuando a alguien se le ocurre.

## Decisión

La opción 2. En `.github/dependabot.yml`, cada ecosistema se lee una vez al mes, el primer día, a las 06:00 de Bogotá,
con su grupo (`backend`, `panel`, `images` y `actions`) y a lo sumo dos pull requests abiertos; las actualizaciones en
espera conservan su motivo y su fecha de revisión (ADR 182, 204). Las actualizaciones de seguridad siguen encendidas,
aparte de este calendario.

## Consecuencias

- Una versión nueva de una dependencia, de una acción o de una base espera hasta un mes para ser propuesta. Una
  vulnerabilidad no la espera: su alerta, su actualización de seguridad y `make audit` llegan cuando se publica.
- Los parches del sistema de una base llegan con su siguiente digest a lo sumo un mes después, salvo que antes un
  hallazgo haga fallar `make audit` (ADR 187).
- La regla del ADR 204 se mantiene: un Java nuevo llega por un cambio hecho para eso, nunca por una actualización de
  rutina.

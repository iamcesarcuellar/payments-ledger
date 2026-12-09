# 2. Fronteras de los módulos: módulos de Maven ahora, pruebas de arquitectura encima

[English](../../adr/0002-module-boundaries.md) <!-- source: sha256 d7ac761ef9fc7390 -->

- Estado: aceptada; modificada por [ADR 67](0067-the-simulated-bank.md), [ADR 90](0090-settlement-files-through-a-mailbox-one-effect-each.md) y [ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Ocho módulos de dominio (identidad, cuentas, libro mayor, pagos, dispersiones, tarifas, conciliación, webhooks)
comparten una JVM dentro de `ledger-api`. Si nada lo impide, cualquier clase puede llegar a cualquier otra, y el
camino del dinero termina dependiendo del código administrativo, o al revés.

## Opciones consideradas

1. Solo paquetes, con convenciones de nombres.
2. Spring Modulith, que comprueba módulos a nivel de paquete dentro de un solo artefacto.
3. Un módulo de Maven por dominio, más pruebas de arquitectura (ArchUnit) para las reglas que Maven no puede expresar.

## Decisión

La opción 3. Cada dominio es un módulo de Maven dentro de `backend/domain/`; un módulo solo puede usar lo que
declara su `pom.xml`, así que una dependencia sin declarar no compila. Dentro de un módulo, el paquete de primer
nivel es su API pública, `internal` contiene la implementación y `web`, los adaptadores HTTP. Las pruebas de
arquitectura comprobarán lo que el compilador no puede: ningún acceso al paquete `internal` de otro módulo, ningún
ciclo, y servicios que solo ensamblan módulos.

## Consecuencias

- La frontera gruesa se cumple desde el primer commit, al compilar y sin costo.
- Las reglas finas esperan a las pruebas de arquitectura; hasta entonces dependen de la revisión.
- Los módulos que aún no tienen código están declarados y vacíos, así que su lugar existe antes que su contenido.

# 153. Los mensajes se comprueban a mano contra los esquemas oficiales de ISO 20022

[English](../../adr/0153-the-official-iso-20022-schemas-are-checked-by-hand.md) <!-- source: sha256 8fcd5555655b22fe -->

- Estado: aceptada; modifica [ADR 145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md); modificada por
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Fecha: 2 de diciembre de 2026

## Contexto

El ADR 145 hace que `make test-iso20022` descargue los esquemas oficiales cuando corre, o que los tome de una carpeta
fuera del repositorio. El archivo oficial rechaza las descargas automáticas, así que la descarga nunca se ha completado
y la comprobación solo puede correr con esquemas que una persona descargó. Los documentos hablaban de los mensajes
como «no validados contra los esquemas oficiales» en unos lugares, y en otros describían una descarga automática.

## Opciones consideradas

1. Seguir intentando la descarga, y no decir nada más.
2. Decir exactamente lo que es cierto: los mensajes siguen la estructura del estándar, y se validan contra los esquemas
   oficiales solo cuando una persona los descarga y corre la comprobación con ellos.

## Decisión

Opción 2. El README, la guía de pruebas y la guía de la conciliación lo dicen con esas palabras. La comprobación sigue
negándose a pasar sin validar, y sigue dejando los esquemas fuera del repositorio; el flujo del CI que la corre a mano
sigue fuera de lo que exige main.

## Consecuencias

- Nada en el repositorio afirma que los mensajes se validaron contra los esquemas oficiales.
- Validarlos es un paso que da una persona: descargar los esquemas de los ocho mensajes del archivo oficial a una
  carpeta fuera del repositorio, y correr `make test-iso20022 ISO20022_SCHEMAS=<folder>`.

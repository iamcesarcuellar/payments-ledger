# 204. Los servicios de Java se quedan en la versión de soporte a largo plazo de Java

[English](../../adr/0204-the-java-services-stay-on-javas-long-term-support-release.md) <!-- source: sha256 9983dd778e6b3f47 -->

- Estado: aceptada
- Fecha: 3 de diciembre de 2026

## Contexto

Los tres servicios de Java se compilan con el JDK de Temurin y corren en un entorno de ejecución enlazado a partir de
él (ADR 10, 187), en Java 25, una versión con soporte a largo plazo. Dependabot lee el tag de la base en
`backend/Dockerfile` y propone la versión más nueva que haya, sea del tipo que sea: propuso Temurin 27, una versión de
funciones, cuyas actualizaciones se acaban cuando sale la siguiente, seis meses después. Su propuesta no puede
distinguir los dos tipos, y la compilación de los servicios los compila para Java 25 (`java.version` en
`backend/pom.xml`).

## Opciones consideradas

1. Tomar cada versión de funciones tal como la propone Dependabot.
2. Quedarse en la versión de soporte a largo plazo y tomar sus actualizaciones, y dejar en espera en Dependabot las
   versiones que están por encima de ella.

## Decisión

La opción 2. `.github/dependabot.yml` deja en espera `eclipse-temurin` desde la versión 26 en adelante, con su motivo
y la fecha en que se debe revisar la regla (ADR 182). Dependabot sigue proponiendo los tags y los digests más nuevos
de Java 25, que se aplican a mano como los de cualquier base (ADR 187). Pasar a la siguiente versión de soporte a
largo plazo es una decisión aparte, con su acta.

## Consecuencias

- Los servicios corren en una versión cuyas actualizaciones siguen llegando después de que salen las siguientes
  versiones de funciones, y un Java nuevo les llega por un cambio hecho para eso, nunca por una actualización semanal.
- Lo que agregan las versiones de funciones les llega a los servicios solo con la siguiente versión de soporte a largo
  plazo.
- `make audit` falla una vez que pasa la fecha de revisión de la regla, lo que la trae de vuelta para revisarla.

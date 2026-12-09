# 271. El análisis de código corre en cada rama

[English](../../adr/0271-the-code-analysis-runs-on-every-branch.md) <!-- source: sha256 7c6da619246944bd -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 8 de diciembre de 2026

## Contexto

El análisis de código de GitHub (CodeQL) corría cuando se subía algo a main, en los pull requests y una vez por
semana. Un cambio llega a main desde una rama, por fast-forward, sin un pull request propio (ADR 150): el análisis lo
veía por primera vez cuando ya estaba en main. Allí se encontraron dos alertas, y costaron otro cambio y otra
ejecución completa del CI.

## Opciones consideradas

1. Dejarlo así: main se analiza, y una alerta la corrige el cambio siguiente.
2. Abrir un pull request para cada cambio, para que el análisis corra sobre él.
3. Correrlo cada vez que se sube cualquier rama.

## Decisión

La opción 3: `codeql.yml` corre cada vez que se sube cualquier rama, salvo las de Dependabot (`dependabot/**`): sus
cambios ya los analiza su pull request, y lo que se sube a ellas recibe un token que no puede guardar resultados.
Antes de que main avance, se leen las alertas que trae la rama, y main no avanza mientras la rama traiga alguna. Una
alerta se corrige en el código; no se descarta.

Sigue aparte del CI: no es ninguno de los trabajos que exigen las reglas de main, ni toma nada de su tiempo.

## Consecuencias

- Una alerta se encuentra antes de que el código que la trae esté en main.
- Las reglas de main no exigen el análisis: leer sus alertas es un paso de quien hace avanzar main, no una regla de
  GitHub.
- El análisis corre dos veces por cada cambio: en su rama y en main.

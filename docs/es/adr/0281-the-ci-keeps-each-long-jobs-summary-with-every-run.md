# 281. El CI guarda el resumen de cada trabajo largo con cada ejecución

[English](../../adr/0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) <!-- source: sha256 d50fad5416c32384 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 9 de diciembre de 2026

## Contexto

El ADR 150 decidió que un trabajo guarda sus reportes por cinco días, y solo cuando falla. Desde el
6 de diciembre de 2026, los trabajos Full stack y Panel guardan sus resúmenes, con el tiempo de cada paso, después de
cada ejecución que no se cancela, haya pasado o fallado (`stack-summary` y `panel-summary` en
`.github/workflows/ci.yml`). El ADR 237, del mismo día, escribe la velocidad del runner en esos resúmenes y habla de
ellos como si ya se guardaran, pero ningún acta decidió guardarlos. Los demás trabajos que guardan algo con cada
ejecución tienen sus actas: el resumen del núcleo (ADR 237), los inventarios (ADR 189), los reportes del clúster
(ADR 203) y el ensayo de los cambios de versión (ADR 235).

## Opciones consideradas

1. Guardar los resúmenes solo cuando el trabajo falla, como decidió el ADR 150.
2. Guardarlos con cada ejecución que no se cancela.

## Decisión

La opción 2. Los trabajos Full stack y Panel guardan sus resúmenes por cinco días después de cada ejecución que no se
cancela. Sus registros, trazas y reportes se guardan solo cuando el trabajo falla, como decidió el ADR 150.

## Consecuencias

- Una ejecución que pasó se puede comparar con las anteriores, paso por paso, con la velocidad del runner al lado de
  cada paso.
- Cada ejecución guarda dos archivos pequeños más.

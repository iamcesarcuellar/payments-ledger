# 296. En la nube, una base de datos restaurada arranca sin ningún worker

[English](../../adr/0296-in-the-cloud-a-restore-starts-with-no-worker.md) <!-- source: sha256 5add3e17b24a7f0d -->

- Estado: aceptada; modifica [ADR 250](0250-the-copies-and-the-goals-of-a-recovery.md)
- Fecha: 10 de diciembre de 2026

## Contexto

[El procedimiento para después de que la base de datos vuelve atrás](../operations/restore.md#qué-hacer)
([ADR 269](0269-after-the-database-goes-back.md)) empieza con la API corriendo y ningún worker: los consumidores no deben
aplicar nada antes de que sus posiciones se muevan atrás, y los trabajos de las dispersiones no deben mandarle al banco lo
que ya se le mandó. En el portátil, el worker sencillamente no se arranca. En la nube, el procedimiento decía aplicar otra
vez la versión desplegada, que arrancaba los workers de una vez, antes del paso que pide que no haya ninguno: el chart y
el módulo de la nube exigían al menos un worker.

## Opciones consideradas

1. Bajar los workers a cero a mano con `kubectl` después de que la versión desplegada los arranca.
2. Dejar que la versión desplegada corra sin ningún worker: el chart y el módulo aceptan cero workers, y el procedimiento
   aplica la versión con `services.worker = 0`, y después otra vez con los workers, con los trabajos de las dispersiones
   apagados, en el paso que los pide.

## Decisión

La opción 2. Los valores del chart aceptan `worker.replicas` desde cero; el módulo `aws-workloads` acepta cero workers o
más, mientras la API y el servidor web del panel conservan uno al menos. La guía de la nube sigue el procedimiento paso a
paso con esos valores. Un worker arrancado a mano entre dos pasos sería justo lo que el procedimiento prohíbe.

## Consecuencias

- Ningún worker corre sobre una base de datos restaurada antes de que el procedimiento lo permita.
- Las pruebas del chart y las del módulo comprueban que se aceptan cero workers, y que una API sin ninguno se rechaza.

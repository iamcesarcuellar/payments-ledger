# 229. Un proceso que se detiene libera las evaluaciones que tomó

[English](../../adr/0229-a-stopping-process-releases-its-claims.md) <!-- source: sha256 a70a987a35954684 -->

- Estado: aceptada; modifica [ADR 115](0115-invariants.md)
- Fecha: 5 de diciembre de 2026

## Contexto

Un cambio de versión detiene los pods de la versión que reemplaza, cada uno con su aviso y su periodo de gracia. En
una medición en el clúster local, la API se detuvo en 11 s y el worker en 13 s de sus 50; la API terminó lo que tenía
en curso, y cada consumidor que salió confirmó sus offsets y le envió a Kafka su aviso de salida. Una cosa no se soltó:
una evaluación de las invariantes de una organización que seguía corriendo cuando su proceso se detuvo conservó la toma
de la organización, porque el pool de la base de datos se cerró antes de que la propia evaluación la liberara. Hasta
que venció el plazo, cinco minutos ([ADR 115](0115-invariants.md)), al trabajo, a una solicitud y a `make invariants`
se les dijo que la organización se estaba evaluando. Un cambio de versión detiene los pods de una versión en cada
cambio, no solo en una falla.

## Opciones consideradas

1. Dejárselo al plazo: cinco minutos de cada cambio en los que una organización no se puede evaluar.
2. Liberar las tomas cuando el proceso se detiene, antes de que se cierren sus conexiones.
3. Una toma que nombra su proceso, liberada cuando el proceso arranca otra vez: un pod de una versión reemplazada nunca
   arranca otra vez.

## Decisión

La opción 2. Cuando se cierra el contexto de la aplicación, `InvariantEvaluator.close()` espera como mucho cinco
segundos a las evaluaciones de este proceso, y luego libera la toma de cada una que sigue corriendo; la evaluación
misma sigue hasta que termina el proceso, y su resultado no se guarda. Spring cierra el evaluador antes que el pool,
así que el evaluador todavía tiene su conexión cuando libera las tomas.

## Consecuencias

- Después de que una versión se detiene, la otra versión puede evaluar de inmediato las organizaciones de la primera
  (se permiten dos evaluaciones a la vez,
  [ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md)).
- Un proceso al que matan sin aviso (una caída, exit 137) sigue dejándole sus tomas al plazo.
- `ShutdownReleasesClaimsTest` frena una evaluación a la mitad con un bloqueo, libera las tomas como lo haría un
  proceso que se detiene, y exige que la organización quede sin tomar mientras la evaluación todavía espera.

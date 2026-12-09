# 223. La pila de pruebas toma una evaluación abandonada de las invariantes después de un minuto

[English](../../adr/0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md) <!-- source: sha256 fe9ccc664f781f9b -->

- Estado: aceptada; modifica [ADR 115](0115-invariants.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Una sola evaluación de las invariantes de una organización corre a la vez: toma la fila de la organización, la libera
cuando termina, y a un proceso que encuentra la fila tomada se le dice; una toma más antigua que el plazo, cinco
minutos, se vuelve a tomar, para el caso de un proceso que murió mientras evaluaba ([ADR 115](0115-invariants.md)). Cada
worker de la pila de pruebas corre el trabajo que, cada 30 segundos, evalúa las organizaciones con actividad nueva, y el
caos mata a cada worker una vez, bajo carga ([ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)). En dos
ejecuciones del CI se mató un worker en medio de la evaluación de una organización del caos: las comprobaciones
posteriores al caos pidieron la evaluación de esa organización, y se les dijo que estaba corriendo hasta que la toma
cumplió cinco minutos. Las dos ejecuciones terminaron esas comprobaciones cinco minutos después de que se mató el último
worker, 224 segundos después de que empezaron; en la máquina de desarrollo, donde una evaluación es corta y rara vez se
mata un worker en medio de una, la misma comprobación tarda unos segundos.

## Opciones consideradas

1. Mantener los cinco minutos en la pila de pruebas, y sus comprobaciones esperándolos.
2. Un plazo de un minuto en la pila de pruebas, como ya acorta el tiempo que el publicador conserva un carril y las
   esperas entre los tópicos de reintentos, para que una falla que ella provoca se compruebe dentro de la corrida.
3. Cambiar cómo termina una toma: un proceso que, al arrancar otra vez, libera las tomas que dejó, o una evaluación que
   renueva una toma corta mientras corre.

## Decisión

La opción 2. La API y los workers de la pila de pruebas vuelven a tomar una organización tomada hace más de un minuto
(`LEDGER_INVARIANTS_LEASE: PT1M` en `compose.yaml`); el producto conserva sus cinco minutos, y cada evaluación sigue
leyendo toda la historia y se debe cumplir.

La opción 3 cambia lo que hace el producto, algo que este cambio no hace; es una decisión aparte.

## Consecuencias

- Una evaluación de la pila de pruebas que corre más de un minuto puede tomarla otra mientras corre: las dos comprueban
  la misma historia, cada una en una instantánea de solo lectura propia, y cada una guarda su resultado.
- Fuera de la pila de pruebas, un worker al que matan en medio de una evaluación sigue teniendo tomada la evaluación
  de esa organización durante cinco minutos: al trabajo y a una solicitud se les dice que corre, y la evaluación
  llega cuando la toma ya es vieja.

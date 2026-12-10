# 294. Una evaluación solo suelta su propio reclamo, y una organización ocupada no es una que falla

[English](../../adr/0294-an-evaluation-releases-only-its-own-claim.md) <!-- source: sha256 73ebe313808e18a7 -->

- Estado: aceptada; modifica [ADR 115](0115-invariants.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Una evaluación de las invariantes de una organización reclama la organización por un plazo de cinco minutos
([ADR 115](0115-invariants.md)); otra evaluación puede tomar un reclamo cuyo plazo venció
([ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md)), y un proceso que se detiene
suelta sus propios reclamos ([ADR 229](0229-a-stopping-process-releases-its-claims.md)). Dos cosas no se cumplían:

- Una evaluación que terminaba después de vencido su plazo, y después de que otra evaluación tomara la organización,
  soltaba el reclamo solo por la organización, así que soltaba el de la otra. Una tercera evaluación corría entonces al
  lado de la segunda.
- La respuesta del worker a `make invariants`, y las órdenes de los ensayos y del caos que la leen, decían solo si algo
  estaba mal: una organización que otra evaluación seguía evaluando después de la espera, y que esta vez no se evaluó, se
  leía como una regla que falla.

## Opciones consideradas

1. Soltar por la organización y por el instante en que se tomó el reclamo, y decir aparte, en la respuesta, que una
   organización no se pudo evaluar.
2. Darle a cada reclamo un identificador propio, guardado en una columna nueva.
3. Dejar las dos cosas y leer los registros cuando la orden falle.

## Decisión

La opción 1. Una evaluación suelta el reclamo solo mientras sigue siendo suyo: el que tomó al empezar. El registro que el
proceso lleva de las evaluaciones que corre guarda cada una por ese instante también, para que un proceso que se detiene
suelte los reclamos que tiene y ningún otro. La respuesta del worker suma `outcome`: `holds`, `busy` cuando ninguna regla
falla pero una organización no se pudo evaluar, o `fails`. `make invariants` termina con error en los dos últimos, con un
mensaje que los distingue; los ensayos y las órdenes del caos vuelven a preguntar ante `busy`, como hacen con una regla
que aún no se puede evaluar. El instante ya está en la tabla: no hace falta ninguna migración.

## Consecuencias

- Una organización vuelve a tener una sola evaluación a la vez, por tarde que termine la anterior.
- Una corrida de `make invariants` que termina con error dice cuál es: una regla que falla, o una organización ocupada.
- `LapsedClaimTest` toma un reclamo después de su plazo, suelta tarde el primero y exige que el segundo reclamo siga en
  pie.

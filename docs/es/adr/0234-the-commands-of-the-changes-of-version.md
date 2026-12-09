# 234. Los comandos de los cambios de versión, y lo que declara Terraform

[English](../../adr/0234-the-commands-of-the-changes-of-version.md) <!-- source: sha256 5aeb14e3dc86e66b -->

- Estado: aceptada; modifica [ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md),
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) y
  [ADR 217](0217-the-observability-inside-the-local-cluster.md)
- Fecha: 5 de diciembre de 2026

## Contexto

Un cambio de versión en la forma azul-verde ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)) es un
tag nuevo de las imágenes, que aplica Terraform, y luego minutos en manos de Argo Rollouts: la versión nueva arriba, el
análisis previo, el paso a la versión nueva, el análisis posterior y los demás servicios promovidos
([ADR 231](0231-the-api-changes-first-then-the-panel.md)). Argo Rollouts puede deshacer un cambio por sí solo; el
estado de Terraform seguiría entonces declarando el tag que se deshizo. Un apply de otras imágenes que nadie siga
empezaría un cambio que se quedaría esperando a medias. Medido antes de este cambio, copiar las imágenes en el nodo
tomaba de 69 a 97 s de cada actualización.

## Opciones consideradas

- Terraform aplica y termina, Argo Rollouts hace el resto, y una persona lee su estado.
- Un comando que aplica, sigue el cambio hasta el final, dice lo que pasa a medida que pasa y, después de un cambio
  deshecho, hace que Terraform declare otra vez lo que corre.

## Decisión

La segunda. `make cluster-change` (`deploy/cluster/versions.sh change`) cambia a las imágenes de esta máquina (o a una
versión que tiene el nodo, `VERSION=<tag>`, para volver atrás a mano):
1. Rechaza un cambio mientras otro está en curso o quedó a medias, y conserva las ventanas de los análisis con las que
   se levantó el clúster, que se guardan en el estado de Terraform
   ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)).
2. Terraform carga las imágenes y aplica el chart con su tag; los trabajos de migración corren primero, mientras sirve
   la versión anterior ([ADR 227](0227-every-migration-leaves-the-version-before-working.md)).
3. Sigue el Rollout de la API y dice cada paso: la versión nueva arriba al lado de la que sirve, cada análisis, el paso
   a la versión nueva, un regreso; lo detienen un pod que no puede arrancar, un controlador que no toma el cambio en un
   minuto o un cambio que no termina en 30 minutos.
4. Cuando el cambio de la API queda en firme, promueve el panel, el worker y el simulador; cuando no, los aborta, y
   Terraform aplica otra vez el tag anterior, para que lo que declara sea lo que corre.

Termina con 0 cuando sirve la versión pedida, con 1 cuando un análisis la deshizo y con 2 cuando no pudo seguir o se
rechazó, y dice qué versión sirve y qué hacer después. Cada cambio anota lo que le pasa, cada cosa con su segundo, en
`target/cluster/versions/last-change.txt`, que lee el ensayo. `make cluster-versions` dice qué versión sirve, cuál
espera y qué dijo cada análisis.

`make cluster-up`, en un clúster que está arriba, conserva su forma, las ventanas de sus análisis, salvo que se
nombren, y, en la forma azul-verde, la versión que sirve: allí una versión cambia solo con `make cluster-change`.

El nodo conserva las imágenes de las versiones que corrió: una versión que tiene completa no se carga otra vez, y una
imagen que tiene bajo otro tag se nombra otra vez allí, sin copiarse.

## Consecuencias

- Quien opera el producto se entera del resultado por el comando y su código de salida; `make` convierte cualquier
  falla en su propio 2, así que un script que necesita distinguir el 1 del 2 llama directamente a `versions.sh`.
- Volver a mano a la versión anterior mientras sus pods siguen arriba, en el medio minuto que sigue a un cambio, es
  inmediato y se salta los análisis: Argo Rollouts vuelve a un ReplicaSet que está listo.
- Un cambio se puede detener después de que el cambio de la API quedó en firme, con los demás todavía esperando
  (`VERSION_CHANGE_UNTIL=api`, para la comprobación del panel que hace el ensayo); `versions.sh finish` los pasa a la
  versión nueva.

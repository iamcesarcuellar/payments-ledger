# Cambios de versión

[English](../../operations/versions.md) <!-- source: sha256 d965dcc0d2d406fb -->

Cómo una versión nueva del producto toma el relevo de la anterior, para quien la cambia o quiere saber qué mantiene a
una versión mala lejos del tráfico.

En el clúster local en la forma azul-verde ([El clúster local](cluster.md#dos-versiones-a-la-vez)), una versión nueva del
producto sube completa al lado de la que sirve, recibe solo tráfico de prueba hasta que se miden en ella los
indicadores de los [objetivos](objectives.md), y luego toma todo el tráfico de una vez; si un indicador deja de
cumplirse mientras corre el análisis posterior al paso a la versión nueva, el tráfico vuelve por sí solo a la versión
anterior ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md) a
[ADR 236](../adr/0236-the-chart-upgrader-runs-every-minute.md)). Es un entorno local de un nodo, con una réplica por
servicio: lo que se dice aquí se midió ahí. Con tres nodos y dos réplicas de la API, solo se hizo
[un experimento](chaos.md#drain), un cambio de versión mientras se vacía un nodo.

![Tres cambios de versión. Una versión que queda en firme: la nueva recibe solo tráfico de prueba, se mide, toma de una vez las solicitudes de todos y se mide otra vez. Una que se rompe antes de servir: se retira, y las solicitudes de todos nunca dejaron la versión anterior. Una que se rompe cuando ya sirve: las solicitudes vuelven por sí solas a la versión anterior.](../drawings/version-measured.svg)

Lo que la forma protege, y lo que no:

- **La API.** Ninguna solicitud de la entrada llega a una API nueva antes de que su análisis haya pasado. Antes del
  paso a la versión nueva, solo le llega el tráfico de prueba de las comprobaciones, a través de
  `payments-ledger-api-preview`, un Service al que no llega ninguna entrada.
- **El worker.** El worker de la versión nueva consume eventos reales desde el momento en que arranca, al lado del
  worker que sirve y en los mismos grupos de consumidores, antes de que ningún análisis haya terminado
  ([ADR 230](../adr/0230-the-new-worker-consumes-from-birth.md)). Cada evento sigue teniendo un solo efecto, sea cual
  sea el worker que lo tome (la bandeja de entrada), pero un worker que aplica mal los eventos lo hace en su parte de
  las particiones hasta que se deshaga su versión, y medio minuto más; los análisis lo ven solo a través de los
  indicadores de los eventos.
- **Los umbrales** son los del consumo rápido de las alertas: una versión no pasa un análisis cuando la
  proporción de un indicador en la ventana del análisis está por encima de 14,4 veces la proporción de su presupuesto
  ([ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)). El umbral en el que una alerta despierta a
  alguien es el que una versión nueva no debe alcanzar. Una versión que falla menos que eso, por ejemplo en el 1 % de
  sus operaciones, pasa; por encima de 6 veces la proporción del presupuesto, la ve la alerta de consumo lento, en
  horas.
- **El esquema.** Las migraciones de la versión nueva corren primero, mientras la versión anterior sirve sobre el
  esquema nuevo: cada migración debe dejar funcionando la versión anterior, y `make test-previous` corre las pruebas de
  humo de la versión anterior sobre el esquema nuevo cada vez que cambia una migración
  ([ADR 227](../adr/0227-every-migration-leaves-the-version-before-working.md)).

## En un diagrama

Lo que se debe cumplir antes de que una versión reciba las solicitudes de la entrada, y lo que pasa cuando no se
cumple. Los dos indicadores del dinero, money-availability y money-latency, se miden solo en la API nueva; los otros
tres, en todo el sistema.

<!-- names:
Makefile: cluster-change
deploy/chart/templates/versions.yaml: test-traffic, money-availability, money-latency, event-delivery, event-backlog, background-work
-->

```mermaid
flowchart TB
  change["make cluster-change<br/>Corren las migraciones, y la versión nueva<br/>sube al lado de la que sirve"]
  before{"Antes: solo con test-traffic,<br/>¿se cumplen los indicadores?<br/>money-availability, money-latency,<br/>event-delivery, event-backlog,<br/>background-work"}
  switch["Las solicitudes de la entrada a la API<br/>pasan a la versión nueva, todas a la vez"]
  after{"Después: con esas solicitudes,<br/>¿se siguen cumpliendo?"}
  new(["El worker, el panel y el simulador<br/>también pasan: sirve la versión nueva"])
  old(["Sirve la versión anterior"])
  change --> before
  before -->|"sí"| switch
  before -->|"no, y no respondió ninguna de las solicitudes"| old
  switch --> after
  after -->|"sí"| new
  after -->|"no, y las solicitudes vuelven por sí solas"| old
```

## Paso a paso

1. El clúster en la forma azul-verde: `make cluster-up CLUSTER_BLUE_GREEN=on`, con la observabilidad dentro. Agrega
   `CLUSTER_ANALYSIS=rehearsal` para darles a los análisis las ventanas cortas del ensayo (un minuto y medio antes del
   paso a la versión nueva y, después, seis mediciones separadas por 15 s); las de operación son cinco minutos y medio
   antes y, después, diez mediciones separadas por un minuto.
2. Las imágenes de la versión nueva en esta máquina: `make up` y luego `make down`, o
   `docker compose build api worker simulator
   web`.
3. `make cluster-change`. Dice cada paso a medida que lo ve, con su hora. Un cambio del ensayo, con sus ventanas
   cortas, tal como se imprimió:

   ```text
   01:29:11 the version checks' identity: an organization, a token and two accounts of their own, through the entrance
   01:29:11 the version local-dce4f27eae92 serves (the API's pods 7f648fdc94); changing to local-5282c8d7ca1e
   01:30:29 applied: the migration jobs ran, and the new version is coming up beside the one serving
   01:30:29 the API: Progressing: active service cutover pending
   01:30:38 the new version is up beside the one serving (the API's pods 57fc8469db): only the checks' traffic reaches it
   01:30:38 the analysis before: Running
   01:32:07 the analysis before: Successful
   01:32:07 the entrance's traffic switched to the new version
   01:32:07 the analysis after: Running
   01:33:23 the API: Healthy
   01:33:23 the analysis after: Successful
   01:33:27 the API's change held: the worker, the panel and the simulator switch now
   01:33:27 done: the version local-5282c8d7ca1e serves
   ```

   Primero se cargan las imágenes en el nodo y corren las migraciones; luego vienen las ventanas de los análisis. El
   primer cambio crea la identidad de las comprobaciones a través de la entrada, como lo haría una persona: una
   organización propia, *Version checks (synthetic)*, un token que solo puede registrar asientos y dos cuentas,
   guardados en el Secret `payments-ledger-version-checks`.
4. `make cluster-versions` dice en cualquier momento qué versión sirve, cuál espera a su lado, y qué dijo cada análisis
   de la API, indicador por indicador.

Cuando `make` construye las imágenes, las señales de cada versión nombran el commit del que se construyeron, seguido
de `-dirty` si el árbol tenía cambios sin commit ([`service_version`](signals.md#etiquetas)).

## Cómo termina

`make cluster-change` termina con error cada vez que la versión pedida no sirve al final. El script que corre,
`deploy/cluster/versions.sh change`, distingue los resultados por su código de salida:

| Código | Qué pasó | Qué sirve |
| --- | --- | --- |
| 0 | sirve la versión pedida | la versión pedida (con `VERSION_CHANGE_UNTIL=api`, solo en la API) |
| 1 | un análisis no pasó: antes del paso a la versión nueva, esta nunca le sirvió a la entrada; después, el tráfico volvió por sí solo. El comando muestra qué dijo cada análisis, y luego Terraform aplica otra vez la versión anterior, para que lo que declara sea lo que corre | la versión anterior, como antes del cambio |
| 2 | el cambio no pudo seguir, o se rechazó antes de empezar: sus últimas líneas dicen qué pasó y qué hacer | la versión anterior, salvo que las últimas líneas digan otra cosa |

Después de un cambio deshecho, Argo Rollouts conserva los pods de la versión nueva medio minuto y luego los elimina;
su worker consume hasta que se van.

## Volver atrás a mano

`make cluster-change VERSION=<tag>` cambia a una versión que tiene el nodo, como la anterior: los tags están en
`target/cluster/versions/last-change.txt`, y `make cluster-versions` nombra la que sirve. Pasa por los mismos
análisis. En el medio minuto que sigue a un cambio que quedó en firme, mientras los pods de la versión anterior siguen
arriba, volver a ella es inmediato y se salta los análisis: Argo Rollouts vuelve a pods que están listos.

## Un cambio que quedó a medias

| Lo que dijo el comando | Qué significa | Qué hacer |
| --- | --- | --- |
| Hay un cambio de versión en curso, o quedó a medias | un Rollout no está sano, o el controlador no ha visto su último cambio (`Unseen`) | `make cluster-versions`; espera el cambio en curso, o termínalo como se dice más abajo |
| El cambio de la API quedó en firme; el worker, el panel y el simulador esperan | el cambio se detuvo después de que la API pasó a la versión nueva (o su paso no terminó) | `sh deploy/cluster/versions.sh finish` los pasa a la versión nueva |
| Terraform no pudo aplicar …: falló un trabajo de migración | la migración se rechazó y se deshizo; no arrancó ningún pod nuevo, y el esquema está como estaba. El registro del trabajo se guarda en `target/cluster/versions/<job>.log`, y se muestra su error | corrige la migración, construye otra vez la versión, `make cluster-change` |
| A esta máquina le falta una de las imágenes de la versión | no cambió nada | construye las imágenes (`make up`, `make down`) y cambia otra vez |
| El controlador de Argo Rollouts no tomó el cambio en 60 s | sus migraciones corrieron, pero ninguno de sus servicios arrancó; Terraform declara otra vez la versión anterior | trae de vuelta el controlador (`kubectl --namespace argo-rollouts get pods` dice por qué no corre); `make cluster-versions` muestra cada Rollout sano cuando ya corre; luego cambia otra vez |
| Un pod que no puede arrancar, nombrado con el porqué | su imagen, sus parámetros o sus sondas; el cambio se deshace | corrígelo, y luego cambia otra vez |
| El cambio no terminó en 1.800 s | los análisis o los pods tardaron más que `VERSION_CHANGE_SECONDS`; el cambio se deshace | `make cluster-versions`, y los registros de los pods |
| El tráfico de prueba del análisis previo falló; el registro de su Job dice que se rechazaron el token o las cuentas de las comprobaciones | el tráfico de prueba no pudo escribir, así que los indicadores no juzgan nada; puede que la versión nueva sea la que los rechaza | si no lo es, borra el Secret `payments-ledger-version-checks`: el siguiente cambio lo crea otra vez |
| Terraform no pudo aplicar … otra vez | la versión anterior sigue sirviendo, pero el estado de Terraform declara otra | `make cluster-change VERSION=<the version that serves>` la aplica otra vez |

Cada cambio anota lo que vio, con el segundo en que lo vio, en `target/cluster/versions/last-change.txt`, y la salida
de Terraform de su último apply, en `target/cluster/versions/apply.txt`.

## Las operaciones durante un cambio

Las operaciones del producto aceptan `ON=cluster` como antes ([El clúster local](cluster.md#paso-a-paso)).
`make projection-rebuild ON=cluster` se niega mientras un cambio está en curso: los workers de las dos versiones
seguirían aplicando eventos mientras corre en uno de ellos. Entre cambios, en esta forma, el worker de la proyección
de movimientos tiene una réplica, así que la reconstrucción corre de inmediato;
`make projection-fingerprint ON=cluster` dice cuándo está lista otra vez.

## El ensayo

`make test-versions` ensaya todo esto en un clúster propio, desde cero hasta no dejar nada, bajo una carga constante a
través de la entrada, y el CI corre su caso de una versión rota de nacimiento en cada cambio. Sus casos, qué comprueba
cada uno, qué debe mostrar una corrida para pasar y dónde escribe sus cifras están en
[Pruebas](../testing.md#los-cambios-de-versión).

No demuestra nada más allá de ese entorno: no se probó tráfico real, y de un cambio con varios nodos hay
[un experimento](chaos.md#drain).

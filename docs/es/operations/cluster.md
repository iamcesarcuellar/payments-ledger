# El clúster local

[English](../../operations/cluster.md) <!-- source: sha256 2dde8adc6bc8abaf -->

Cómo correr el producto en Kubernetes en un portátil, para quien quiera verlo desplegado como lo estaría en un
clúster.

El producto corre en un clúster de Kubernetes de un nodo sobre el Docker de esta máquina, o de tres (más abajo), hecho
con kind ([ADR 195](../adr/0195-a-local-cluster-on-kind-with-one-node.md)) y descrito en Terraform de principio a fin
([ADR 197](../adr/0197-the-local-environment-described-in-terraform.md)): el clúster, las imágenes construidas aquí y
cargadas en él, un PostgreSQL y un Kafka propios del entorno, los Secrets con los valores de ejemplo de la pila local,
una entrada por HTTPS, y el producto a partir de su [chart](chart.md). Todo vive dentro del clúster y se va con él. Es
un entorno local: una máquina, datos sintéticos, nada de una nube.

## Qué necesita

- Docker y `make`, como la pila de desarrollo, con `curl`, `sha256sum` y `unzip`, que descargan las herramientas.
- Un Docker que pueda darle al nodo del clúster su límite de memoria, 12 GB, y el disco que ocupa (más abajo).
- La pila de desarrollo apagada (`make down`): una pila a la vez. `make cluster-up` se niega mientras esa pila corre, y
  la pila de desarrollo no debería arrancarse mientras el clúster está arriba.
- Las imágenes del producto, como las construye `make up`: `make up` y luego `make down` (las imágenes se quedan), o
  `docker compose build api worker simulator web`.
- El puerto 8704 libre en 127.0.0.1.

## Paso a paso

1. `make cluster-up`. La primera vez, `make cluster-tools` descarga kind, kubectl, Terraform y los charts de
   Argo Rollouts y de Strimzi en `bin/`, cada uno en su versión fijada y cotejado con la suma de comprobación que
   publica su proyecto ([ADR 196](../adr/0196-the-clusters-tools-downloaded-pinned-and-checked.md)); no se instala
   nada en el sistema ni se escribe nada en la carpeta personal. Luego Terraform crea el clúster en una red de Docker
   propia, carga las imágenes en su nodo ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md)), crea
   el namespace, PostgreSQL, Kafka, los Secrets y la entrada, e instala el chart, cuyos trabajos de migración corren antes
   que cualquier servicio. Cada carga de trabajo se espera según sus sondas, y el primer pod que no puede arrancar
   detiene el comando, que lo nombra y dice por qué
   ([ADR 203](../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)). Termina con las direcciones, la
   cuenta de usuario sintética y el tiempo que tardó.
2. `make demo ON=cluster` carga los datos de demostración sintéticos, las personas por SQL en el pod de la base de
   datos y lo demás a través de la entrada; se puede repetir sin riesgo.
3. Abre <https://payments-ledger.localhost:8704> e inicia sesión como `demo@example.com`, contraseña `password`. El
   certificado lo firma una autoridad propia del entorno: el navegador avisa una vez, salvo que confíes en el
   certificado de la autoridad, `target/cluster/authority.crt`
   ([ADR 201](../adr/0201-an-https-entrance-of-the-environments-own.md)). Lo que se abre es el mismo panel de la pila
   de desarrollo, con los mismos datos de demostración, por HTTPS: la sección Simulador, la API
   (<https://payments-ledger.localhost:8704/api/v1>) y su documento OpenAPI (`/api/v1/openapi`) están en la misma
   dirección. Para curl: `export CURL_CA_BUNDLE=target/cluster/authority.crt`, desde la carpeta del repositorio.
4. Las operaciones de la pila de desarrollo aceptan `ON=cluster`: `make invariants`, `make events`, `make seals`,
   `make seals-verify`, `make projection-fingerprint`, `make reprocess-failed`, `make drill-on` y `make drill-off`
   corren en los propios pods del clúster, y cada una nombra el pod y la versión en que corre; `make logs ON=cluster`
   sigue los registros de los pods del namespace del producto, y `make ps ON=cluster` los lista.
   `make projection-rebuild ON=cluster` corre solo donde el worker de la proyección de movimientos tiene una réplica,
   y dice cómo escalarlo a una y cómo devolverlo a las que tenía; en la forma azul-verde se niega mientras un cambio
   de versión está en curso ([Cambios de versión](versions.md)).
5. kubectl, como lo imprime el final de `make cluster-up`:
   `bin/kubectl-v1.37.0 --kubeconfig target/cluster/kubeconfig --context kind-payments-ledger --namespace payments-ledger get pods`.
6. Un cambio en el producto: construye otra vez sus imágenes (`make up`, luego `make down`) y corre otra vez
   `make cluster-up`. Las imágenes se cargan con un tag nuevo, y el chart se actualiza: las migraciones corren otra vez
   antes de los pods nuevos. En la forma azul-verde (más abajo), una versión cambia solo con `make cluster-change`;
   `make cluster-up` conserva la versión que sirve, la forma y, salvo que `CLUSTER_ANALYSIS` nombre otras, las
   ventanas de los análisis.
7. `make cluster-down` destruye todo con Terraform, el clúster al final y sus datos con él, y luego comprueba que no
   quede nada de él: ningún contenedor, red, volumen ni contexto de kubeconfig. No hace daño cuando no hay nada arriba.

`make test-cluster` hace todo esto desde cero hasta no dejar nada, con sus comprobaciones, como lo hace el CI en cada
cambio ([Pruebas](../testing.md)).

## Dos versiones a la vez

`make cluster-up CLUSTER_BLUE_GREEN=on` levanta el clúster en la forma azul-verde del chart, con la observabilidad
dentro, cuyo Prometheus leen los análisis, y el controlador de Argo Rollouts en un namespace propio
([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md),
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)). Con un nodo, cada servicio corre ahí una
réplica, para que dos versiones quepan en el nodo durante un cambio. `CLUSTER_ANALYSIS=rehearsal` les da a los
análisis sus ventanas cortas, para un ensayo; las de operación son las predeterminadas. Un clúster que está arriba
conserva su forma, la versión que sirve y, salvo que `CLUSTER_ANALYSIS` nombre otras, sus ventanas: para otra forma,
primero `make cluster-down`. [Cambios de versión](versions.md) dice cómo cambia una versión, qué ves y cómo volver atrás.

## Tres nodos, si se piden

`make cluster-up CLUSTER_NODES=3` hace el clúster de tres nodos, y su Kafka de tres brókeres, uno en cada nodo, a
cargo del operador de Strimzi ([ADR 262](../adr/0262-three-brokers-and-the-copies-of-an-event.md) a
[265](../adr/0265-the-authority-of-kafkas-certificates.md)). Es donde corren [los experimentos de caos](chaos.md), con
la forma azul-verde (`make chaos-up`), y está apagado por defecto. Un clúster que está arriba conserva los nodos que
tiene.

- **Kafka** es la versión 4.2 y pide TLS, y un usuario y una contraseña de cada servicio, como
  [el entorno de la nube](cloud.md) describe su Kafka. Cada evento está en los tres brókeres, y una escritura se
  confirma cuando dos lo tienen.
- **Dónde corren los pods.** Cada nodo tiene un bróker y un controlador de Kafka. Lo que es único se queda en el
  primero: PostgreSQL, la entrada, la observabilidad y los operadores de Kubernetes. Los pods del producto se reparten entre los
  otros dos.
- **Qué necesita.** Los tres nodos pueden tomar 20.736 MiB de memoria: Docker debe tener más que eso.

## La observabilidad en el clúster

Apagada por defecto: los servicios no exportan telemetría y no se evalúa ninguna alerta.
`make cluster-up CLUSTER_OBSERVABILITY=on` (o `CLUSTER_BLUE_GREEN=on`, cuyos análisis consultan su Prometheus), que
fija la variable `observability` del entorno (`TF_VAR_observability`), levanta el contenedor de observabilidad y su
Alertmanager dentro del clúster, en un namespace propio, `observability`, y enciende la telemetría de los servicios
hacia su colector (ADR 217). En la forma predeterminada, un `make cluster-up` posterior sin esa opción quita los dos y
apaga otra vez la telemetría; la forma azul-verde los conserva.

- **Igual que en compose.** Las imágenes que fija `compose.yaml` para el contenedor de observabilidad y para
  Alertmanager se cargan en el nodo desde el Docker de esta máquina, como cualquier otra imagen, y una que le falte a
  esta máquina se descarga primero ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md)). El
  contenedor recibe el entorno de compose y los archivos de `deploy/observability` en las rutas donde compose los
  monta: los parámetros del colector, de Prometheus, de Tempo y de Loki, las reglas y las ventanas de operación, las
  fuentes de datos de Grafana y los tableros. Alertmanager corre con el comando y los parámetros de compose, y envía
  sus notificaciones al colector, como en compose.
- **Sus datos** se quedan en el pod, en una carpeta de 2 GiB como mucho, dentro de la conservación propia de cada
  programa, y se van con el pod. El contenedor toma 2 GiB de memoria, como en compose, y Alertmanager, 64 MiB.
- **Su propia Pod Security.** Su imagen todo en uno arranca sus programas como root y escribe dentro de sus propias
  carpetas ([ADR 177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)): su namespace hace
  cumplir el nivel `baseline` y avisa del nivel `restricted`. El contenedor corre sin capacidades y sin poder escalar
  privilegios; Alertmanager se atiene a `restricted`, y también el namespace del producto.
- **Terraform espera a los dos** según sus sondas antes de instalar o actualizar el chart.
- **Grafana** se alcanza con un port-forward, desde la carpeta del repositorio:
  `bin/kubectl-v1.37.0 --kubeconfig target/cluster/kubeconfig --context kind-payments-ledger --namespace observability port-forward --address 127.0.0.1 service/observability 8703:3000`,
  y luego <http://127.0.0.1:8703>, la misma dirección que en compose, con los tableros en la carpeta Payments ledger.
  `make cluster-up` lo imprime al final, y la salida `grafana` del entorno lo guarda mientras el contenedor está
  arriba. Prometheus (9090), Tempo (3200) y Loki (3100) están en el mismo Service, para un port-forward propio.
- **Quién llega a quién**, según las políticas de red
  ([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)): el puerto OTLP del colector, 4318, solo
  admite la API, el worker y el simulador del namespace del producto, y su receptor de notificaciones, 8088, solo
  Alertmanager; Alertmanager solo admite el contenedor de observabilidad, en el 9093. En la forma azul-verde, el puerto
  de Prometheus, 9090, solo admite el controlador de Argo Rollouts, cuyos análisis lo leen
  ([ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)); el ensayo de los cambios de versión
  comprueba que un pod que no tiene nada que hacer ahí no llega a él. Cada uno llega al DNS del clúster y al otro, y a
  nada fuera del clúster. Los servicios envían su telemetría solo al pod del colector: con la telemetría encendida,
  el chart exige que su colector se nombre como el par de sus políticas
  (`networkPolicy.telemetry`, [El chart](chart.md)). Un port-forward no pasa por ninguna política de red.

## Lo que ocupa

Lo que el clúster toma de esta máquina, y hasta cuándo:

| Qué | Cuánto | Hasta |
| --- | --- | --- |
| La memoria del nodo | en la forma azul-verde, con dos versiones arriba en el pico de un cambio, como mucho 5,3 GiB de sus 12 en las corridas del ensayo de los cambios de versión en el portátil de desarrollo, y 5,7 GiB en la primera ejecución del CI ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md)) | `make cluster-down` |
| El controlador de Argo Rollouts, en la forma azul-verde | su imagen, 135 MB ([ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)), cargada en el nodo, y 192 MiB de memoria como mucho; la imagen de las comprobaciones, curl | `make cluster-down` |
| El volumen del nodo: las imágenes cargadas en él, los datos de PostgreSQL y de Kafka | una segunda copia de cada imagen cargada, entre ellas los 2,8 GB de la observabilidad cuando está encendida ([ADR 200](../adr/0200-the-clusters-images-are-loaded-never-pulled.md), [ADR 217](../adr/0217-the-observability-inside-the-local-cluster.md)) | `make cluster-down` |
| La imagen del nodo, `kindest/node:v1.37.0` | cerca de un gigabyte ([ADR 195](../adr/0195-a-local-cluster-on-kind-with-one-node.md)) | se elimina a mano, como cualquier imagen |
| Las herramientas y los proveedores de Terraform, en `bin/`, con el proveedor del entorno de la nube una vez que sus comprobaciones lo han descargado | | se eliminan a mano |
| El estado de Terraform y sus datos de trabajo, el kubeconfig, las cachés de las herramientas y el certificado de la autoridad, en `target/cluster` | | `make cluster-down` elimina el estado, el kubeconfig y el certificado; lo demás se elimina a mano |

## Si no arranca

- **Hay contenedores del proyecto de compose corriendo**: primero, `make down`.
- **Un pod que no puede arrancar** lo nombra `make cluster-up`, que se detiene ahí:
  - su imagen no está en el nodo: corre otra vez `make cluster-up`, que carga cada imagen que tiene esta máquina; una
    imagen del producto que esta máquina no ha construido detiene `make cluster-up` al empezar, y se nombra:
    constrúyela (`make up`, `make down`);
  - no se queda arriba: se imprimen sus últimas líneas; `make logs ON=cluster` o `logs --previous` de kubectl muestran
    más;
  - falta un Secret, una clave o un parámetro: `kubectl describe pod <pod>` dice cuál;
  - falló un trabajo de migración: se imprimen sus últimas líneas. Los servicios conservan su versión anterior; corrige la
    causa y corre otra vez `make cluster-up`.
- **El puerto 8704 está ocupado**: kind no puede publicar la entrada y el clúster no se crea; libera el puerto, y luego
  corre `make cluster-down` y `make cluster-up`.
- **No alcanza la memoria**: el límite del nodo es 12 GB; en WSL, la memoria de Docker es la que WSL le da a su
  máquina.
- **Un `make cluster-up` interrumpido**, o cualquier cosa que haya dejado una corrida fallida: `make cluster-down` lo
  elimina, también un clúster que Terraform no anotó, y comprueba que no quede nada. Un estado que nombra un clúster que
  ya no está empieza otra vez vacío en el siguiente `make cluster-up`.

## Sus valores junto a los de compose

Los valores del clúster son [deploy/chart/values-local.yaml](../../../deploy/chart/values-local.yaml), que el entorno
instala con `environment=local` y el tag de las imágenes.

| Qué | Pila de desarrollo (compose) | Clúster local |
| --- | --- | --- |
| Panel | <http://127.0.0.1:8701> | <https://payments-ledger.localhost:8704> |
| API | <http://127.0.0.1:8700/api/v1> | <https://payments-ledger.localhost:8704/api/v1> |
| Simulador | <http://127.0.0.1:8702/api/v1/transfers> | a través del panel, bajo `/simulator/api/` |
| Telemetría | `make obs-up` (Grafana en el puerto 8703) | apagada; `make cluster-up CLUSTER_OBSERVABILITY=on` levanta el mismo contenedor de observabilidad dentro del clúster (Grafana en el puerto 8703, por un port-forward) |
| El entorno | `LEDGER_ENVIRONMENT: local` | `environment=local`, que fija el Terraform del entorno |
| Los secretos | los valores predeterminados de `compose.yaml`, los ejemplos del repositorio | los mismos valores, en el Secret `payments-ledger-local-only` ([ADR 198](../adr/0198-the-local-state-and-the-example-secrets.md)) |
| PostgreSQL | `postgres:5432`, un contenedor, 60 conexiones | `postgres:5432`, un pod, 150 conexiones ([ADR 199](../adr/0199-one-postgresql-and-one-kafka-of-the-environments-own.md)) |
| Kafka | `kafka:9092`, un bróker | `kafka:9092`, un pod, los mismos parámetros |
| Los servicios | una API, un worker, un servidor del panel, el simulador | dos de la API, dos del worker que corre la proyección de movimientos, uno que entrega los webhooks, uno para la conciliación, dos del panel, el simulador |
| Cookies | sin `Secure`, por HTTP plano | `Secure`, con el prefijo `__Host-`, por HTTPS |
| Proxies en los que confía la API | las redes privadas de Docker, donde está el servidor del panel | la red de los pods: la entrada y el servidor del panel |
| Quién llega a quién | las redes de compose | las políticas de red, que se hacen cumplir ([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)) |
| Procesos | `pids_limit: 512` para cada servicio del producto | el `podPidsLimit: 512` del kubelet para cada pod |
| Reinicios | `restart: "no"` | el clúster reinicia un contenedor que termina; el nodo mismo no arranca ni se reinicia por sí solo |
| Imágenes | construidas por compose | las mismas, cargadas en el nodo con `local-` y sus identificadores, nunca descargadas |
| Datos | volúmenes que se conservan tras `make down` | el volumen del clúster, que se va con `make cluster-down` |

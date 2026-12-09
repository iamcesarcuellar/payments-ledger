# 217. La observabilidad dentro del clúster local, si se pide

[English](../../adr/0217-the-observability-inside-the-local-cluster.md) <!-- source: sha256 f25adba3d9a4068e -->

- Estado: aceptada; modifica [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 197](0197-the-local-environment-described-in-terraform.md) y
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md); modificada por
  [ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md) y
  [ADR 234](0234-the-commands-of-the-changes-of-version.md)
- Fecha: 4 de diciembre de 2026

## Contexto

El clúster local instala el chart con su telemetría apagada (ADR 195 a 203): al chart se le puede decir adónde exportar
(`telemetry.otlpEndpoint`), y nada en el clúster la recibe. Los objetivos, los tableros y las alertas son código que
corre el contenedor de observabilidad de compose (ADR 209, 211, 212, 216). El mismo código tiene que correr en el
clúster: si se pide, apagado por defecto, con la misma imagen y los mismos archivos que compose, y con la telemetría de
los servicios saliendo de ellos solo hacia ese colector. El ensayo del despliegue, que el CI corre en cada cambio,
tiene que probar que una traza completa y las señales de los objetivos llegan ahí, sin alargar el CI.

## Opciones consideradas

1. Dejar la observabilidad fuera del clúster, y comprobar la telemetría solo en compose.
2. Los charts propios de las herramientas de observabilidad (Prometheus, Tempo, Loki, Grafana y un Alertmanager, cada
   uno con su operador de Kubernetes o su chart): otras imágenes, parámetros distintos de los de compose, varios
   gigabytes más, y charts que descargar.
3. El contenedor de observabilidad de compose y su Alertmanager, con las mismas imágenes que tiene el Docker de esta
   máquina, cargadas en el nodo, y los mismos archivos de `deploy/observability`, por medio de un módulo del Terraform
   del entorno local, en un namespace propio, cuando se pida.

## Decisión

La opción 3.

- **Si se pide.** `CLUSTER_OBSERVABILITY=on` (`make cluster-up`, `make test-cluster`; el CI lo fija) le da valor a la
  variable `observability` del entorno local. Con ella apagada, el clúster es como antes. Un `make cluster-up`
  posterior sin esa opción quita la observabilidad y apaga otra vez la telemetría.
- **El mismo contenedor.** Las imágenes que fija compose.yaml para el contenedor de observabilidad y para Alertmanager
  se cargan en el nodo desde el Docker de esta máquina, como cualquier otra imagen (ADR 200): no se descarga una
  segunda copia. El módulo `deploy/terraform/modules/observability` monta los archivos de `deploy/observability` como
  ConfigMaps en las rutas donde compose los monta, le da al contenedor el entorno de compose (una prueba compara los
  dos), su límite de memoria de 2 GiB, y una carpeta de 2 GiB en el pod para sus datos, que se van con el pod. Un
  cambio en uno de los archivos reemplaza el pod. Alertmanager corre con el comando y los parámetros de compose, y le
  notifica al receptor de prueba local del colector (ADR 214).
- **Un namespace propio.** La imagen todo en uno arranca sus programas como root y escribe en sus propias carpetas
  (ADR 177), algo que rechaza el namespace del producto, `restricted`. El namespace `observability` hace cumplir el
  nivel `baseline` de Pod Security y avisa del nivel `restricted`; el contenedor corre sin capacidades y sin poder
  escalar privilegios, y Alertmanager se atiene a `restricted`.
- **La telemetría sale solo hacia el colector.** El chart recibe `telemetry.enabled`, la dirección del colector, y los
  pods del colector como el único par de `networkPolicy.telemetry`. El esquema del chart rechaza la telemetría
  encendida, con las políticas encendidas, sin ese par: una lista vacía abriría el puerto del colector hacia cualquier
  dirección. La política propia del colector solo admite OTLP desde la API, el worker y el simulador del producto, y
  las notificaciones de Alertmanager en su puerto; los dos llegan al DNS del clúster y el uno al otro, y a nada fuera
  del clúster.
- **Grafana** se alcanza con un port-forward en 127.0.0.1:8703, la dirección de compose (la salida `grafana` del
  entorno).
- **El ensayo** (`deploy/test/cluster.sh`) lo comprueba en dos pasos que ya corren: `telemetry`, a través de
  port-forwards a Tempo y a Prometheus, encuentra una traza de un movimiento que va desde la solicitud a la API,
  pasando por la publicación del publicador, hasta el consumo del worker, y le pide a Prometheus el indicador de cada
  objetivo y las mediciones a partir de las cuales se calculan; `policies` prueba que el worker llega al puerto OTLP
  del colector y que un pod que no es del producto no llega. Los dos sondean con un límite, y nombran lo que no llegó.

La opción 1 deja sin probar la telemetría del chart y su política de red. La opción 2 probaría parámetros distintos de
los que versiona el repositorio, y cuesta más de lo que el nodo puede dar.

## Consecuencias

- Con la observabilidad encendida, el nodo tiene 2 GiB más de límites de memoria de las cargas de trabajo y los 2,8 GB
  de la imagen en su disco; [el clúster local](../operations/cluster.md) da lo que ocupa, medido. El límite de memoria
  del nodo, lo máximo que suman los límites de las cargas de trabajo con el plano de control y un margen (ADR 195), es
  12 GB en lugar de 10: el nodo se crea una vez, y la observabilidad se puede encender después.
- El ensayo del CI corre con ella encendida, en su nodo de cuatro procesadores (ADR 219); su imagen sale de la caché
  del CI de las imágenes fijadas, como las demás.
- El módulo copia el entorno de compose en vez de leer compose.yaml, cuyas anclas Terraform no resuelve:
  `ObservabilityAsCodeTest` falla cuando difieren.
- Los datos de la observabilidad dentro del clúster duran lo que dure su pod: es un lugar para mirar durante un ensayo
  o una demostración, no un almacén.

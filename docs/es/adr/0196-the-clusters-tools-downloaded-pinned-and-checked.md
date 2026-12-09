# 196. Las herramientas del clúster, descargadas en su versión fijada y comprobadas

[English](../../adr/0196-the-clusters-tools-downloaded-pinned-and-checked.md) <!-- source: sha256 20ce16b31bbee497 -->

- Estado: aceptada; modificada por [ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md) y
  [ADR 263](0263-strimzis-operator-runs-the-three-brokers.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El clúster local (ADR 195) y su entorno (ADR 197) necesitan kind, kubectl y Terraform en la máquina que los corre, un
portátil o el runner del CI. No se puede instalar nada en el sistema ni escribir nada en la carpeta personal
del usuario (`~/.kube`, `~/.terraform.d`, `~/.config`, `~/.cache`), y una herramienta debe ser la misma, byte por
byte, dondequiera que corra. kind crea sus nodos a través de Docker, y ningún contenedor del repositorio monta el
socket de Docker.

## Opciones consideradas

1. Cada herramienta desde el gestor de paquetes del sistema.
2. Cada herramienta en un contenedor: kind necesitaría el socket de Docker montado en él.
3. Cada herramienta desde el archivo que publica su proyecto, en una versión fijada, cotejada con el SHA-256
   que publica su proyecto, en una carpeta propia del repositorio.

## Decisión

La opción 3, como `make cluster-tools` (`deploy/cluster/tools.sh`), que cada comando del clúster corre primero.

- **Fijadas.** `deploy/cluster/tools.env` nombra la versión de cada herramienta y la suma de comprobación del archivo
  que se descarga para Linux en x86-64: kind v0.33.0 (el archivo de su versión publicada), kubectl v1.37.0
  (la versión que corre el clúster, del sitio donde Kubernetes publica sus versiones) y Terraform 1.17.3 (el archivo
  que publica HashiCorp). El Makefile y los scripts leen el mismo archivo.
- **Comprobadas.** Una descarga cuya suma de comprobación no coincide se elimina, y el comando falla y nombra el
  archivo. Solo corren curl, sha256sum y unzip.
- **Guardadas aparte.** Los programas van a `bin/` (git lo ignora), cada uno con un nombre que lleva su versión, así
  que otra versión es otro archivo y un programa que ya está ahí no se descarga otra vez. Cada herramienta tiene su
  carpeta personal dentro de `target/cluster`: el kubeconfig, la caché de kubectl, los datos de Terraform,
  la caché de sus proveedores y sus parámetros (`deploy/terraform/terraform.rc`, sin comprobar si hay una versión más
  nueva), los parámetros y las cachés de Helm cuando los usa el proveedor de Terraform, y los archivos temporales.
  Docker sigue leyendo los parámetros propios de la máquina. Cada comando de kubectl nombra el contexto del clúster.
- **Helm** no se descarga: el proveedor de Helm de Terraform lleva la librería de Helm, y las comprobaciones
  del chart conservan su propia imagen (ADR 193).
- **El CI** corre el mismo target de make, con las mismas versiones y las mismas sumas de comprobación.

## Consecuencias

- Una versión nueva de una herramienta es una línea nueva en `tools.env`, con la suma de comprobación que publica su
  proyecto para ella; el archivo viejo se queda en `bin/` hasta que se elimina a mano.
- Las descargas son para Linux en x86-64, la plataforma del portátil y del runner; otra plataforma necesita sus
  propias líneas.
- La comprobación de que no queda nada (`make test-cluster`) compara la carpeta personal de la máquina antes y
  después, y no encuentra nada escrito ahí.

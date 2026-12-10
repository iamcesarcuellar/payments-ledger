# 197. El entorno local descrito en Terraform

[English](../../adr/0197-the-local-environment-described-in-terraform.md) <!-- source: sha256 40c8fec2a53c594e -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md); modificada por
  [ADR 217](0217-the-observability-inside-the-local-cluster.md),
  [ADR 240](0240-in-the-cloud-the-same-chart-on-managed-services.md) y
  [ADR 253](0253-the-cloud-is-tested-without-an-account.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El entorno local es más que el chart: un clúster (ADR 195), las imágenes cargadas en él (ADR 200), una base de datos y
un bróker (ADR 199), los Secrets que nombra el chart (ADR 198), una entrada por HTTPS con un certificado (ADR 201), y el
chart instalado con las imágenes de esta máquina. Cada pieza depende de otras, todo debe levantarse con un comando y
desaparecer con otro, y su descripción debe leerse como se leería la de cualquier otro entorno, con módulos que un
segundo entorno podría reutilizar. La herramienta que la aplica debe ser gratuita para este uso y no pedir
ninguna cuenta.

## Opciones consideradas

1. Un script que corre kind, kubectl y Helm, uno tras otro.
2. Terraform, con un módulo por pieza y un entorno que los reúne, y sus proveedores fijados.
3. OpenTofu en lugar de Terraform.
4. Terraform con un proveedor de un tercero que crea clústeres de kind.

## Decisión

La opción 2. Terraform 1.17.3 (ADR 196), bajo la Business Source License 1.1, que deja gratuito este uso y no pide
ninguna cuenta; OpenTofu, su bifurcación de código abierto bajo la Mozilla Public License 2.0, valida los mismos
archivos en cada cambio, así que la descripción no queda atada a uno de los dos.

- **Módulos** en `deploy/terraform/modules`: `kind-cluster`, `loaded-images`, `postgresql`, `kafka`, `entrance` y
  `product` (el release del chart). **Un entorno**, `deploy/terraform/environments/local`, los reúne, crea el
  namespace, los Secrets y los certificados, y ordena qué depende de qué: el producto va después de la base de datos,
  Kafka, los Secrets y las imágenes.
- **Proveedores**, cada uno en una versión exacta, del registry de HashiCorp: kubernetes 3.6.0, helm 3.3.0, tls 4.4.2
  y local 2.9.1, con sus sumas de comprobación en el `.terraform.lock.hcl` del entorno, que `terraform init` solo lee.
- **El clúster, con el propio programa de kind.** El módulo `kind-cluster` corre el script del repositorio
  (`deploy/cluster/cluster.sh create` y `delete`), el kind que comprobó `make cluster-tools` y que corren todos los
  demás comandos, en lugar de un proveedor de un tercero que traería un kind propio. Las imágenes se cargan de la
  misma forma (ADR 200).
- **Los valores, de su única fuente.** El entorno lee de `compose.yaml` las imágenes que fija, los parámetros de Kafka
  y los secretos de ejemplo, y de `deploy/chart/values-local.yaml`, los valores del chart: ninguno se escribe dos
  veces.
- **El release** espera a los trabajos de migración, que son hooks (ADR 191), y no a las cargas de trabajo: los
  comandos del entorno las esperan según sus sondas y nombran la primera que no puede arrancar (ADR 203).
- **Se comprueba sin un clúster** con la comprobación `terraform` de `make lint` (`deploy/test/terraform.sh`):
  `terraform fmt -check`; `terraform validate` con los proveedores que nombra el lockfile; la revisión de los
  parámetros que hace Trivy, como se revisan los manifiestos del chart (ADR 182); y OpenTofu 1.13.11, que valida una
  copia con los proveedores que publica su propio registry, desde una imagen del proyecto (`deploy/opentofu`) que
  copia su programa de la imagen mínima que publica OpenTofu, fijada por su digest.

## Consecuencias

- La descripción se aplica de verdad solo en esta máquina y en el ensayo del CI; OpenTofu la valida y nunca la aplica.
- La versión nueva de un proveedor es una versión exacta nueva y un lockfile nuevo, que hace
  `terraform init -upgrade` y que comprueba la corrida siguiente.
- Otro entorno sería otra carpeta junto a `local`, con su propio clúster, su base de datos, su Kafka, sus Secrets y su
  certificado, y los mismos módulos `product` y `entrance`; no hay ninguno escrito.

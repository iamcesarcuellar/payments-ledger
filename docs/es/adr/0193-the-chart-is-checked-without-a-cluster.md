# 193. El chart se comprueba sin un clúster

[English](../../adr/0193-the-chart-is-checked-without-a-cluster.md) <!-- source: sha256 9754ebc98b394f18 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md); modificada por
  [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 225](0225-versions-change-blue-green-not-by-percentages.md) y
  [ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El chart (ADR 190) se escribe antes de que exista algún clúster donde instalarlo, y las comprobaciones por las que
pasa cada cambio (ADR 148, 150) deben atrapar un manifiesto que un clúster rechazaría, un valor que genera algo
distinto de lo que se quería, o una sonda, un límite o un parámetro de seguridad que se pierde en un cambio. Esas
comprobaciones corren en contenedores, en un portátil igual que en el CI, y no le agregan ningún trabajo a los seis
que nombran las reglas de main.

## Opciones consideradas

1. Generar el chart y enviar cada manifiesto a la API de un clúster con un dry run.
2. Generar el chart con cada conjunto de valores y comprobar cada manifiesto contra los esquemas publicados de la
   versión de Kubernetes para la que está hecho el chart; probar las plantillas con las pruebas propias del chart;
   revisar los manifiestos con el escáner que ya corre en la auditoría.
3. La opción 2 con otro revisor de buenas prácticas junto a Trivy.

## Decisión

La opción 2, como la comprobación `chart` de `make lint` (`make chart` la corre sola), en `deploy/test/chart.sh`.
Cada paso corre aunque haya fallado uno anterior, y al final se nombran los que fallaron.

- **Tres conjuntos de valores.** Lo mínimo que debe dar un despliegue (`tests/values/required.yaml`), todas las
  funciones encendidas (`tests/values/everything.yaml`: un registry, digests, grupos de workers, telemetría, el
  simulador, pares de cada política de red), y el ejemplo del clúster local (`values-local.yaml` con
  `environment=local`).
- **`lint`**: `helm lint --strict` sobre cada conjunto. **`schema`**: cada conjunto generado, lo que lo comprueba
  contra `values.schema.json`. **`kubernetes`**: cada manifiesto generado, contra los esquemas de Kubernetes 1.37.3,
  en modo estricto (un campo desconocido falla), con kubeconform. **`templates`**: las pruebas propias del chart
  (helm-unittest, `deploy/chart/tests`): lo que genera cada carga de trabajo con los valores por defecto y con todo
  encendido, cada secreto por su referencia, el orden y los hooks de la migración, las políticas de red, y cada valor
  inválido rechazado con el mensaje que lo nombra. **`security`**: la revisión de buenas prácticas de Trivy sobre los
  manifiestos generados, con sus excepciones fechadas como cualquier otra (ADR 182): hoy una, una comprobación que
  no confía en ningún registry nombrado por completo, ya que en qué registries confía un clúster es asunto de su
  propio control de admisión.
- **Las herramientas.** Helm 4.3.2 y helm-unittest 1.3.0 en una imagen del proyecto, `deploy/chart-tools`, construida
  a partir de los archivos que publican sus proyectos, cada uno cotejado con su suma de comprobación publicada: dos
  programas estáticos, sus licencias y el manifiesto del plugin, en una imagen vacía de 133 MB, mientras que la
  imagen que publica el propio plugin pesa 1,2 GB, con los programas de siete plataformas. kubeconform 0.8.0, como su
  imagen publicada. Los esquemas de los objetos de Kubernetes vienen de un commit fijado de su repositorio público y
  se guardan en `target/chart`. Helm corre sin red, sobre el repositorio montado en solo lectura; el plugin escribe
  al lado del chart que prueba, así que las pruebas corren sobre una copia en `target/chart`.
- **Las comprobaciones muerden.** Quitar la sonda de preparación del panel, el límite de memoria de la API, el
  contexto de seguridad del contenedor de la API, la referencia a la contraseña de la API o los trabajos de migración
  hace fallar la comprobación (`templates`, y `security` para el límite y el contexto de seguridad).

## Consecuencias

- Validado sin un clúster quiere decir generado con sus valores y aceptado por los esquemas de una versión de
  Kubernetes y por las pruebas propias del chart: no quiere decir que un clúster lo haya corrido.
- Una versión nueva de Kubernetes contra la cual validar es una versión nueva en `deploy/test/chart.sh` y, si sus
  esquemas son más nuevos que el commit fijado, un commit más nuevo; el chart pide 1.34 o posterior (ADR 190).
- El trabajo del análisis estático construye la imagen de las herramientas y descarga los esquemas en cada ejecución.

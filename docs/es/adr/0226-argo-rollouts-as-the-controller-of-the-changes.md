# 226. Argo Rollouts como el controlador de los cambios de versión

[English](../../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md) <!-- source: sha256 c03bf937c1f14298 -->

- Estado: aceptada; modifica [ADR 193](0193-the-chart-is-checked-without-a-cluster.md) y
  [ADR 196](0196-the-clusters-tools-downloaded-pinned-and-checked.md)
- Fecha: 5 de diciembre de 2026

## Contexto

La forma azul-verde ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)) necesita algo en el clúster que
suba la versión nueva al lado de la que sirve, apunte a ella un Service propio, la mida contra los objetivos en
Prometheus antes y después del paso a la versión nueva, le pase el tráfico y lo devuelva cuando un indicador deje de
cumplirse. Tiene que ser gratuito, no necesitar ninguna cuenta ni clave, instalarse desde Terraform como el resto del
entorno local ([ADR 197](0197-the-local-environment-described-in-terraform.md)), y correr con imágenes cargadas en el
nodo ([ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md)).

## Opciones consideradas

1. Scripts propios alrededor de Helm y kubectl: dos releases y un Service que se cambia a mano. Cada estado de un
   cambio (a medias, cancelado, después de un rollback) nos tocaría modelarlo y mantenerlo consistente.
2. Flagger (Apache-2.0): análisis contra Prometheus, pero copia cada Deployment en uno primario y uno canario, su
   tráfico de prueba viene de un generador de carga propio, y su azul-verde sin una malla de servicios es un modo de su
   despliegue canario.
3. Argo Rollouts (Apache-2.0): un Rollout es la plantilla de pods de un Deployment con una estrategia; su azul-verde
   tiene un Service activo y uno de vista previa, análisis antes y después de la promoción (AnalysisTemplates) con un
   proveedor de Prometheus y uno de Job, una cancelación que devuelve el tráfico, y un estado que los comandos pueden
   leer. Leído en su documentación de la v1.10, el 5 de diciembre de 2026.

## Decisión

La opción 3: Argo Rollouts v1.10.2, desde su chart argo-rollouts 2.43.12. `make cluster-tools` descarga el chart desde
la versión publicada del proyecto y lo coteja con el digest que publica el índice de su repositorio
(SHA-256 `168cc101a210affb29bfe6c1e84db5675d77432592974caa346ad999a3429c5e`); la imagen del controlador,
`quay.io/argoproj/argo-rollouts:v1.10.2` (135 MB), está fijada por tag y digest en `compose.yaml` y se carga en el
nodo. El módulo de Terraform `deploy/terraform/modules/rollouts` lo instala en un namespace propio que solo admite pods
restringidos: una réplica, sus CRDs instalados con él y eliminados con él, sin roles agregados, sin los roles de los
proveedores, sin tablero, registros en JSON, sus propias métricas apagadas, de 25m a 500m de procesador y 192 MiB de
memoria.

## Consecuencias

- La forma azul-verde del chart necesita los CRDs de Argo Rollouts; la forma gradual no necesita nada nuevo.
- Las comprobaciones del chart no pueden validar un Rollout ni un AnalysisTemplate contra un esquema sin conexión:
  kubeconform se salta esos dos tipos, y las pruebas unitarias del chart comprueban sus campos.
- El controlador lee Prometheus a través de una regla de red que solo lo admite a él
  ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)).
- Una versión nueva del controlador se fija a mano en `compose.yaml` y en `deploy/cluster/tools.env`.

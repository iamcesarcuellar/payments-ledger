# 246. Las imágenes vienen del registry de la cuenta de AWS

[English](../../adr/0246-the-images-come-from-the-accounts-registry.md) <!-- source: sha256 bc1fdf457510c988 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

El clúster corre nueve imágenes: las cuatro del producto (la API, el worker, el simulador y el panel) y cinco de lo que
está a su lado (el servidor web de la entrada, el contenedor de la observabilidad, Alertmanager, Argo Rollouts y curl,
que envía el tráfico de las comprobaciones). En el portátil están en Docker y se cargan en el nodo. Las del producto no
se han publicado: se publicarán y se firmarán con la primera versión (ADR 194). Las demás están en dos registries
públicos.

## Opciones consideradas

1. Cada imagen desde donde se publica: un nodo que arranca depende de tres registries, que pueden limitar con qué
   frecuencia se les pide.
2. El registry de la cuenta de AWS, ECR, como una caché que trae cada una de su origen la primera vez.
3. ECR, adonde quien despliega copia cada imagen.

## Decisión

La opción 3. Un repositorio por imagen, donde un tag se escribe una vez y nunca más, cifrado con la clave del entorno y
escaneado cuando llega una imagen; lo que queda sin tag se borra después de una semana. Las imágenes del producto se
nombran también por sus digests: el chart corre exactamente las imágenes cuyas firmas comprobó quien despliega. Las que
están a su lado, por los tags que fija `compose.yaml`, que son las que corre el portátil.

## Consecuencias

- Los nodos descargan de un solo lugar, con un permiso que solo descarga (ADR 252), y una imagen que desaparece de su
  origen no detiene a un nodo.
- Copiar nueve imágenes es un paso del primer despliegue, y copiar cuatro, un paso de cada versión. Se copian con una
  herramienta que conserva el digest, para que la imagen que se comprobó sea la que corre.
- Las imágenes son para x86-64, y los nodos también. Las máquinas Arm son más baratas
  ([el costo](../operations/cloud-cost.md)) y necesitarían las imágenes construidas para las dos.
- Hasta que se publique la primera versión no hay nada que copiar: nadie podría desplegar todavía.

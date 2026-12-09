# 249. El estado de la nube, en un bucket de la cuenta de AWS

[English](../../adr/0249-the-clouds-state-in-a-bucket-of-the-account.md) <!-- source: sha256 8cce0034679fd989 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

El estado de Terraform dice lo que creó y lo que cambiaría después. En el portátil es un archivo que va con el clúster
(ADR 198). Un entorno en una nube sobrevive a la máquina desde la que se aplicó, y varias personas pueden aplicarlo,
nunca dos a la vez.

## Opciones consideradas

1. Un archivo en la máquina de alguien.
2. Un servicio que guarda estados: otra cuenta de usuario, con una empresa más.
3. Un bucket de la cuenta de AWS, S3, con una tabla de DynamoDB para el bloqueo: un recurso más, para lo que hoy hace
   el bucket.
4. Un bucket de la cuenta de AWS, con el bloqueo como un archivo al lado del estado.

## Decisión

La opción 4: el backend `s3` de Terraform con `use_lockfile`. El código solo dice que el estado está en un bucket; cuál,
lo dice un archivo que git ignora, como muestra `examples/backend.hcl`. El bucket se crea a mano, una vez, versionado,
cifrado y cerrado al público: no lo puede crear el Terraform cuyo estado guarda.

## Consecuencias

- El estado no guarda ningún secreto (ADR 245), pero nombra todo: quien lo lee conoce el entorno.
- Las versiones son el camino de vuelta desde un estado dañado por un apply que murió.
- Cada comprobación del repositorio corre sin estado (`terraform init -backend=false`), y ninguna puede llegar a uno.
- Nadie ha creado el bucket.

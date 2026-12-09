# 198. El estado local y los secretos de ejemplo

[English](../../adr/0198-the-local-state-and-the-example-secrets.md) <!-- source: sha256 0f76797ac51804b9 -->

- Estado: aceptada; modificada por [ADR 240](0240-in-the-cloud-the-same-chart-on-managed-services.md)
- Fecha: 3 de diciembre de 2026

## Contexto

Terraform guarda un estado de lo que creó (ADR 197), y ese estado contiene cada valor que recibió o que generó: aquí,
los secretos de ejemplo de la pila local y las claves privadas del certificado de la entrada y de la autoridad que lo
firma (ADR 201). El chart toma sus secretos solo por referencia a Secrets que existen (ADR 192), y acepta los valores
de ejemplo del repositorio solo en un entorno que dice que es local (ADR 160). Un estado guardado en cualquier lugar
que no sea esta máquina necesitaría una cuenta.

## Opciones consideradas

1. El estado en un backend remoto, bloqueado y cifrado.
2. El estado en esta máquina, en una carpeta que git ignora, destruido con el entorno.
3. Los Secrets creados a mano con kubectl antes de la instalación, fuera de Terraform.

## Decisión

La opción 2.

- **El estado** es `target/cluster/terraform/terraform.tfstate` (el backend local, cuya ruta se le da a
  `terraform init`), junto a los datos de trabajo de Terraform; git ignora la carpeta, y `make cluster-down` destruye
  lo que describe. Un estado que nombra un clúster que ya no está (eliminado sin Terraform) empieza otra vez vacío.
- **Los secretos de ejemplo** son un solo Secret, `payments-ledger-local-only`, que el entorno crea a partir del valor
  predeterminado de cada variable de `compose.yaml` (los mismos ejemplos con los que corre la pila de desarrollo, cada
  uno terminado en `-local-only`), bajo las claves que lee el chart. `deploy/chart/values-local.yaml` lo nombra para
  cada secreto que toma el chart, y el entorno instala el chart con `environment=local`: los servicios arrancan con
  esos valores solo porque el entorno dice que es local. El mismo chart y las mismas imágenes, con los mismos valores
  bajo un Secret de otro nombre, en un entorno que no dice que es local, no quedan listos, y cada servicio dice qué
  parámetro hay que darle (el `guard` de `make test-cluster`).
- **Las claves de los certificados** las genera el proveedor tls de Terraform, y viven en el estado y en un Secret del
  namespace; solo el certificado de la autoridad se escribe fuera del clúster, en `target/cluster/authority.crt`, para
  las comprobaciones y para quien elija confiar en él.

## Consecuencias

- Quien lee el estado, o los Secrets del namespace, lee los valores de ejemplo y las claves: los dos son de esta
  máquina y del repositorio, nunca de un entorno real.
- Un entorno que no es local da sus propios Secrets, creados por quien lo opera, y guarda su estado donde elija su
  equipo: ninguna de las dos cosas se escribe aquí.
- Ningún manifiesto, ConfigMap ni entorno de un contenedor lleva el valor de un secreto; el ensayo comprueba cada
  objeto del namespace y el release que guarda Helm.

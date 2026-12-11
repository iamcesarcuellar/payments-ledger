# 194. Las imágenes se firman y reciben sus atestaciones con la primera versión

[English](../../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md) <!-- source: sha256 2f6a602ff5b0046c -->

- Estado: aceptada; modificada por [ADR 303](0303-the-inventories-are-attested-by-actions-attest.md)
- Fecha: 3 de diciembre de 2026

## Contexto

Ninguna imagen de este proyecto se ha publicado: las pilas construyen las suyas. Quien corre una imagen publicada
necesita saber que se construyó desde este repositorio, desde qué commit y con qué flujo del CI, y qué lleva
(ADR 189), y comprobarlo sin confiar en el registry. La publicación llega con la versión 1.0.0; el flujo que la hará
se escribe ahora, para que se revise y se valide con lo demás, y corre por primera vez entonces.

## Opciones consideradas

1. Firmar con un par de claves (cosign), con la clave privada guardada como un secreto del repositorio.
2. Firmar sin una clave guardada, con la identidad propia del flujo a través de Sigstore, usando cosign en el flujo.
3. Las atestaciones de artefactos de GitHub: la procedencia de la construcción y el inventario de componentes,
   firmados sin una clave guardada, con la identidad del flujo a través de Sigstore,
   por las propias acciones de GitHub.

## Decisión

La opción 3: `.github/workflows/release.yml`. Corre solo a mano (`workflow_dispatch`, con la versión), nunca
cuando se suben cambios ni según un horario, y solo sobre el tag de esa versión (`v1.0.0`), en un commit cuyo CI
pasó; rechaza cualquier otra cosa antes de construir.

1. **Construir y probar.** `make test-stack` construye las cuatro imágenes desde el tag, con la versión y el commit
   en sus etiquetas (ADR 188), y las corre como la pila de pruebas; luego se guarda el identificador de cada imagen.
2. **Inventario.** `make sbom` escribe el inventario de cada imagen (CycloneDX, ADR 189).
3. **Publicar lo que se probó.** Cada imagen se sube a los paquetes del repositorio
   (`ghcr.io/iamcesarcuellar/payments-ledger-<image>:<version>`) solo si su identificador es el que se probó;
   se guarda su digest.
4. **Generar las atestaciones.** La procedencia de las cuatro imágenes (`actions/attest-build-provenance`) y el
   inventario de cada una (`actions/attest-sbom`), cada atestación firmada con la identidad del flujo a través de
   Sigstore y guardada por GitHub junto al repositorio, por el digest de la imagen. No se guarda ninguna clave en
   ninguna parte: la firma queda atada a este repositorio, a este flujo y al tag sobre el que corrió.

Solo se usan las propias acciones de GitHub, fijadas por sus commits completos, como en el CI (ADR 150); solo
el trabajo recibe los permisos para escribir paquetes y atestaciones y para pedir su identidad.

**Lo que necesita para correr**: el tag de una versión sobre un main cuyo CI pasó, y la autorización para publicar; los
paquetes se hacen públicos una vez publicados. Se valida como flujo del CI con actionlint, en `make lint`.

**Cómo comprueba una imagen quien la descarga**, con la línea de comandos de GitHub:

```sh
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger --predicate-type https://cyclonedx.org/bom
```

El primero comprueba la procedencia (qué repositorio, flujo, commit y tag construyeron la imagen de ese digest); el
segundo, la atestación de su inventario. Luego se le da ese digest al chart (`images.api.digest`), para que el
clúster corra exactamente la imagen comprobada (ADR 190).

## Consecuencias

- No se publica ni se firma nada hasta la 1.0.0, y nada dice lo contrario.
- Una firma dice quién construyó una imagen y a partir de qué; no que la imagen no tenga ninguna vulnerabilidad.
- La instancia pública de Sigstore anota cada firma en su registro público de transparencia, como lo hace con cada
  repositorio público que genera atestaciones.

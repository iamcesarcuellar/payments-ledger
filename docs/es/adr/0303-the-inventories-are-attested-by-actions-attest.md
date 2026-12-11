# 303. Los inventarios reciben sus atestaciones de actions/attest

[English](../../adr/0303-the-inventories-are-attested-by-actions-attest.md) <!-- source: sha256 c537bed5589a5887 -->

- Estado: aceptada; modifica [ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)
- Fecha: 11 de diciembre de 2026

## Contexto

`release.yml` escribía la atestación del inventario de cada imagen con `actions/attest-sbom`
([ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)). En la corrida de la versión 1.0.0, sus
cuatro pasos advirtieron que la acción está en desuso: GitHub la juntó con `actions/attest` en la versión 4.0.0 de
esta, y `actions/attest-sbom` ahora solo llama a `actions/attest` con las mismas entradas, después de imprimir esa
advertencia. Las atestaciones de 1.0.0 se hicieron y son válidas. El flujo solo corre sobre el tag de una versión y
publica lo que construye, así que no se puede probar sin publicar.

## Opciones consideradas

1. Mantener `actions/attest-sbom` hasta que GitHub la retire.
2. `actions/attest`, la acción que GitHub indica en su lugar, con las mismas entradas.
3. Escribir las atestaciones con una herramienta de otro origen, como cosign, dentro del flujo.

## Decisión

La opción 2. Los cuatro pasos que escriben las atestaciones de los inventarios usan `actions/attest` 4.2.2, fijada por
su commit completo (`1e69f48acb82d1966a394da916b4c1698aa569d6`), con las entradas que tenían: el nombre de la imagen en
el registry (`subject-name`), su digest publicado (`subject-digest`) y su inventario (`sbom-path`). Leída en su
documentación y en su código, frente a la 4.1.0, la versión que la acción en desuso llamó para 1.0.0:

- **Tipo**: un inventario en CycloneDX da el tipo de predicado `https://cyclonedx.org/bom`, con el inventario entero
  como predicado; el código que lo hace es el mismo en las dos.
- **Sujeto**: el nombre y el digest que se le dan. La 4.2.2 también acepta los demás digests de SHA-2, y solo lee la
  lista de artefactos del runner cuando no se le da ningún sujeto.
- **Dónde queda**: firmada con la identidad del flujo por medio de la instancia pública de Sigstore, y guardada en las
  atestaciones del repositorio. Ninguna de las dos versiones la sube al registry si no se pone `push-to-registry`, que
  el flujo no pone, y sin eso ninguna escribe lo que pide `create-storage-record`.

La acción en desuso subía a 32 KB el límite de Node para los encabezados de una respuesta, por los registries que
responden con encabezados largos cuando se les sube una atestación; sin esa subida, los pasos no lo necesitan.
`actions/attest-build-provenance`, que escribe la atestación de la procedencia, también envuelve a `actions/attest`,
pero GitHub no la ha declarado en desuso y deja que los flujos que ya la usan la conserven: se queda.

## Consecuencias

- Para quien verifica una imagen, nada cambia: el mismo comando, con
  `--predicate-type https://cyclonedx.org/bom`, verifica los inventarios de 1.0.0 y los de la próxima versión.
- La corrida deja de advertir. El cambio se comprueba con actionlint en `make lint` y leyéndolo; lo prueba su primera
  corrida, la de la próxima versión.
- Una `actions/attest` más nueva llega con la ronda de Dependabot para las acciones, como cualquier otra acción
  (ADR 302).

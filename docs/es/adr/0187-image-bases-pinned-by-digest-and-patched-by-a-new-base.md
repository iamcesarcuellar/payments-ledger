# 187. Bases de las imágenes fijadas por digest, parcheadas con una base nueva

[English](../../adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) <!-- source: sha256 b84297057c9b1ea3 -->

- Estado: aceptada; modifica [ADR 10](0010-container-images.md), [ADR 148](0148-static-analysis-every-warning-is-an-error.md) y [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md); modificada por
  [ADR 302](0302-dependabot-proposes-version-updates-once-a-month.md)
- Fecha: 3 de diciembre de 2026

## Contexto

Las imágenes que construye este proyecto (los tres servicios de Java y el panel) partían de bases fijadas solo por su
tag, nombradas en `compose.yaml` y pasadas a los Dockerfiles (ADR 10), y cada etapa de ejecución corría `apk upgrade`
en cada construcción. Un tag se mueve cuando quien lo publica lo reconstruye, y la actualización tomaba lo que tuviera
ese día el repositorio de la distribución: dos construcciones del mismo commit podían llevar paquetes distintos, y la
imagen que pasó las pruebas no era necesariamente la imagen que se construía otra vez después. Dependabot no vigilaba
las bases: `compose.yaml` las nombra en anclas, que Dependabot lee pero no puede escribir (ADR 150). Los parches del
sistema de una base solo llegaban por esa actualización, sin que nadie los viera.

## Opciones consideradas

1. Conservar el tag y la actualización en cada construcción.
2. Fijar cada base por su tag y su digest en el `FROM` del Dockerfile, donde Dependabot propone un digest más nuevo;
   tomar los parches del sistema de una base más nueva, nunca de una actualización en cada construcción; y fijar por su
   versión un paquete que la base todavía no trae corregido, con una razón fechada.
3. Pasar a bases de otro proveedor que las reconstruya más seguido, algunas de las cuales piden una suscripción para
   fijar una versión.

## Decisión

La opción 2.

- **Dónde se fija la base.** `backend/Dockerfile` y `web/Dockerfile` nombran cada base por su tag y su digest
  (`eclipse-temurin:25.0.5.1_2-jdk-alpine-3.24@sha256:…`, `node:26.13.1-alpine3.24@sha256:…`,
  `nginx:1.30.8-alpine3.24-slim@sha256:…`). `x-base-images`, en `compose.yaml`, nombra las mismas cadenas, para los
  contenedores que las corren tal como son y para la caché de imágenes del CI; `make lint` falla con un `FROM` de una
  imagen de un registry sin su digest, o con uno que `x-base-images` no nombra igual que el Dockerfile.
- **Cómo llega un parche.** Dependabot lee los dos Dockerfiles cada semana (los lunes, `.github/dependabot.yml`) y
  propone un digest más nuevo del mismo tag, o un tag más nuevo. Su propuesta se aplica a mano en una rama, en el
  Dockerfile y en `x-base-images` a la vez (ADR 150), y pasa por el CI como cualquier cambio. Además de esa revisión
  semanal, `make audit` corre en cada push: una base a la que le apareció un hallazgo alto o crítico lo hace fallar,
  haya o no una corrección publicada (ADR 182), y así se entera uno de una base que hay que reemplazar entre dos
  revisiones semanales.
- **Cuando a la base le falta una corrección.** El paquete se agrega en la versión que cierra el hallazgo, fijada
  (`apk add pkg=version`), justo debajo de una línea `# fix:` que nombra lo que cierra y su fecha de revisión, como
  mucho tres meses adelante, como cualquier excepción de una vulnerabilidad. `make audit` falla con un `apk upgrade`,
  con un `apk add` sin su línea `# fix:` y con una línea cuya fecha ya pasó. La línea se va cuando una base más nueva
  trae la corrección. Hoy la imagen del panel fija `libcrypto3` y `libssl3`, de OpenSSL, en 3.5.10-r0, con revisión a
  más tardar el 4 de enero de 2027.

## Consecuencias

- Dos construcciones de un mismo commit parten de la misma base y agregan los mismos paquetes; lo que cambia una
  imagen es un commit.
- El parche de una base llega a las imágenes como mucho una semana después de publicarse, o de inmediato cuando
  `make audit` falla por él.
- Con un paquete fijado, la imagen deja de construirse cuando el repositorio de la distribución quita esa versión, lo
  que obliga a la revisión que pide la línea `# fix:`: una base más nueva, o el paquete fijado en una versión más
  nueva.
- Lo que hace fallar el CI: el análisis estático, por una base sin su digest o que no se nombra igual en los dos
  lugares; la auditoría, por un hallazgo alto o crítico en una imagen, una actualización durante la construcción, un
  paquete agregado sin su razón o una razón cuya fecha ya pasó.
- Las imágenes que corren tal como se publican (PostgreSQL, Kafka y las herramientas de las comprobaciones) siguen
  fijadas por tag en `x-base-images` y se actualizan a mano (ADR 150).

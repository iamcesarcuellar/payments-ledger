# Las imágenes

[English](../../operations/images.md) <!-- source: sha256 89ae8a58dbf30d4c -->

Qué lleva cada imagen de contenedor y cómo se lista su contenido, para quien las construye, las corre o las audita.

El producto corre cuatro imágenes que construye este proyecto: `payments-ledger-api`, `payments-ledger-worker` y
`payments-ledger-simulator`, desde [backend/Dockerfile](../../../backend/Dockerfile), y `payments-ledger-web`, desde
[web/Dockerfile](../../../web/Dockerfile). Las pilas construyen las suyas; las de una versión se publican con ella
([Publicación](#publicación)).

## Construir una imagen

```sh
docker compose build api worker simulator web     # what make up, make test-stack and make sbom run first
```

- **Las bases** están fijadas en cada Dockerfile por su tag y su digest, y nombradas igual en `x-base-images` de
  `compose.yaml`; `make lint` falla cuando no coinciden
  ([ADR 187](../adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)).
- **Lo que entra** ([ADR 188](../adr/0188-what-each-image-carries-and-what-it-leaves-out.md)): cada imagen empieza
  vacía y toma de su base solo lo que corre su servicio y los archivos que nombran la distribución, con la base de
  datos de paquetes de la imagen base reducida a esos paquetes. Las imágenes Java llevan la librería de C, un
  entorno de ejecución de Java hecho con `jlink` a partir de los módulos que usan los servicios, y las capas del
  servicio; la del panel, nginx y las librerías a las que enlaza, su configuración y el panel compilado. Ni shell,
  ni gestor de paquetes, ni compilador.
- **Capas**: las dependencias se resuelven a partir de los archivos `pom.xml` y del lockfile antes de copiar el código
  fuente, así que un cambio de código reconstruye solo las últimas capas. Los Dockerfiles no usan montajes de caché
  ni heredocs, y se construyen con BuildKit o sin él.
- **Etiquetas**: el commit viene de `LEDGER_REVISION` (el Makefile lo toma de git, con `-dirty` cuando el árbol de
  trabajo tiene cambios sin commit) y la versión, de `LEDGER_VERSION` (`unreleased` por defecto).
- **Lo que descargan las construcciones**: el wrapper de Maven y Maven leen del repositorio público de Maven, o del
  espejo que nombran `MVNW_REPOURL` y `MAVEN_ARGS`, como lo hace el CI
  ([ADR 150](../adr/0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)).

Para ver qué es una imagen, tal como la mide un comando:

```sh
docker image inspect --format '{{.Size}} bytes, {{len .RootFS.Layers}} layers, user {{.Config.User}}' payments-ledger-api
docker image inspect --format '{{json .Config.Labels}}' payments-ledger-api
```

No hay shell que abrir en un contenedor. Para mirar un archivo, cópialo afuera (`docker cp <container>:/path .`);
para el volcado de hilos de un servicio Java, envíale `SIGQUIT` a su JVM (`docker kill --signal=QUIT <container>`) y
lee su salida.

## Cómo llegan los parches

Los parches del sistema de una base llegan con una base más nueva, nunca con una actualización en cada construcción.
Dependabot lee los dos Dockerfiles una vez al mes
([ADR 302](../adr/0302-dependabot-proposes-version-updates-once-a-month.md)) y propone un digest o un tag más nuevo;
el cambio se hace a mano en una rama, en el Dockerfile y en `x-base-images` a la vez, y pasa por el CI. Lee también la fijación de FFmpeg, que
solo corren las imágenes del panel, en `deploy/captures/ffmpeg.Dockerfile`
([ADR 298](../adr/0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)). `make audit` corre cada vez que se
suben cambios: un hallazgo alto o crítico en una imagen lo hace fallar, haya o no una corrección publicada
([ADR 182](../adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md)). Donde la base todavía no trae una
corrección, el Dockerfile fija el paquete en la versión que cierra el hallazgo, justo debajo de una línea de esta
forma (la imagen de contenedor del panel tiene una hoy):

```dockerfile
# fix: <package>=<version> closes <CVE identifier>; review by <date, at most three months ahead>
```

`make audit` falla con una línea así cuya fecha ya pasó, con un paquete agregado sin una y con cualquier
`apk upgrade`. La línea se quita cuando una base más nueva trae la corrección.

## Leer el inventario de una imagen

```sh
make sbom
```

escribe en `target/sbom` (que git ignora) un inventario de componentes por imagen y uno del repositorio, en
CycloneDX 1.7 (JSON), tal como Trivy los encuentra
([ADR 189](../adr/0189-an-inventory-of-components-checked-against-the-licences.md)):

| Archivo | Qué lista |
| --- | --- |
| `payments-ledger-api.cdx.json`, `-worker`, `-simulator` | los paquetes de la base que conserva la imagen (apk), el entorno de ejecución de Java (generic) y las librerías Java del servicio (maven) |
| `payments-ledger-web.cdx.json` | los paquetes de la base que conserva la imagen (apk) y los paquetes del bundle del panel (npm) |
| `repository.cdx.json` | las dependencias del backend, tal como las declaran sus poms, y las del panel, desde su lockfile, incluidas las de su compilación y sus pruebas |

Cada paquete tiene su nombre, su versión, su URL de paquete (`purl`) y las licencias que Trivy le encuentra; en
algunas librerías Java no encuentra ninguna. El entorno de ejecución de Java lo agrega el propio `make sbom`, con
su licencia, porque ninguna base de datos de paquetes lo nombra: su componente lleva la propiedad
`payments-ledger:AddedBy`. Para listar lo que lleva una imagen, o para volver a buscar en ella, más adelante,
vulnerabilidades conocidas solo a partir de su inventario:

```sh
grep -o '"purl": "[^"]*"' target/sbom/payments-ledger-api.cdx.json | sort -u
docker compose --profile checks run --rm -T check-trivy sbom --quiet /repository/target/sbom/payments-ledger-api.cdx.json
```

`make audit` los vuelve a escribir y los compara con [NOTICE](../../../NOTICE), como se dice en
[Pruebas](../testing.md#dependencias-licencias-secretos-e-imágenes).

Un inventario dice lo que una herramienta encontró en una imagen el día en que corrió: no es una certificación,
ni una promesa de que nada en ella sea vulnerable.

## Publicación

`.github/workflows/release.yml`, que se corre a mano sobre el tag de una versión, publica las cuatro imágenes en los
paquetes del repositorio, como `ghcr.io/iamcesarcuellar/payments-ledger-<name>:<version>`, con las atestaciones de su
procedencia y de sus inventarios ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)).
Rechaza un tag cuyo CI no haya pasado, o cuyo commit lleve otra versión
([ADR 301](../adr/0301-the-version-is-one-number-written-by-one-command.md)).

La atestación del inventario de cada imagen la escribe `actions/attest`, la acción que GitHub indica en lugar de
`actions/attest-sbom`, ahora en desuso ([ADR 303](../adr/0303-the-inventories-are-attested-by-actions-attest.md)). Para
quien las lee, las atestaciones quedan como las dejó la versión 1.0.0: una por imagen, del tipo
`https://cyclonedx.org/bom`, cuyo sujeto es el nombre de la imagen en el registry y su digest publicado, firmada con la
identidad del flujo y guardada en las atestaciones del repositorio, no en el registry. Las de 1.0.0 también las escribió
`actions/attest`, llamada por la acción en desuso; el mismo comando verifica esas y las de la próxima versión:

```sh
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger --predicate-type https://cyclonedx.org/bom
```

Sin comprobar hasta que se publique la próxima versión: el flujo solo corre sobre el tag de una versión y publica lo que
construye, así que el cambio de sus cuatro pasos se comprueba con actionlint en `make lint` y leyéndolo, y su primera
corrida será la de la próxima versión.

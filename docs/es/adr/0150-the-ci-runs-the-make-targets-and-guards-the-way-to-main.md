# 150. El CI corre los targets de make del repositorio, y vigila el camino a main

[English](../../adr/0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) <!-- source: sha256 97e1c1ed70e90e53 -->

- Estado: aceptada; modificada por [ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md),
  [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md), [ADR 189](0189-an-inventory-of-components-checked-against-the-licences.md),
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md), [ADR 222](0222-the-stack-job-pulls-the-observability-image.md),
  [ADR 224](0224-only-mains-runs-write-the-ci-caches.md), [ADR 227](0227-every-migration-leaves-the-version-before-working.md),
  [ADR 235](0235-the-ci-rehearses-the-changes-of-version.md), [ADR 237](0237-the-long-runs-note-the-runners-own-speed.md),
  [ADR 271](0271-the-code-analysis-runs-on-every-branch.md), [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md),
  [ADR 281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) y
  [ADR 302](0302-dependabot-proposes-version-updates-once-a-month.md)
- Fecha: 1 de diciembre de 2026

## Contexto

Desde el día en que el repositorio es público, un cambio llega a main solo después de que el CI pasa en una rama, y
main avanza por fast-forward con commits firmados. El CI debe correr lo que corre un portátil, sin ningún secreto, con
el menor acceso que necesita cada trabajo y dentro de un tiempo fijado de antemano. El análisis estático (ADR 148),
las pruebas del núcleo y su cobertura (ADR 149), la pila completa (ADR 143), los contratos (ADR 142), el panel
(ADR 146, 147), y las dependencias, las licencias, los secretos y las imágenes necesitan cada uno un trabajo.

## Opciones consideradas

1. Un CI hecho de las acciones del marketplace (para preparar Java, Node y Docker, para construir imágenes, para
   escanearlas), con los comandos escritos otra vez en el flujo.
2. Cada trabajo corre un target de make del repositorio, en contenedores, como corre en un portátil; el flujo solo
   hace el checkout del código, guarda las cachés y guarda los reportes, con las acciones propias de GitHub fijadas
   por su commit completo.

## Decisión

La opción 2. Una falla en el CI se reproduce en un portátil con el mismo target de make.

- **El flujo** (`.github/workflows/ci.yml`) corre cada vez que se sube cualquier rama, en cada pull request y a mano.
  Sus trabajos: el análisis estático (`make lint`), las pruebas del núcleo con su cobertura (`make coverage`), la pila
  completa (`make test-stack`), los contratos contra main (`make test-contracts`), el panel (`make test-web`), y las
  dependencias, las licencias, los secretos y las imágenes (`make audit`).
- **`make audit`** (`deploy/test/audit.sh`): Trivy busca vulnerabilidades conocidas de gravedad alta o crítica que
  tienen una versión corregida, en los poms, en el lockfile del panel y en las cuatro imágenes que construye este
  proyecto (leídas de archivos que escribe `docker save`, nunca a través del socket de Docker), y licencias de sus
  categorías prohibidas y restringidas entre las dependencias; gitleaks busca secretos en toda la historia de cada
  rama y en los cambios que aún no tienen commit. Trivy descarga su base de datos de vulnerabilidades cuando corre
  (pública, sin cuenta de usuario), y lee los poms de las dependencias del repositorio de Maven del propio proyecto,
  nunca de los repositorios públicos de Maven, que responden a las muchas solicitudes de un escáner rechazando la
  dirección por un tiempo. Lo que gitleaks marca y no es un secreto (identificadores de los ejemplos de los documentos,
  valores inventados de las pruebas) se permite en `.gitleaks.toml`, cada cosa con su motivo; no se apaga ninguna
  regla. Las licencias que Trivy marca y que no obligan a la del propio proyecto (librerías que se ofrecen bajo varias
  licencias a elección, o bajo la GPL con la Classpath Exception) se aceptan en `.trivyignore.yaml`, cada una con su
  motivo; allí nunca se acepta una vulnerabilidad. Las licencias del panel se leen de sus paquetes, no del sistema de
  la imagen de las herramientas, que no se distribuye a ninguna parte.
- **Los paquetes de las imágenes.** Las imágenes que construye este proyecto llevan los paquetes de su imagen base
  hasta las correcciones que Alpine haya publicado cuando se construyen, para que una corrección les llegue antes de
  que se reconstruya la imagen base; y el backend fija las versiones de las librerías de compresión que traen los
  clientes de Kafka en las que corrigen sus vulnerabilidades conocidas.
- **Acciones.** Solo las propias de GitHub: `actions/checkout`, `actions/cache` y `actions/upload-artifact`, y
  `github/codeql-action` en su propio flujo, cada una fijada por su commit completo con su versión al lado.
- **Acceso.** El flujo no otorga nada por defecto; cada trabajo lee el repositorio (`contents: read`) y nada más, y el
  análisis de código también escribe sus hallazgos (`security-events: write`). Ningún trabajo usa un secreto, y el
  checkout no guarda ninguna credencial.
- **Tiempo.** Cada trabajo tiene su límite (de 20 a 60 minutos) y los trabajos corren en paralelo, así que una
  ejecución completa cabe en 60 minutos, el límite de los trabajos más largos. Una ejecución nueva de una rama o de un
  pull request cancela la anterior.
- **Cachés.** El repositorio de Maven, por trabajo: cada ejecución que no se cancela lo guarda bajo una clave propia
  (la huella de los poms y la ejecución), haya fallado o no, y la ejecución siguiente restaura la caché más reciente,
  para que una ejecución que se detiene antes de tener sus dependencias en su lugar nunca deje su repositorio
  incompleto en el lugar de uno completo; GitHub desaloja las más antiguas a medida que dejan de usarse. Una
  ejecución de main no ve las cachés de las ramas, así que la primera ejecución de main empieza sin ninguna. Y las
  imágenes que fija `compose.yaml`, por trabajo, con `compose.yaml` como clave, escritas por `make ci-images-save` y
  cargadas por `make ci-images-load`. Las imágenes que construye este proyecto se construyen otra vez en cada
  ejecución. Guardar una caché nunca es una comprobación: una que no se puede guardar no hace fallar el trabajo.
- **Maven y las dependencias.** El repositorio público de Maven rechaza las direcciones compartidas de los runners
  durante minutos seguidos: respondió 429, y a veces un 404 por un archivo que sí sirve, a la descarga de Maven que
  hace el wrapper y, en la primera ejecución de main, que no tenía caché, al primer pom que pidió Maven, después de
  que Maven lo intentara otra vez. En el CI, los dos vienen de un espejo público de ese repositorio: el wrapper
  descarga Maven de él (`MVNW_REPOURL`, un parámetro propio del wrapper) y coteja la descarga con la suma de
  comprobación que fija `maven-wrapper.properties`, así que el archivo es el mismo; y Maven lee cada dependencia y
  cada plugin a través de él (`MAVEN_ARGS`, un parámetro propio de Maven, que nombra los parámetros de ese espejo en
  `.mvn/central-mirror.xml`). `compose.yaml` les pasa los dos a la construcción de las imágenes y a los contenedores
  de las pruebas. En un portátil los dos están vacíos, y Maven y las dependencias vienen del repositorio público de
  Maven; la construcción de las imágenes intenta otra vez la descarga del wrapper con esperas que crecen.
- **Reportes.** Cuando un trabajo falla, guarda sus reportes por cinco días: los reportes de las pruebas, los
  registros y las marcas de la pila, los reportes de los contratos y las trazas del navegador.
- **Aparte del CI.** El análisis de código de GitHub (CodeQL) del Java y del TypeScript, sin compilarlos, en main, en
  los pull requests y cada semana (`codeql.yml`); y la comprobación contra los esquemas oficiales de ISO 20022, solo a
  mano (`iso20022.yml`), que main no exige porque depende del sitio de un tercero que hoy rechaza las descargas
  automáticas (ADR 145): si corriera según un horario, fallaría cada vez y le haría solicitudes a ese sitio en vano.
- **Dependabot.** Sus actualizaciones de seguridad están encendidas; sus actualizaciones de versión llegan
  cada semana, agrupadas por ecosistema, con dos pull requests abiertos como mucho en cada uno
  (`.github/dependabot.yml`), para Maven, los paquetes del panel y las acciones de GitHub. Sus pull requests se leen,
  nunca se fusionan: cada actualización se aplica a mano en una rama, con el gestor de paquetes de su ecosistema, y
  pasa por el CI como cualquier otro cambio; una actualización que no se puede aplicar queda fuera de sus propuestas
  por una regla de `dependabot.yml` que dice por qué. TypeScript se queda por debajo de 6.1 mientras
  typescript-eslint, que el linter del panel usa para sus reglas con tipos, no soporte nada más nuevo. Las imágenes
  no están en su configuración: lee las que fija `compose.yaml`, pero no puede escribir las anclas que las guardan, y
  cada ejecución que hizo sobre ellas falló.
- **El camino a main.** Una rama, el CI en verde en ella, y main llevado por fast-forward hasta su último commit. Las
  reglas de main exigen commits firmados y una historia lineal, rechazan un push forzado y un borrado, y exigen los
  trabajos del CI. Ningún pull request se fusiona ni se cierra a mano, y ningún trabajo del CI se corre otra vez: una
  falla se lee en su registro, se corrige, y un commit nuevo va a la rama.

## Consecuencias

- El flujo no tiene lógica propia que haya que mantener al paso con la del portátil: cambiar una comprobación es
  cambiar su target de make.
- Las imágenes se descargan otra vez solo cuando cambia `compose.yaml` o se desaloja una caché; las imágenes que
  construye este proyecto, y las dependencias que llevan adentro, se construyen en cada ejecución.
- La comprobación contra los esquemas de ISO 20022 puede fallar por motivos ajenos al repositorio sin bloquear main.
- El CI depende de un espejo público para Maven y para cada dependencia, y recibe lo que sirve ese espejo: una versión
  publicada hace un momento le puede llegar más tarde. Si el espejo desaparece, cambian `MVNW_REPOURL` y la dirección
  del espejo en `.mvn/central-mirror.xml`, o `MVNW_REPOURL` y `MAVEN_ARGS` salen del flujo, y el CI vuelve a leer el
  repositorio público de Maven.
- Las imágenes están fijadas en anclas de `compose.yaml`, y los Dockerfiles las reciben como argumentos, sin ningún
  tag en sus líneas `FROM`. Dependabot no las vigila: una imagen se actualiza a mano cuando `make audit` la reporta o
  cuando se quiere una versión nueva.

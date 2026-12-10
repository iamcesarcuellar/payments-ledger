# 148. Análisis estático: cada advertencia es un error, y una supresión dice por qué

[English](../../adr/0148-static-analysis-every-warning-is-an-error.md) <!-- source: sha256 b2196ce60f976223 -->

- Estado: aceptada; modificada por [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md),
  [ADR 193](0193-the-chart-is-checked-without-a-cluster.md), [ADR 197](0197-the-local-environment-described-in-terraform.md),
  [ADR 253](0253-the-cloud-is-tested-without-an-account.md), [ADR 254](0254-the-cost-from-the-plan-and-public-prices.md),
  [ADR 258](0258-the-figures-their-raw-data-and-the-machines-sheet.md), [ADR 259](0259-the-benchmarks-of-the-core.md),
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md), [ADR 273](0273-diagrams-as-text-generated-where-they-can-be.md),
  [ADR 277](0277-what-the-repository-keeps-of-the-captures.md), [ADR 278](0278-lists-that-come-from-the-code.md) y
  [ADR 279](0279-the-register-of-decisions-is-checked.md)
- Fecha: 1 de diciembre de 2026

## Contexto

El código debe pasar un análisis estático sin ninguna advertencia: el compilador de Java y un analizador de defectos,
el formato de las fuentes de Java, los tipos, el linter y el formato del panel, y los archivos alrededor del código
(los Dockerfiles, el archivo de compose, los flujos del CI, los enlaces de los documentos y el documento OpenAPI). El
mismo comando debe correr en un portátil y en el CI, cada herramienta en un contenedor: nada se instala en el host.

## Opciones consideradas

1. Cada herramienta a través de su propia compilación: plugins de Maven y scripts del paquete del panel, cada una
   corre cuando corre su compilación.
2. Un target de make que corre cada comprobación como una herramienta fijada en un contenedor, con cada advertencia
   como un error.

Para el analizador de defectos de Java: Error Prone (un plugin del compilador), SpotBugs (lee el bytecode) o PMD
(reglas sobre el código fuente). Para el formato de las fuentes de Java: palantir-java-format o google-java-format, a
través de Spotless.

## Decisión

La opción 2: `make lint` (`deploy/test/lint.sh`). Cada comprobación corre aunque haya fallado una anterior, y al final
se nombran las que fallaron; `LINT_ONLY=<check>,...` corre algunas de ellas. El primer trabajo del CI corre este mismo
target (ADR 150).

- **Java.** El compilador corre con `-Xlint:all` y cada advertencia hace fallar la compilación, en cada compilación
  del backend y no solo en `make lint`. Error Prone 2.53.0 corre dentro del compilador en el perfil `analysis`, con
  sus advertencias también como errores: ve los mismos tipos que ve el compilador y no cuesta una compilación propia.
  SpotBugs leería otra vez el bytecode y encontraría mucho de lo que encuentra Error Prone; PMD trata sobre todo del
  estilo, que resuelve el formateador.
- **Formato.** Spotless con palantir-java-format para las fuentes de Java: cuatro espacios y 120 columnas, el estilo
  propio del código (google-java-format reescribiría cada línea a dos espacios y 100 columnas); Prettier para el
  panel. `make format` escribe los dos; `make lint` solo los comprueba.
- **El panel.** TypeScript en modo estricto sobre sus tres proyectos (la aplicación, su configuración y sus pruebas);
  ESLint con las reglas de typescript-eslint que usan los tipos y las reglas de los hooks de React, sin ninguna
  advertencia permitida.
- **Alrededor del código.** hadolint sobre los tres Dockerfiles en su umbral de estilo; `docker compose config` sobre
  cada perfil; actionlint sobre los flujos del CI; lychee sobre cada documento Markdown, sin red (los enlaces propios
  del repositorio y sus anclas; las direcciones externas no se consultan); Spectral, con sus reglas para OpenAPI,
  sobre `docs/api/openapi.json`, con cualquier hallazgo como una falla.
- **Una advertencia se corrige en el código.** Una supresión solo se permite con su motivo escrito al lado, y cada una
  está listada aquí:
  - `ArrayRecordComponent` de Error Prone, apagado para todo el backend (`backend/pom.xml`): los records que guardan
    un arreglo llevan bytes de una llamada a la siguiente (un archivo, un mensaje, un cuerpo, un hash); ninguno de
    ellos es un valor de cuya igualdad dependa el código, y copiar los bytes a un tipo propio solo costaría.
  - Error Prone deja por fuera las carpetas llamadas `jmh_generated` (`backend/pom.xml`): JMH escribe ese código para
    medir los benchmarks (ADR 259) y no lo marca como generado, y nadie aquí lo puede cambiar.
  - `ImmutableEnumChecker` en `Invariant.parts`: cada constante pasa `List.of`, que no puede cambiar; Error Prone solo
    considera inmutables las listas de Guava.
  - `unchecked` en `Idempotency.answer`: el cuerpo son los bytes guardados de la primera respuesta, sea cual sea el
    tipo que declara el endpoint; el cast solo nombra ese tipo.
  - Las reglas de ESLint que necesitan tipos no se aplican a `web/eslint.config.js`, que es JavaScript que ningún
    proyecto de TypeScript incluye.
  - La regla propia del panel que mantiene `fetch` fuera de su código está apagada en `web/src/lib`, el único lugar
    donde se hacen solicitudes, para que una escritura pedida dos veces mientras va en camino se envíe una vez
    (ADR 146).
  - Los guiones de shell llevan directivas para ShellCheck solo donde las palabras se separan a propósito (`SC2086`,
    `SC2046`) o donde otro shell expande una variable (`SC2016`), cada una con su razón en la misma línea; `make lint`
    falla ante una directiva sin razón. ShellCheck mismo no es una de las comprobaciones de `make lint`.

## Consecuencias

- Una advertencia nueva de cualquiera de estas herramientas hace fallar el CI, y corregirla le toca al cambio que la
  trajo.
- Error Prone corre solo en `make lint`: las demás compilaciones compilan una vez, sin él.
- Las herramientas están fijadas en `backend/pom.xml`, `web/package.json` y `compose.yaml`, y se actualizan a mano
  (ADR 150).
- lychee no consulta las direcciones externas: el CI no detecta un enlace a otro sitio que se mueve.
- El formato se aplicó una vez a cada fuente, en un cambio propio sin nada más.

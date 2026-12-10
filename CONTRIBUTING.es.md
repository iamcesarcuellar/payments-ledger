# Cómo contribuir

[English](CONTRIBUTING.md) <!-- source: sha256 3e9e61765fd7ef74 -->

Cómo se trabaja en este repositorio: correrlo, sus pruebas, el camino a main, y cómo se agrega una decisión, un
documento, una migración o un evento. Para quien lea el código o quiera reportar algo.

Este es un proyecto personal. Los reportes de defectos y las preguntas son bienvenidos, como issues; una vulnerabilidad
va por la [Política de seguridad](SECURITY.es.md), nunca en público. No se aceptan cambios de otras personas: abre un issue
en vez de un pull request.

## Correrlo

Necesita Docker, con Compose, y `make`; las herramientas de la compilación y de las comprobaciones corren en
contenedores de imágenes fijadas. `make demo` construye las imágenes, arranca la pila local y carga los datos de
demostración sintéticos; `make down` la detiene, y `make clean` borra sus contenedores, volúmenes e imágenes
construidas. [La pila local](docs/es/local-stack.md) dice qué abrir, y [Comandos](docs/es/commands.md) lista cada comando
según lo que hace.

## Probarlo

`make test` corre los conjuntos del backend sobre una base de datos de pruebas creada desde cero, `make test-web` los
del panel, y `make lint` cada comprobación estática, con cada advertencia como error. [Pruebas](docs/es/testing.md) dice
qué cubre cada conjunto, qué puede afirmar y dónde va una prueba nueva.

## El camino a main

El trabajo va en una rama. Un cambio llega a main solo después de que el CI pasa en su rama; luego main avanza hasta él
por fast-forward, con commits firmados, y su historia nunca se reescribe. Antes de subir por primera vez,
`make lint`, `make audit` y `make coverage` pasan en la máquina. Los trabajos del CI están listados en
[Pruebas](docs/es/testing.md#el-ci).

## Una decisión

Cada decisión tiene un acta en [docs/adr](docs/es/adr/README.md), escrita cuando se toma la decisión: el número siguiente,
un archivo `NNNN-a-short-name.md`, y las secciones Contexto, Opciones consideradas, Decisión y Consecuencias. Un acta es
historia y nunca se reescribe: una decisión que cambia recibe un acta nueva, cuya línea del estado dice qué acta
modifica o reemplaza, y la línea del estado del acta anterior lo dice a su vez. `make reference` escribe el acta en el
índice; su tema se escribe allí a mano. `make lint` falla cuando la numeración, un estado o el índice no están en orden.
Un acta nace con su par en español, como todo documento.

## Un documento

Todo lo que una persona lee se escribe en inglés y en el español de Colombia
([ADR 282](docs/es/adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md)). Un documento de
`docs` tiene su español en `docs/es`, con el mismo nombre; los textos del panel tienen un archivo por idioma. Cuando el
inglés cambia, el español cambia con él, y `make fingerprint DOCUMENTS=docs/es/<document>` anota que el cambio se llevó
al español: `make lint` falla hasta entonces, y cuando un par dice otras cifras, otros enlaces u otro código. Las
palabras son las del [Glosario](docs/es/glossary.md), y la [Hoja de estilo del español](docs/es/spanish-style.md) dice
cómo se escriben. El inglés se escribe con la ortografía de Estados Unidos, con un solo nombre para cada cosa:
`make spelling` escribe así las palabras de [su lista](deploy/docs/spelling.txt), y `make lint` falla con una escrita de
otra forma ([ADR 300](docs/es/adr/0300-the-english-is-written-in-american-spelling.md)).

## Una migración

La base de datos cambia solo por migraciones de SQL plano, aplicadas en sus propios trabajos antes de que arranquen los
servicios ([ADR 6](docs/es/adr/0006-plain-sql-migrations.md),
[ADR 176](docs/es/adr/0176-each-service-connects-with-a-role-of-its-own.md)). Una nueva es un archivo
`V<number>__<what_it_does>.sql`, con el número siguiente, en la carpeta `db/migration` del módulo cuyo esquema cambia;
las del simulador van en `db/rail` de su servicio. Una migración ya aplicada nunca cambia. `make test-previous` corre
las pruebas de humo de la versión anterior contra el esquema nuevo, y cada garantía de la base de datos necesita su caso
entre las pruebas de las garantías ([Pruebas](docs/es/testing.md#cómo-se-agrega-una-prueba)).

## Un evento

Un tipo de evento nuevo es una constante de `EventCatalog`, con su versión, su tópico y si los webhooks pueden
recibirlo; su cuerpo en los JSON Schema de [docs/events/schemas](docs/events/schemas); y su fila en
[el catálogo](docs/es/events/README.md#catálogo), que `make lint` compara con el código.
[Versiones y compatibilidad](docs/es/events/README.md#versiones-y-compatibilidad) dice cuándo un cambio necesita una
versión nueva, y `make test-contracts` compara los esquemas con los de main
([los contratos](docs/es/testing.md#los-contratos)).

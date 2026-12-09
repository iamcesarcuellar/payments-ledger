# 233. El ensayo de los cambios de versión, sus versiones rotas y sus mordidas

[English](../../adr/0233-the-rehearsals-fault-and-its-checks.md) <!-- source: sha256 621d6b28adfa32f7 -->

- Estado: aceptada
- Fecha: 5 de diciembre de 2026

## Contexto

Toda afirmación sobre los cambios de versión tiene que venir de un ensayo que cualquiera pueda repetir: un cambio bueno
con una migración, una versión que incumple un indicador desde que nace y una que lo incumple una vez que sirve, bajo
una carga constante a través de la entrada, con las cifras dichas como mediciones de ese ensayo. Las versiones rotas
no son cambios del producto: ninguna imagen que se pueda publicar puede llevar una forma de romperlo.

## Opciones consideradas

- Para las versiones rotas: un parámetro del producto (cada imagen llevaría la falla), una versión del código rota a
  propósito en una rama (que no se puede repetir desde un commit), o una imagen propia del ensayo construida sobre la
  imagen de esta máquina y eliminada al final del ensayo.
- Para las mordidas: confiar en las comprobaciones, o mostrar que cada una falla cuando se quita lo que vigila.

## Decisión

**Las versiones del ensayo.** `deploy/test/versions/` construye, a través del servicio de compose
`rehearsal-version` (perfil `rehearsal`, que solo construye), `payments-ledger-api:rehearsal-<name>`: la imagen de la
API de esta máquina tal como está, con un agente de Java que solo va en el class path. Sus fuentes se compilan ahí, con
cada advertencia como un error, y nunca entran en la compilación del producto. Trae:
- una falla, elegida por `LEDGER_REHEARSAL_FAULT`: `slow` (cada POST a la API espera un segundo) o `entrance` (un POST
  que llega a través de la entrada, por HTTPS, se responde con un 503); cada programa de Java de la imagen, incluido el
  trabajo de migración, se niega a arrancar fuera de un entorno local;
- una migración propia, numerada después de la última del repositorio: `expand` agrega una columna, `contract` renombra
  una.

Las imágenes del worker, del panel y del simulador de una versión son las de esta máquina, bajo el mismo tag. Los tags
dicen `rehearsal-`, el ensayo los elimina al final, `make clean` también, y la auditoría y los inventarios solo leen el
tag `latest`.

**El ensayo.** `make test-versions` (`deploy/test/versions.sh`) levanta el clúster en la forma azul-verde con las
ventanas del ensayo, carga los datos de demostración, arranca una carga constante de operaciones que mueven dinero a
través de la entrada (la carga del ensayo de las alertas), y corre:
- (a) una versión buena con una migración que amplía el esquema: ninguna operación de la carga falló; las dos
  versiones sirvieron sobre el esquema nuevo, la versión anterior respondiéndole a la entrada sin ningún error del
  servidor; el panel de la versión anterior funcionó con la API nueva
  ([ADR 231](0231-the-api-changes-first-then-the-panel.md)); con la carga en pausa, ningún evento quedó en la bandeja
  de salida ni atrasado en un grupo, ninguno se aplicó dos veces entre los workers de las dos versiones,
  cada invariante se cumplió;
- (b) `slow`: el análisis previo falló por la latencia del dinero, la API rota no respondió ninguna solicitud de la
  entrada (lo que anotaron los pods de cada versión, por el protocolo de la solicitud), la versión anterior sirve; lo
  que aplicó el worker de la versión rota, y nada dos veces ([ADR 230](0230-the-new-worker-consumes-from-birth.md));
- (c) `entrance`: el análisis previo pasó, el tráfico pasó a la versión nueva, el análisis posterior falló y el tráfico
  volvió por sí solo; cuánto tardó en notarse y en volver el tráfico, cuántas operaciones fallaron mientras tanto,
  ninguna después.

Termina sin dejar nada del clúster. Con `VERSIONS_CASE=a|b|c` corre un caso en un clúster que está arriba, y lo deja
como lo encontró.

**Las mordidas.** `VERSIONS_BITE` corre un caso en el clúster que está arriba con una cosa quitada, y pasa solo cuando
falla la comprobación que la vigila: `no-before` (el análisis previo quitado de una copia del chart), `no-after` (el
análisis posterior quitado), `always-true` (la latencia del dinero medida como siempre cumplida), `migration` (una
migración que contrae el esquema). La copia del chart es la variable de Terraform `chart` del entorno.

## Consecuencias

- La falla solo se puede encender donde `LEDGER_ENVIRONMENT` es `local`, en una imagen que existe durante el ensayo.
- Las cifras del ensayo son mediciones de un clúster local de un nodo, con una réplica por servicio.
- Su tiempo es sobre todo la creación del clúster y las ventanas de los análisis; el CI lo corre en un trabajo propio
  ([ADR 235](0235-the-ci-rehearses-the-changes-of-version.md)).

# 235. El CI ensaya los cambios de versión en un trabajo propio

[English](../../adr/0235-the-ci-rehearses-the-changes-of-version.md) <!-- source: sha256 a1ecd93e98a7f9a9 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 5 de diciembre de 2026

## Contexto

El ensayo de los cambios de versión ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)) es lo que muestra que una
versión que rompe un indicador nunca toma el tráfico de la entrada. Un cambio que rompa la forma azul-verde del chart,
los análisis, el acceso del controlador a Prometheus o el comando de los cambios tiene que hacer fallar el CI antes de
llegar a main. El trabajo más largo del CI, Full stack, tarda de 13 a 17 minutos; el CI no debe tardar más por este
ensayo. Corrido completo, desde cero hasta no dejar nada, el ensayo necesita las imágenes del producto construidas, un
clúster con la observabilidad, la demostración, una carga y tres cambios de unos cuatro a seis minutos cada uno.

## Opciones consideradas

1. Dentro del trabajo del ensayo del despliegue, después de sus propias comprobaciones: duraría más que Full stack.
2. Un trabajo propio, en paralelo con los demás, que corra todos los casos: también duraría más que Full stack.
3. Un trabajo propio que corra los casos que caben antes de que termine Full stack, el más importante primero; el
   resto, en la máquina de desarrollo, antes de subir cada cambio de la forma, de los análisis o de los comandos.

## Decisión

La opción 3: el trabajo `versions`, llamado «Version change rehearsal on a local cluster», una de las comprobaciones
que exige main. Corre `make test-versions` en un nodo con los cuatro procesadores del runner (`CLUSTER_CPUS=4`,
[ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md)), con `VERSIONS_CASES=b`: el cambio a una versión rota
de nacimiento, que muestra la propiedad para la que existe la forma: que una versión que rompe un indicador nunca le
responde a la entrada. El cambio bueno con una migración (a) y el regreso después del paso a la versión nueva (c)
corren en la máquina de desarrollo con el ensayo completo; la regla de las migraciones en la que se apoyan la comprueba
en cada cambio el trabajo Contracts ([ADR 227](0227-every-migration-leaves-the-version-before-working.md)).

El trabajo lee la caché de imágenes del ensayo del despliegue por su prefijo y la caché de Maven de la pila completa, y
no escribe ninguna de las dos ([ADR 224](0224-only-mains-runs-write-the-ci-caches.md)). Guarda su resumen, con el
tiempo de cada paso, y sus reportes en cada ejecución que no se canceló, también en las que pasaron.

## Consecuencias

- Ocho comprobaciones vigilan main.
- Un cambio que rompe solo el cambio bueno o el regreso después del paso a la versión nueva lo detecta la máquina de
  desarrollo, no el CI.
- El trabajo descarga en cada ejecución lo que no tiene la caché del ensayo del despliegue, ya que ese ensayo corre la
  forma predeterminada: el controlador de Argo Rollouts, 135 MB. curl, en el que corre el tráfico de las
  comprobaciones, ya está en esa caché: el ensayo del despliegue corre en él los ejemplos de la guía de la API.

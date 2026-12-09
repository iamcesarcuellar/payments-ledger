# 275. El análisis de código compila el Java que lee

[English](../../adr/0275-the-code-analysis-compiles-the-java-it-reads.md) <!-- source: sha256 f38f435bb77c327e -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md),
  [ADR 256](0256-load-with-k6-and-the-core-with-jmh.md) y [ADR 259](0259-the-benchmarks-of-the-core.md)
- Fecha: 8 de diciembre de 2026

## Contexto

El análisis de código de GitHub (CodeQL) leía el Java sin compilarlo. Para los tipos de las librerías corría el
wrapper de Maven, que descarga Maven del repositorio público de Maven, y ese repositorio rechaza las direcciones
compartidas de los runners durante minutos seguidos (ADR 150). Cuando la descarga fallaba, el análisis seguía sin las
librerías y terminaba en verde, y donde no podía saber qué hace una llamada veía una alerta: cinco, en el código de
las pruebas, que la siguiente ejecución sobre el mismo commit no tenía. Pasó en cinco de doce ejecuciones. Main no
avanza con una alerta que traiga su rama (ADR 271), así que una falsa cuesta lo mismo que una verdadera.

## Opciones consideradas

1. Dejarlo sin compilar, con Maven ya en el runner, y fallar cuando el registro del análisis dice que siguió sin las
   librerías: las descarga con un cliente propio, del repositorio que lo rechaza, y la redacción de un registro es la
   única señal de que no pudo.
2. Cambiar las cinco líneas de las pruebas que marca: el siguiente análisis sin librerías marca otras.
3. Compilar el Java donde el análisis lo ve.

## Decisión

La opción 3. En el runner, `codeql.yml` compila cada archivo Java del repositorio mientras el análisis observa el
compilador, y el análisis lee lo que se compiló:

- **Con lo que ya está ahí**: el JDK 25 del propio runner, y el repositorio de Maven que el análisis estático del CI
  guarda en main (ADR 224), que tiene Maven y cada librería del producto, de sus pruebas y de sus benchmarks. Lo que
  le falte a ese repositorio viene del espejo del CI.
- **Una librería que falta es una falla**: el código no compila, y el análisis no corre.
- **Nada queda por fuera**: Maven compila los módulos con sus pruebas y los benchmarks, y el compilador, los dos
  archivos que no están en ningún módulo (ADR 233). Después del análisis, un paso falla si hay un archivo Java del
  repositorio que no leyó.

El TypeScript se lee como antes: no necesita compilación. Las reglas son las mismas, sobre las mismas carpetas.

## Consecuencias

- Una alerta en una rama trata del código de la rama, no de lo que se pudo descargar en ese minuto.
- La compilación corre en el runner, no en un contenedor como los trabajos del CI (ADR 150): el análisis solo ve los
  compiladores de la máquina en la que corre.
- Un archivo Java por fuera de los módulos de Maven hace fallar el análisis hasta que `codeql.yml` también lo compile.

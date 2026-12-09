# 274. Las imágenes de los documentos se comprueban en el navegador de las pruebas

[English](../../adr/0274-the-documents-pictures-are-checked-in-the-tests-browser.md) <!-- source: sha256 e879b70a5829af67 -->

- Estado: aceptada
- Fecha: 8 de diciembre de 2026

## Contexto

Un diagrama de Mermaid con un error se muestra como un error en GitHub, y nada aquí lo diría. En un dibujo o en una
gráfica, un texto que se sale de su lienzo o queda encima de otro solo lo ve quien lo abre, y una traducción alarga
cada texto.

## Opciones consideradas

1. La imagen de línea de comandos del propio Mermaid, que trae un navegador propio, solo para los diagramas.
2. El analizador sintáctico de Mermaid en Node: necesita una página sobre la cual trabajar, y no dice nada de cómo se
   ve una imagen.
3. El navegador que ya tienen las pruebas del panel.

## Decisión

La opción 3: `web/e2e/documents.spec.ts`, en `make test-web`; `make test-documents` lo corre solo, sin pila.

- **Cada diagrama** de la portada y de `docs/` se dibuja en los dos temas, y puede medir 1.000 píxeles de ancho como
  mucho: GitHub encoge uno más ancho, y sus palabras con él.
- **Cada dibujo y cada gráfica** se puede leer como el archivo que muestra GitHub. Se abre en los dos temas, y se
  miden las cajas de sus textos: ninguna fuera del lienzo, fuera de la caja en la que se puso (un grupo de la
  clase `box`), ni encima de otra. Los textos se dibujan cerca de un 9 % más anchos que con Arial: la máquina del
  lector elige la fuente, y puede ser una ancha. Ninguna imagen se compara con otra.

No está en `make lint` porque la imagen del navegador pesa unos 3 GB, que el análisis estático del CI no descarga.

Mermaid llega como `@mermaid-js/tiny`, una dependencia de desarrollo del panel: 3 MB, sin dependencias propias, bajo
la licencia MIT. El paquete completo ocupa treinta veces eso. La edición pequeña deja por fuera los mapas mentales,
los diagramas de arquitectura y las fórmulas, que los documentos no usan.

## Consecuencias

- La comprobación le suma unos dos segundos a su trabajo del CI.
- GitHub dibuja con una versión de Mermaid que elige él: un diagrama que pasa aquí todavía podría fallar allá.
- Mide, y no juzga: una imagen puede pasar y aun así leerse mal.

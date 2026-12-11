# 304. La vista previa social la dibuja un comando y la comprueba make lint

[English](../../adr/0304-the-social-preview-is-drawn-by-a-command.md) <!-- source: sha256 57cf947493ea7c4a -->

- Estado: aceptada
- Fecha: 11 de diciembre de 2026

## Contexto

Un enlace al repositorio mostraba la imagen que GitHub hace de cualquier repositorio. Una vista previa propia, de
1.280 × 640 y de menos de 1 MB, tiene que decir lo que dice la portada y nada más, leerse bien en la tarjeta de un
enlace, a un tercio de su tamaño, y seguir siendo lo que su comando dibuja, como los diagramas y las cifras de los
documentos ([ADR 273](0273-diagrams-as-text-generated-where-they-can-be.md)). GitHub no tiene una API para ponerla: se
sube a mano en los ajustes del repositorio. `make lint` corre en el análisis estático del CI, que tiene la imagen fijada
de Node y no la del navegador.

## Opciones consideradas

1. Una imagen hecha a mano en un programa de dibujo, guardada tal cual.
2. Una página que dibuja el navegador del panel, guardada como imagen: fuentes reales, pero un navegador en `make lint`,
   y píxeles que pueden cambiar con el procesador.
3. Un script de Node sin paquetes que la dibuja: letras propias, hechas de líneas y arcos, y cada píxel calculado con
   aritmética, para que `make lint` pueda dibujarla de nuevo y comparar.

## Decisión

La opción 3. `make social-preview` (`deploy/docs/social-preview.mjs`, en la imagen fijada de Node, sin red) escribe
`docs/social-preview.png`: el nombre del producto, la primera frase de la portada y cuatro de sus palabras, java,
postgresql, kafka y react, como las escriben los temas del repositorio, con los grises y el color de acento del panel. La
comprobación `social-preview` de `make lint` la dibuja de nuevo y falla cuando la imagen guardada tiene otros píxeles o no
es un PNG de 1.280 × 640 de menos de 1 MB; y, como el propio comando, cuando un texto sale del área segura de la imagen o
toca otro, cuando sus letras más pequeñas quedarían de menos de 5 píxeles de alto en una tarjeta de 400 píxeles de
ancho, o cuando la portada no dice el nombre, la frase o una de las palabras. La comprobación compara píxeles, no bytes,
para que otra compilación de zlib no la haga fallar; el comando no escribe una imagen que tenga los mismos píxeles.

## Consecuencias

- La imagen cambia cuando cambia la primera frase de la portada: `make lint` falla hasta que `make social-preview` la
  dibuja de nuevo, y entonces se sube otra vez a mano.
- Sus letras son las del script, un alfabeto geométrico solo de los caracteres que escribe; una palabra nueva puede
  necesitar una letra nueva, y el script rechaza la que no sabe dibujar.
- Está solo en inglés: GitHub toma una sola imagen para un repositorio.

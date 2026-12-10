# 298. La imagen de FFmpeg se vigila y se blinda como las demás

[English](../../adr/0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md) <!-- source: sha256 55281261b992b143 -->

- Estado: aceptada; modifica [ADR 276](0276-the-captures-come-from-a-script-that-drives-the-panel.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Las imágenes del panel convierten sus capturas en archivos con FFmpeg, desde una imagen fijada en su script
([ADR 276](0276-the-captures-come-from-a-script-that-drives-the-panel.md)), para que el CI, que guarda cada imagen de
compose.yaml, no baje una que nunca corre. En ese script nadie la vigilaba: Dependabot lee los Dockerfile y los flujos
de trabajo, y las comprobaciones del repositorio leen compose.yaml. Su contenedor corría sin red, con un límite de
memoria y con el usuario del equipo, pero conservaba una raíz en la que se podía escribir, sus capacidades y ningún
límite de procesos, que todos los demás contenedores dejan
([ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)). Ya había salido una imagen más
nueva, la 9.1, sin que nadie lo notara.

## Opciones consideradas

1. Dejarla en el script y buscar de vez en cuando, a mano, una más nueva.
2. Ponerla en compose.yaml, donde el CI la bajaría y la guardaría para nada.
3. Fijarla en un Dockerfile de una línea que nada construye, que el script lee y que Dependabot vigila con las bases de
   las imágenes; y correr su contenedor como compose.yaml corre los demás.

## Decisión

La opción 3. `deploy/captures/ffmpeg.Dockerfile` guarda la fijación, por su etiqueta y su digest, y el script la lee;
la configuración de Dependabot vigila su carpeta con las bases de las imágenes, y `make lint` la comprueba con los
Dockerfile. FFmpeg corre con una raíz de solo lectura y un espacio temporal propio, sin capacidades, sin privilegios
nuevos y con un límite de procesos, además de sin red, con un límite de memoria y con el usuario del equipo. La imagen
pasa a la 9.1, de 334 MB.

## Consecuencias

- Un FFmpeg más nuevo llega como pull request de Dependabot, que se aplica a mano como cualquier otra actualización.
- El CI sigue sin bajar nunca FFmpeg: la única escena de las imágenes del panel que corre se queda en el navegador y no
  hace ningún archivo.

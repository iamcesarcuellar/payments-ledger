# 277. Lo que el repositorio guarda de las imágenes del panel

[English](../../adr/0277-what-the-repository-keeps-of-the-captures.md) <!-- source: sha256 9978596d9ac72496 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 8 de diciembre de 2026

## Contexto

Los documentos muestran las imágenes que toma
[el script](0276-the-captures-come-from-a-script-that-drives-the-panel.md). Pero git guarda cada versión de una
imagen, entera y para siempre, en cada copia del repositorio; nada en una imagen dice cuándo dejó de ser cierta; y
algunos lectores no la pueden ver.

## Opciones consideradas

1. En otro lugar: una rama propia, una versión publicada, un sitio. Una cosa más que publicar, y documentos que
   dependen de ella.
2. En el repositorio, tal como salen.
3. En el repositorio, pocas y livianas, con un manifiesto y comprobaciones.

## Decisión

La opción 3, en `docs/captures`, con una carpeta para cada idioma.

- **Ocho imágenes y un GIF.** El video no se guarda: él solo pesa más que todos ellos.
- **Las imágenes son WebP sin pérdida.** Las mismas ocho pesan casi tres veces más en PNG, y casi la mitad más en
  WebP con pérdida (de calidad 85): para una pantalla, lo que no pierde nada es también lo más liviano.
- **Un archivo para los dos temas.** El panel solo tiene uno claro. El script toma la imagen en los dos; cuando los
  dos archivos son iguales guarda uno, y el manifiesto dice que es de los dos. Una imagen de un panel oscuro que no
  existe sería inventada.
- **Lo que pueden pesar**: 200 kB por imagen, 1 MB el GIF, y 4 MB todos ellos, en cada idioma.
- **Un manifiesto**, `docs/captures/manifest.json`, dice de cada archivo su escena, su idioma, sus temas, el tamaño
  de la ventana y el commit del que salió. Un archivo que sale igual no se toca, y tampoco lo que el manifiesto dice
  de él.
- **Sus palabras están en el archivo del script de cada idioma** (`web/captures/texts`): lo que se lee en lugar de
  una imagen, y la línea que va debajo de ella. Los documentos dicen lo mismo.

`make lint` (`captures`) comprueba que los archivos sean los del manifiesto y los que muestran los documentos, con sus
palabras; que ninguno pese de más, ni tenga adentro nada más que su imagen; y que el GIF dure quince segundos como
mucho, y se quede tres en su última imagen.

## Consecuencias

- Una pantalla que cambia agrega su imagen nueva a la historia de git, unos 100 kB cada vez: se vuelven a hacer
  cuando cambia el panel, no antes de cada versión publicada.
- Las comprobaciones no pueden saber si una imagen todavía se parece al panel. El commit del manifiesto dice qué tan
  vieja es.
- Un tema oscuro del panel daría dos archivos donde hay uno, y los documentos necesitarían una imagen para cada tema.

# 276. Las imágenes del panel salen de un script que maneja el panel

[English](../../adr/0276-the-captures-come-from-a-script-that-drives-the-panel.md) <!-- source: sha256 85d1ddbe1a9843ab -->

- Estado: aceptada; modificada por [ADR 298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)
- Fecha: 8 de diciembre de 2026

## Contexto

Quien mira el repositorio casi nunca lo corre, y nada en él le dejaba ver el panel. Las imágenes tomadas a mano
muestran el día, la máquina y los datos de quien las tomó; y nadie las vuelve a tomar cuando cambia una pantalla.

## Opciones consideradas

1. Imágenes y una grabación de la pantalla, a mano.
2. El video que puede grabar el navegador de las pruebas: lo que el panel tardó en responder queda en él, y no hay dos
   iguales.
3. Un script que maneja el panel y le toma imágenes, con las películas hechas también de imágenes.

## Decisión

La opción 3: `web/captures`, en el navegador de las pruebas del panel (ADR 146). `make captures` hace cada imagen, el
GIF de la portada y un video, desde cero hasta no dejar nada; `make capture SCENE=<scene>` hace una sola.

- **Muestra el producto como lo vería una persona.** El script inicia sesión con la cuenta de usuario de ejemplo, y
  hace clic. No escribe en ninguna base de datos, y no llama nada que el panel no llame. Encuentra cada cosa por las
  propias palabras del panel, en el idioma que se le pide.
- **En la pila de pruebas, con los datos de demostración**: cada corrida la crea y la elimina. La pila de desarrollo
  tiene lo que su dueño dejó en ella, que no le toca al script ni mostrar ni borrar.
- **Dos corridas hacen los mismos archivos, byte por byte.** La ventana tiene un tamaño fijo, nada se mueve por sí
  solo, y las letras están en una fuente de la imagen del navegador. Una imagen se toma cuando la pantalla tiene lo
  que tiene que mostrar, nunca después de un tiempo fijo. Y lo que el producto hace de nuevo en cada corrida se
  sobrescribe en la página, y en ningún otro lugar: hoy es siempre el mismo día, con los demás a la misma
  distancia, y los identificadores son siempre los mismos. El sello de un asiento, que llega más o menos un minuto
  después, se oculta.
- **Una película está hecha de imágenes**, y cada una está ahí el tiempo que diga el script. El puntero, que no sale
  en la imagen de una página, se dibuja sobre ella. Las palabras de las películas están en un archivo por idioma
  (`web/captures/texts`), y el script falla si no caben, o si se van antes de que se puedan leer.
- **FFmpeg** convierte las imágenes en los archivos: desde una imagen de contenedor fijada, de 316 MB, bajo la GPL,
  al lado del producto y sin red. El navegador de las pruebas puede escribir por sí solo una imagen sin pérdida, pero
  siete veces más pesada, o más.
- **El CI corre una escena**, en el trabajo que ya tiene el navegador, para ver que el script corre. No guarda
  ninguna imagen, ni compara ninguna.

## Consecuencias

- Cuando una pantalla cambia, sus imágenes se vuelven a hacer con un comando, en unos dos minutos.
- El script conoce las palabras del panel y los datos de demostración: un cambio en cualquiera de los dos puede dañar
  una escena, y el CI solo lo vería en la que corre.
- El video se mide, no se juzga: su tamaño, cuánto dura, que nunca está en negro, y que cada parte suya muestra lo
  que debe.
- Una corrida que pasa de la medianoche puede mostrar un día de más, o de menos.

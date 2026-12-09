# 284. Los datos de demostración y las imágenes del panel, en cada idioma

[English](../../adr/0284-the-demo-data-and-the-captures-in-each-language.md) <!-- source: sha256 0ab2f7ed4808e498 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

Las imágenes del panel salen de un script que maneja el panel real, con los datos de la demostración
([ADR 276](../../adr/0276-the-captures-come-from-a-script-that-drives-the-panel.md)). En español, las palabras propias del panel
están en español ([ADR 283](0283-the-panel-speaks-its-readers-language.md)), y el panel muestra lo que escribió una
persona tal como se escribió. La demostración escribe sus organizaciones, las descripciones de sus asientos, sus notas y
sus pagadores como lo haría una persona, en inglés: una imagen en español mostraría los dos idiomas. Y las imágenes se
tomaban con un reloj detenido antes de los días del riel simulado, que solo avanzan, uno en cada cierre: un archivo de
liquidación aparecía recibido antes del día que liquida.

## Opciones consideradas

1. El panel traduce las palabras de la demostración: son lo que escribió una persona, y el panel tendría que
   distinguirlas de cualquier otra cosa que escriba una persona.
2. La demostración escribe sus palabras en el idioma de su corrida, y cada idioma de las imágenes tiene una demostración
   propia.
3. Las imágenes en español muestran el inglés de la demostración.

## Decisión

La opción 2.

- `LEDGER_DEMO_LANGUAGE=es` hace que `deploy/local/demo-data.mjs` escriba en español las organizaciones, las
  descripciones, las notas y los pagadores. Los nombres de personas, lugares y códigos son los mismos en los dos.
  `make demo` escribe en inglés, como antes.
- Las organizaciones y las descripciones son la forma en que una repetición de la demostración encuentra lo que hizo, así
  que una demostración en un idioma no encuentra lo que hizo la otra. `make captures` hace todos los idiomas en una sola
  corrida, uno después del otro, cada uno en una pila de pruebas creada desde cero, con su demostración escrita en ese
  idioma: `CAPTURE_LANGUAGE` dice cuáles, y si no lo dice, inglés y español.
- El script encuentra los nombres de la demostración en el idioma de su corrida, en sus propios textos
  (`web/captures/texts`).
- La demostración cierra tres días del riel en unos pocos minutos, así que los días del riel van por delante del reloj. El
  script escribe cada día del riel a su distancia del día abierto del riel, que le pregunta al simulador, y cada una de
  las demás fechas a su distancia del reloj: nunca se muestra un archivo de liquidación recibido antes del día que
  liquida. Las fechas que escribe el panel siguen siendo las mismas en cada corrida.

## Consecuencias

- Una imagen en español muestra solo español, salvo los nombres de personas, lugares y códigos.
- `make captures` tarda cerca del doble que con un solo idioma: dos pilas de pruebas, una después de la otra.
- Las imágenes en inglés se vuelven a hacer en la misma corrida que las de español, desde el mismo commit.

# 285. La comprobación mecánica del panel recorre cada idioma en un navegador propio, a la vez

[English](../../adr/0285-each-language-is-checked-in-a-browser-of-its-own.md) <!-- source: sha256 0851bd0718d1a098 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

La comprobación mecánica de la interfaz mide cada ruta, cada diálogo y los estados de cada pantalla que lee, en cuatro
anchos ([ADR 147](../../adr/0147-the-interface-is-checked-by-measuring-the-dom.md)), en cada idioma del panel. Con el
español ([ADR 283](0283-the-panel-speaks-its-readers-language.md)) lo mide todo dos veces. En la primera ejecución con
los dos idiomas, el paso de las pruebas del panel en un navegador tardó 557 segundos, de los que la comprobación tardó
241 en inglés y 263 en español, una después de la otra; y el trabajo que las corre, que se detuvo después de ese paso,
llevaba 828 segundos, frente a 836 del trabajo más largo de esa ejecución. Ese trabajo no puede volverse el más largo
del CI. Su navegador corre en un contenedor de 2 GB
([ADR 146](../../adr/0146-the-panel-is-tested-in-a-browser-in-a-container.md)).

## Opciones consideradas

1. Un solo navegador para todo, como antes. El trabajo crece en el tiempo de la comprobación por cada idioma.
2. Dos workers de Playwright en el mismo contenedor. Cada uno arranca su propio navegador, y dos no caben en sus 2 GB;
   subir el límite renuncia al presupuesto de un navegador.
3. La comprobación de cada idioma en un navegador propio, cada uno en su propio contenedor con el mismo límite, todos a
   la vez; los demás archivos de pruebas antes y después de ella, en el orden en que corrían.
4. Menos anchos o menos pantallas en el segundo idioma. Comprueba menos, así que no es una opción.

## Decisión

La opción 3. La comprobación solo lee: lo que necesita para abrir un diálogo, una cuenta, una reserva y una invitación,
cada corrida lo hace para sí misma, con nombres propios, y no confirma nada. Así, dos corridas a la vez no ven los
cambios de la otra. Los archivos que escriben corren antes de la comprobación, como corrían; los de la seguridad del
panel corren después, como corrían, porque dejan nombres hechos de HTML en las pantallas que la comprobación mide.

`make test-web` corre los archivos que van antes de la comprobación, luego un navegador por idioma con
`LEDGER_LAYOUT_LANGUAGES` puesto en ese idioma, todos a la vez, y luego los archivos que van después. Cada corrida se
nombra con `LEDGER_BROWSER_RUN` y guarda sus propios resultados y su reporte en `web/test-results`. Cada contenedor
escribe la mayor memoria que tomó, y el resumen de la ejecución la dice bajo su paso. `PLAYWRIGHT_ARGS` sigue corriendo
lo que nombra en un solo navegador, con todos los idiomas.

## Consecuencias

- El paso tarda más o menos lo que la comprobación del idioma más largo, más los archivos de antes y de después, en
  lugar de la suma de los idiomas.
- Los cuatro procesadores del runner se reparten entre dos navegadores a la vez, así que cada comprobación tarda algo más
  que sola.
- Cada contenedor conserva su límite de 2 GB, y el resumen muestra cuánto de él tomó cada uno.
- Un tercer idioma suma un tercer navegador a la vez, que la memoria del runner tiene que aguantar.
- Las líneas de los navegadores que corren a la vez se mezclan en el registro; el título de cada prueba nombra su idioma.

# 299. La comprobación mecánica abre cada pantalla una vez y cambia el tamaño de la ventana para cada ancho

[English](../../adr/0299-the-mechanical-check-resizes-the-window-for-every-width.md) <!-- source: sha256 0f4514a110eb5c74 -->

- Estado: aceptada
- Fecha: 10 de diciembre de 2026

## Contexto

La comprobación mecánica de la interfaz mide cada ruta, cada diálogo y los cuatro estados de cada pantalla que lee, en
cuatro anchos ([ADR 147](0147-the-interface-is-checked-by-measuring-the-dom.md)), en cada idioma, cada idioma en un
navegador propio ([ADR 285](0285-each-language-is-checked-in-a-browser-of-its-own.md)). Cargaba cada pantalla de nuevo
en cada ancho, así que cada ruta, cada diálogo y cada estado se cargaba cuatro veces en cada idioma. En el runner del
CI, de cuatro procesadores, la comprobación tardó 395 de los 776 segundos del trabajo que la corre, un trabajo que no
puede volverse el más largo del CI: en cada idioma, 1,9 minutos las rutas, 1,7 los diálogos y unos 45 segundos por
ancho los estados.

## Opciones consideradas

1. Cargar cada pantalla de nuevo en cada ancho, como antes.
2. Menos anchos, o menos pantallas en un idioma. Comprueba menos, así que no es una opción.
3. Cargar cada pantalla una vez, en el primer ancho, y medirla en cada ancho cambiando el tamaño de la ventana. Una
   pantalla a la que se le cambia el tamaño se acomoda como una cargada en ese ancho mientras solo su estilo dependa del
   ancho: una prueba unitaria falla cuando el código del panel lee un ancho de la ventana (`matchMedia`,
   `ResizeObserver`, `innerWidth` y similares).
4. Más navegadores a la vez. Los cuatro procesadores del runner ya se reparten entre dos navegadores y la pila de
   pruebas.

## Decisión

La opción 3, para las rutas, los diálogos y los estados. Un diálogo es el `<dialog>` propio de la página, ubicado solo
por su estilo, así que uno abierto en el primer ancho se mide en cada ancho sin abrirlo de nuevo. La comprobación de
accesibilidad sigue corriendo en el primer ancho.

La imagen del navegador, que solo necesitan las pruebas en un navegador, se construye mientras arranca la pila de
pruebas, y no después.

## Consecuencias

- Cada ruta, cada diálogo y cada estado se carga una vez en cada idioma en lugar de cuatro; la comprobación mide las
  mismas pantallas, en los mismos anchos y en los mismos idiomas.
- Si el código del panel leyera el ancho de la ventana, una pantalla a la que se le cambia el tamaño podría acomodarse
  distinto de una abierta en ese ancho, y la comprobación no lo vería: la prueba unitaria falla antes, y el ancho se
  queda en el estilo.
- El resumen de la corrida guarda el tiempo de cada paso.

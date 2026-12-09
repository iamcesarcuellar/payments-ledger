# 283. El panel habla el idioma de quien lo lee, y dice el inglés de la API según su tipo o su forma

[English](../../adr/0283-the-panel-speaks-its-readers-language.md) <!-- source: sha256 4ebec6159df7aa9a -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

El panel tiene claves de traducción desde su primer día ([ADR 11](../../adr/0011-panel-stack.md)), y solo textos en inglés. Ahora
tiene también el español de Colombia. Tres cosas que ve quien lo lee no están en sus archivos de textos. Las fechas, los
números y el dinero que escribe. Los problemas con que responde la API, cuyo título es un valor del contrato de la API. Y
los textos que el backend escribe en inglés y guarda con lo que hizo: la descripción de un asiento o de una reserva que
hizo una operación, el motivo por el que se rechazó un archivo de liquidación, la última falla de un lote, el error de un
intento de un webhook, los nombres propios del simulador. Una pantalla en español que muestra eso en inglés mezcla los
dos idiomas. Y el script principal llevaba todos los textos en inglés: un segundo idioma en él haría que cada lector
descargara los dos.

## Opciones consideradas

1. La API responde en el idioma de la solicitud: sus títulos y sus textos cambian de una solicitud a otra, el backend
   guarda sus textos en dos idiomas, y lo que almacena, la descripción de un asiento, se queda en el idioma de la
   solicitud que lo hizo. El backend y el contrato publicado cambian.
2. El panel dice en el idioma de quien lo lee lo que manda la API: un problema, según su tipo, que la API publica y
   conserva para cada falla; un texto del backend, según su forma, el inglés tal como lo escribe el backend, con un hueco
   para cada valor. Lo que el panel no reconoce, lo muestra tal como llegó.
3. El panel deja eso en inglés, y lo dice.

## Decisión

La opción 2.

- Los idiomas son el inglés y el español de Colombia (`web/src/i18n/languages.ts`). Cada uno tiene un archivo de textos
  con las mismas claves, las formas de plural que necesita y los mismos huecos para los valores; `make lint` (`parity`) y
  las pruebas unitarias del panel fallan si no es así. Los textos de cada idioma son un script aparte, que se descarga
  cuando se elige el idioma. Los del inglés se descargan siempre también, porque las formas del backend son las del
  inglés.
- La primera vez, el panel empieza en el primero de los idiomas del navegador que tenga, y cualquier español es el de
  Colombia; si no, en inglés. Un selector arriba de las pantallas de inicio de sesión y en el menú lo cambia, y el panel
  guarda la elección en el navegador. La página dice su idioma (`<html lang>`), para los lectores de pantalla. No se
  dibuja nada antes de que estén los textos del idioma.
- Las fechas, los números y el dinero se escriben con la región del idioma (`en`, `es-CO`): en español, punto entre los
  miles, también con cuatro cifras, y coma antes de los decimales. Un monto o una tasa se escriben con punto o con coma
  antes de sus decimales. Lo que se calcula para una región fija se queda como está, como los días de los cortes en la
  zona horaria de Colombia ([ADR 117](../../adr/0117-the-dashboard.md)).
- Un problema se muestra con el título de su tipo en el idioma de quien lo lee (`problemTitles`, uno para cada tipo del
  catálogo); un tipo que el panel no conoce conserva el título tal como llegó. Su detalle ya lo decía su tipo.
- Un texto del backend se compara con las formas en inglés (`systemTexts`), primero las más largas, y se dice en el
  idioma de quien lo lee con los valores que traía. Un valor también se dice en ese idioma cuando tiene una forma propia,
  como una cuenta en un banco o una referencia del riel. Ninguna forma tiene dos huecos seguidos: no se sabría dónde
  termina un valor y dónde empieza el siguiente. Un texto sin forma conocida, como uno que escribió una persona, se
  muestra tal como llegó.
- Las cuentas del sistema de una diferencia de conciliación se nombran por su función, como en todas las demás
  pantallas.

## Consecuencias

- El backend y el contrato de la API no cambian, y la API sigue respondiendo en inglés.
- Un cambio de un texto que escribe el backend pide el mismo cambio en su forma, o el panel muestra el texto nuevo tal
  como llega, en inglés. Las pruebas del panel dicen cada forma en cada idioma con los valores que recibe.
- Lo que escribió una persona, una descripción o una nota, se muestra tal como se escribió, en el idioma en que se
  escribió.
- El script principal pesa 586 kB minificado y 185 kB comprimido, por debajo del límite de la advertencia, puesto en
  600 kB con su razón en `web/vite.config.ts`. Los textos del inglés pesan 123 kB y los del español 138 kB, y cada uno
  se descarga aparte.
- Cada pantalla se mide en los dos idiomas en los cuatro anchos ([ADR 147](../../adr/0147-the-interface-is-checked-by-measuring-the-dom.md)),
  y el español, más largo, tiene que caber en sus cajas como el inglés.

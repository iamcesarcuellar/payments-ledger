# 282. Cada documento tiene su par en español, y make lint mantiene juntos a los dos

[English](../../adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) <!-- source: sha256 e653cca388c326dd -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

Todo lo que una persona lee en el repositorio se escribe en inglés y en el español de Colombia: el panel, la portada,
cada documento y cada acta de decisión, y las palabras dentro de los dibujos, las gráficas y las imágenes del panel. Una
traducción está bien el día en que se escribe; el siguiente cambio del inglés la deja atrás, y a quien lee el español se
le dice algo que el producto ya no hace. Dos idiomas que se separan sin dar señal son peores que uno.

## Opciones consideradas

1. Un servicio o un programa que traduzca en cada cambio: necesita una cuenta o un servicio fuera del repositorio, y lo
   que escribe no es la lectura de nadie de lo que dice el inglés.
2. Traducciones a mano y una revisión antes de cada versión: la revisión encuentra lo que busca, y entre una y otra los
   dos idiomas se apartan.
3. Traducciones a mano, cada documento en español junto a su inglés, con el mismo nombre y con la huella del inglés que
   dice, y una comprobación de `make lint` que compara los dos: su forma y lo que se puede comparar sin leer las
   palabras.

## Decisión

La opción 3.

- El español de `README.md`, `SECURITY.md` y `CONTRIBUTING.md` está junto a cada uno, con `.es.md`; el de un documento
  de `docs` está en `docs/es`, con las mismas carpetas y el mismo nombre. El nombre nunca se traduce: es lo que los
  empareja. Las imágenes con palabras hacen lo mismo: `docs/es/drawings`, `docs/es/performance/charts`, y
  `docs/captures/es` para las imágenes del panel (ADR 277). El inglés es lo que GitHub muestra primero.
- Cada documento en inglés enlaza su par justo debajo de su título, `[Español](…)`, y cada uno en español enlaza de
  vuelta, `[English](…)`, con la huella de su inglés al lado: `<!-- source: sha256 … -->`, los primeros 16 dígitos del
  SHA-256 de lo que una persona escribió del inglés. Lo que un comando vuelve a escribir en los dos idiomas a partir de
  los mismos datos queda por fuera (las cifras, sus tablas, la cobertura, los diagramas que salen del código, el índice
  de las actas de decisión por número, las palabras de `make help`), y de las listas que salen del código solo cuenta lo
  que una persona escribió en ellas: un cambio del código no pide una traducción, y un cambio de las palabras sí.
- `make lint` (`parity`, `deploy/docs/parity.mjs`, Node sin paquetes en la imagen fijada, sin red) falla cuando un
  documento en inglés no tiene español y no está en `deploy/docs/untranslated.txt`, con su razón, o uno en español no
  tiene inglés; cuando una huella no es la del inglés tal como está ahora; cuando un par no tiene los mismos encabezados,
  en los mismos niveles y en el mismo orden, los mismos bloques de código, los mismos diagramas, las mismas marcas de
  los comandos que los escriben o, sección por sección, el mismo código, los mismos enlaces, las mismas imágenes y los
  mismos números. Un enlace de un documento en español debe llevar al español de lo que lo tiene, y al encabezado del
  mismo lugar; un número se compara como un valor, y cada idioma lo escribe a su manera (`1,234.5` y `1.234,5`;
  `4 December` y `4 de diciembre`). También falla cuando los textos del panel o de las imágenes del panel de un idioma
  no tienen las claves de los del otro, las formas del plural que necesita cada idioma o los mismos lugares para los
  valores.
- Una vez que un cambio del inglés se lleva al español, `make fingerprint DOCUMENTS=…` escribe en él la nueva huella del
  inglés.
- Lo que escribe un comando, lo escribe en los dos idiomas: las listas de `make reference`, los índices de las actas de
  decisión, los diagramas, las cifras, las tablas y las gráficas, la cobertura y las garantías de la base de datos.
- Las palabras son las del [glosario](../glossary.md), que tiene una columna en español, y la
  [hoja de estilo](../spanish-style.md) dice cómo se escriben los números, las fechas, el dinero, las mayúsculas, las
  comillas y el estado de un acta de decisión, y qué nunca se traduce.

## Consecuencias

- Un cambio del inglés no pasa `make lint` hasta que se toca su español y se vuelve a escribir su huella; un documento
  que se agrega en inglés no pasa hasta que tiene su español, o su línea, con una razón, en la lista de lo que aún no se
  ha traducido.
- La comprobación compara lo que se puede comparar sin entender las palabras: una frase que dice otra cosa con los
  mismos números, enlaces y código la pasa. Quien lleva un cambio lee los dos.
- Dos idiomas duplican lo que cuesta cambiar un documento, y `make lint` lee cada documento dos veces.

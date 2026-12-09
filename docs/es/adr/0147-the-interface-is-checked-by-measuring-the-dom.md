# 147. La interfaz se comprueba midiendo el DOM, en cuatro anchos

[English](../../adr/0147-the-interface-is-checked-by-measuring-the-dom.md) <!-- source: sha256 b04fbd578d20e0d5 -->

- Estado: aceptada
- Fecha: 1 de diciembre de 2026

## Contexto

El panel se debe leer bien a 1.280, 1.440 y 1.920 píxeles y en un teléfono, en cada idioma que tiene, en cada ruta y
en cada diálogo, en los cuatro estados de una pantalla que lee (cargando, vacía, error y un permiso que le falta al
rol). Mirar imágenes del panel no escala y una máquina no lo puede repetir; los valores que vienen de la API nunca se
deben mostrar tal como llegaron.

## Opciones consideradas

1. Imágenes del panel comparadas con imágenes aprobadas.
2. Medir el DOM: lo que se sale de su caja o de la ventana, leído de la disposición del propio navegador.

## Decisión

La opción 2, en el navegador del ADR 146.

- Cada ruta del router y cada diálogo de la confirmación compartida se recorren a 1.280, 1.440, 1.920 y 390 píxeles
  de ancho, en cada idioma de `web/src/i18n/locales`, y los cuatro estados de cada pantalla que lee se fuerzan
  interceptando su primera respuesta. Una prueba unitaria falla cuando el router tiene una ruta, o el código un
  diálogo, que no tienen las listas que recorre la comprobación.
- Un elemento falla cuando su contenido es más ancho que su caja y la caja no se desplaza a propósito, o cuando
  se sale de la ventana. Lo que puede ser más ancho a propósito está listado en la comprobación con su motivo: una
  tabla que se desplaza dentro de su propia región, una caja hecha para desplazarse, un valor cortado con puntos
  suspensivos cuyo texto completo aparece al pasar el puntero o está a un paso, un texto solo para lectores de
  pantalla, y un payload mostrado tal como es.
- Cada ruta y cada diálogo pasan la comprobación automática de accesibilidad (axe) sin ningún hallazgo de impacto
  serio o crítico. Una comprobación automática encuentra solo una parte de lo que hace accesible una interfaz; no
  reemplaza una revisión hecha por personas.
- Un código de la API (un estado, un tipo, un motivo) mostrado tal como llegó es una falla: la comprobación reúne los
  códigos de cada respuesta y los busca entre los textos de la página. El linter rechaza que se muestre un campo así
  sin una traducción.

## Consecuencias

- La comprobación encuentra desbordamientos y códigos sin traducir, no fealdad: una disposición puede pasar y aun así
  verse mal.
- No se puede agregar una ruta o un diálogo nuevo sin que la comprobación lo recorra.
- Una excepción es una línea con su motivo en la comprobación misma, revisada como cualquier otro cambio.

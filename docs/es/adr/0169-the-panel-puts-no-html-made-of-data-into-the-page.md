# 169. El panel no pone en la página HTML, código ni direcciones hechos con datos

[English](../../adr/0169-the-panel-puts-no-html-made-of-data-into-the-page.md) <!-- source: sha256 2ff387c6edb4e1e2 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

React escribe el texto como texto; por eso un nombre como `<img src=x onerror=…>` se muestra como esos
caracteres. Pero React también deja que el código escriba HTML (`dangerouslySetInnerHTML`, `innerHTML`,
`document.write`), y una dirección hecha con datos (`href={…}`, `window.open`, `location`) puede ser una
dirección `javascript:`. La política de seguridad de contenido prohíbe el código en línea (ADR 163), pero el
HTML inyectado en la página todavía podría cambiar lo que una persona ve o envía. Nada comprobaba que el código
se mantuviera lejos de esas vías.

## Opciones consideradas

1. La revisión.
2. Un plugin de reglas de seguridad para ESLint: una dependencia nueva, y la mayoría de sus reglas tratan de
   servidores.
3. Reglas del propio ESLint: `no-restricted-syntax` contra cada forma de escribir HTML o una dirección hecha con
   datos, y `no-eval`, `no-new-func` y `no-script-url`, que `make lint` corre con las advertencias como errores.

## Decisión

La opción 3: ninguna dependencia nueva. Un atributo que recibe una dirección en cualquier elemento (`href`,
`src`, `srcSet`, `formAction`, `xlinkHref`), o `action` en un elemento de la página, no puede recibir una
expresión; el panel se mueve entre sus rutas con el router, nunca hacia una dirección hecha con datos. Una prueba
en el navegador le da a una billetera un nombre escrito en HTML y comprueba que la página muestra su texto y que
nada de él se ejecuta.

## Consecuencias

- Un enlace a una dirección que cambia, si el panel llega a necesitar uno, pasa por una función propia que
  comprueba el esquema de la dirección, y a la regla se le avisa de ella en el mismo cambio.
- Las reglas leen el código del panel, no el de sus librerías.

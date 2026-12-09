# 146. El panel se prueba en un navegador real, en un contenedor, contra la pila de pruebas

[English](../../adr/0146-the-panel-is-tested-in-a-browser-in-a-container.md) <!-- source: sha256 16a7743200c40ee1 -->

- Estado: aceptada
- Fecha: 1 de diciembre de 2026

## Contexto

El panel no tenía pruebas propias. Sus caminos críticos (recibir un pago, reembolsarlo, enviar una dispersión en un
lote, aprobar un ajuste, un token que se muestra una vez) y sus casos límite (un doble clic, una respuesta lenta o
perdida, dos pestañas, una sesión que termina) solo se ven en un navegador que habla con la API real. No se puede
instalar nada en el host.

## Opciones consideradas

1. Solo pruebas unitarias de los componentes, con un DOM simulado.
2. Una herramienta de automatización del navegador que corre en el host.
3. Pruebas unitarias para la lógica del panel, y un navegador en una imagen de contenedor fijada que maneja el panel
   de la pila de pruebas (ADR 143), con sus datos de demostración.

## Decisión

La opción 3, que se corre con `make test-web`.

- **Las pruebas unitarias** (Vitest) cubren la lógica propia del panel: el dinero y su lectura, los porcentajes y los
  plazos, las decisiones que una pantalla toma a partir de una respuesta, los formatos, y que las listas de rutas y de
  diálogos que recorre el navegador sean las del router y las de los propios diálogos. Corren en el contenedor de las
  herramientas del panel, con su cobertura.
- **El navegador** es Chromium, de la imagen de Playwright de la versión exacta que fija `web/package.json`, en la red
  de la pila, contra el servidor del panel, que reenvía `/api` a la API como lo hace en desarrollo. Nada se publica en
  el host.
- **Los caminos** inician sesión como las personas de la demostración, una por rol, y crean sus propios datos con
  valores únicos, así que una prueba nunca depende de los de otra.
- **Los casos límite** son una prueba cada uno: un doble clic y un doble envío mandan una sola solicitud; una
  respuesta lenta desactiva el botón y dice que está esperando; una respuesta perdida se reintenta con la misma clave
  de idempotencia y crea una sola fila; la respuesta de una búsqueda más antigua nunca reemplaza la de una más
  reciente; la misma acción en dos pestañas ocurre una vez y la otra pestaña la muestra; una sesión cerrada en otra
  pestaña le permite a la persona seguir después de iniciar sesión; una sesión que terminó lleva a la persona a
  iniciar sesión y la devuelve adonde estaba, y un permiso que le falta al rol, en cambio, se dice en su pantalla.
  Las condiciones de la red se crean interceptando las solicitudes en el navegador, nunca esperando un tiempo fijo.
- **Un efecto por escritura, por construcción.** Cada solicitud del panel pasa por una sola función de `src/lib`, y el
  linter rechaza una solicitud hecha en cualquier otro lugar. Allí, una escritura pedida otra vez mientras la misma
  sigue en camino (igual método, ruta, organización, clave de idempotencia y cuerpo) comparte la respuesta de la
  primera y no envía nada más. Así, un doble clic, un doble envío o un diálogo confirmado dos veces tiene un solo
  efecto y muestra un solo resultado en cada acción que escribe, también en las transiciones de estado que no llevan
  clave de idempotencia; las pruebas en el navegador lo muestran en un formulario y en una transición, y una prueba
  unitaria muestra la función misma. Un reintento después de una respuesta perdida envía el mismo cuerpo, y por tanto
  la misma clave: un formulario conserva lo que calculó para el primer intento, como el vencimiento de un token.
- **Ninguna prueba se reintenta**: una prueba que pasa solo a veces es un defecto. Una falla guarda su traza y su
  reporte para el CI.

## Consecuencias

- Se prueba un solo motor, Chromium; el panel no se comprueba en Firefox ni en WebKit.
- Una corrida necesita la pila de pruebas, así que tarda minutos y necesita la pila de desarrollo apagada.
- La imagen del navegador es grande y se descarga una vez por máquina; su versión cambia solo con `@playwright/test`.

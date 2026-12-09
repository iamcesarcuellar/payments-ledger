# 183. Un escaneo pasivo de la pila de pruebas

[English](../../adr/0183-a-passive-scan-of-the-stack-under-test.md) <!-- source: sha256 424de15df922fe9f -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Las pruebas comprueban cada control con su propio caso, y `make audit` lee el código y las imágenes en reposo. Nada
miraba la pila en marcha desde afuera, como la lee un escáner: los encabezados, las cookies y el contenido de cada
respuesta que da su servidor web, las páginas y el código del panel, las respuestas públicas de la API y sus rechazos,
la consola del simulador. Las reglas del CI para main nombran seis trabajos, así que una comprobación nueva corre
dentro de uno de ellos; y ninguna solicitud puede salir de la máquina.

## Opciones consideradas

1. El baseline scan de ZAP, desde su imagen con los scripts empaquetados, contra la pila de pruebas.
2. El automation framework de ZAP, desde su imagen mínima, con un plan propio del proyecto, dentro de `make test-web`.
3. Un escaneo activo, que envía ataques.

## Decisión

La opción 2: ZAP 2.17.1 (Apache License 2.0), imagen `zaproxy/zap-bare:2.17.1`, fijada en `compose.yaml`.

- **Qué hace.** `deploy/test/scan.yaml` rastrea el servidor web del panel, envía una lista de solicitudes (las páginas
  del panel, un recurso que no existe, las respuestas públicas de la API y sus rechazos de una solicitud sin
  credenciales o sin token CSRF, la consola del simulador), comprueba que cada respuesta tenga el estado que se espera
  y lee cada respuesta solo con las reglas pasivas: no se envía ninguna solicitud de ataque. No inicia sesión.
- **Qué lo hace fallar.** Cada alerta que queda, incluidas las informativas. Una alerta que se acepta se filtra en el
  plan con su razón y su fecha de revisión (ADR 182), y `make audit` rechaza un filtro que no las tenga o cuya fecha ya
  pasó. Las cinco aceptadas hoy: la cookie CSRF sin HttpOnly (el panel la lee, ADR 159), texto del código de las
  librerías en el bundle minificado, leído como un comentario, y tres notas para quien configura el escáner (una
  aplicación de una sola página, una solicitud de inicio de sesión, una cookie de sesión).
- **Dónde corre.** `make test-web` lo corre después de las pruebas del navegador y antes de la comprobación de los
  registros, en el trabajo del panel del CI; `make test-scan` lo corre solo, con la pila, sus datos de demostración y
  la comprobación de los registros. La contraseña de su inicio de sesión rechazado es un valor más que los registros no
  pueden llevar (ADR 179).
- **Hasta dónde llega.** Su contenedor está endurecido como los del producto (ADR 177) y está en una red propia,
  interna, que solo comparte con el servidor web de la pila: no llega a ningún otro servicio de la pila ni a nada fuera
  de la máquina. Arranca en silencio: no busca actualizaciones ni noticias, y no descarga ningún complemento.

## Consecuencias

- Cada respuesta de la superficie pública se lee en cada ejecución del trabajo del panel: un encabezado perdido, una
  cookie sin sus atributos, un servidor que dice su versión o una librería vulnerable en el código del panel detienen
  el CI.
- Lo que no cubre: lo que solo alcanza una persona que inició sesión (esas respuestas llevan los mismos encabezados,
  que comprueban las pruebas de la API y del panel), un ataque de cualquier tipo y un despliegue distinto de la pila de
  pruebas.
- La imagen ocupa unos 550 MB en disco; el CI la guarda con las demás imágenes fijadas.

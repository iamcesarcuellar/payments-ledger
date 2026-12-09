# 231. La API cambia primero; el panel, el worker y el simulador, después de que ella quedó en firme

[English](../../adr/0231-the-api-changes-first-then-the-panel.md) <!-- source: sha256 9322069056c8123d -->

- Estado: aceptada
- Fecha: 5 de diciembre de 2026

## Contexto

El panel es una aplicación aparte que le habla a la API solo por HTTP: su servidor web reenvía `/api` al Service de la
API ([ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md)). Durante un cambio, el panel y la API de versiones
distintas pueden encontrarse: una página cargada desde una versión llama a la API de la otra. Las sesiones viven en la
base de datos y el token CSRF es una cookie que el programa cliente devuelve, así que una sesión sobrevive al paso a la
versión nueva de cualquiera de los dos.

## Opciones consideradas

1. Pasar los cuatro servicios juntos: un panel de la versión nueva puede llamar a una API que luego se deshace, y
   terminar hablándole a la versión anterior de todos modos.
2. Primero el panel: un panel nuevo llamaría a la API anterior, que no sabe lo que agregó la nueva.
3. Primero la API; el panel, el worker y el simulador, solo una vez que el cambio de la API quedó en firme.

## Decisión

La opción 3. El Rollout de la API pasa a la versión nueva por sí solo una vez que su análisis previo pasa; los del
panel, el worker y el simulador esperan, con sus pods nuevos arriba al lado de los que sirven, hasta que el comando del
cambio les dice que pasen, una vez que también pasó el análisis posterior de la API (`versions.sh`,
[ADR 234](0234-the-commands-of-the-changes-of-version.md)). Si el cambio de la API se deshace, nunca pasan. Un panel de
la versión anterior puede encontrarse con la API nueva durante lo que dura el cambio; un panel nuevo nunca se encuentra
con una API que todavía se pueda deshacer.

La API nunca rompe lo que publicó: la comprobación de los contratos compara el documento OpenAPI de cada cambio con el
de main.

## Consecuencias

- El cambio bueno del ensayo se detiene una vez que el cambio de la API quedó en firme y el del panel no, y lo
  comprueba: el panel de la versión anterior, con una sesión que dio la API anterior, lee cada lectura publicada sin un
  parámetro a través de su reenvío, que ahora llega a la API nueva, y cada una responde como lo hacía antes; y escribe
  una vez (`deploy/test/versions/panel.mjs`, [ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).
- La preparación del panel todavía no sigue la de la API: los análisis miden la API.
- Un cambio termina un poco más tarde: el panel, el worker y el simulador pasan a la versión nueva después del análisis
  posterior.

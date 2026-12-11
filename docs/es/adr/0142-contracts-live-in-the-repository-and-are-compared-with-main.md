# 142. Los contratos viven en el repositorio y se comparan con main

[English](../../adr/0142-contracts-live-in-the-repository-and-are-compared-with-main.md) <!-- source: sha256 69f726bbd37739ae -->

- Estado: aceptada; modifica [ADR 2](0002-module-boundaries.md) y [ADR 80](0080-event-schemas-in-the-repository.md)
- Fecha: 1 de diciembre de 2026

## Contexto

Cuatro cosas salen del sistema y los programas cliente dependen de ellas: la API HTTP bajo `/api/v1`, los cuerpos de
los eventos, las entregas de los webhooks y los tipos de problema de sus errores. La API solo se describía a sí misma
mientras corría; los esquemas de los eventos solo se comprobaban contra los eventos que producían las pruebas dentro
del proceso; nada comparaba lo que publica una rama con lo que publica main, así que un cambio incompatible podía
llegar a main sin que nadie lo notara.

## Opciones consideradas

1. Revisar a mano cada cambio.
2. Un registry de esquemas alojado, o un servicio alojado de comparación de APIs.
3. Cada contrato como un archivo del repositorio, escrito o comprobado por un comando, y comparado con el de main por
   herramientas gratuitas que corren en contenedores.

## Decisión

Opción 3: ningún servicio pagado, ningún registry externo.

- **La API.** `make openapi` escribe `docs/api/openapi.json` a partir de lo que sirve la API, con sus claves en orden
  para que un cambio se vea como un diff legible. Una prueba de la pila completa comprueba que la API sirve exactamente
  ese archivo. `make test-contracts` lo compara con el de main usando oasdiff (Apache-2.0, una imagen fijada) y falla
  ante cada cambio de nivel error o warning que `docs/api/declared-changes.md` no declare; un campo opcional que se
  quita de una respuesta, que oasdiff reporta solo como información, se sube a error
  (`deploy/test/oasdiff-levels.txt`). Un cambio incompatible es uno que notaría un programa cliente existente: una
  operación, un parámetro, un campo de una respuesta o un valor de un enum que se quita o se renombra, una solicitud que
  se vuelve más estricta (un campo o un parámetro nuevo y obligatorio, un tipo o un rango más estrecho), o una respuesta
  que se vuelve más laxa de una forma que un programa cliente debe manejar. La sección «Qué cambia dentro de /api/v1»
  de la guía dice lo mismo en palabras.
- **Los eventos.** Cada evento que producen las pruebas, en la aplicación de pruebas y en la pila completa, se valida
  contra su esquema de `docs/events/schemas` (JSON Schema 2020-12). La comprobación de compatibilidad compara cada
  versión de un esquema que tiene main con la de la rama: una versión solo puede ganar campos opcionales. Cualquier otra
  cosa necesita una versión nueva del tipo, o una línea en `docs/events/declared-changes.txt` que nombre la ruta y diga
  por qué.
- **Los problemas.** `docs/api/problems.md` y el código deben nombrar los mismos tipos. Una corrida de todos los
  conjuntos de pruebas cuenta los tipos que provocó y falla cuando uno documentado nunca se provocó, o cuando la API
  respondió uno que el catálogo no tiene; los pocos que solo la pila completa puede provocar los provocan sus propias
  pruebas. Un tipo al que no puede llegar ninguna solicitud de la configuración de hoy (`access-denied`, la respuesta a
  un rechazo de acceso de los filtros de seguridad, que hoy ninguna regla produce) está en la lista de las pruebas con
  su motivo, y una prueba unitaria comprueba que su respuesta es la documentada.
- **Los webhooks.** Los dos ejemplos de comprobación de `docs/events/webhooks.md`, el de Java y el de shell, los corre
  una prueba de la pila completa contra una entrega real, y deben aceptarla, y rechazarla en cuanto cambia un byte.
- **Las fronteras.** Una prueba de arquitectura mantiene cada módulo de dominio dentro de su propio paquete, sus eventos
  y los puntos de encuentro que nombran las decisiones, y el SQL de cada módulo dentro de su propio esquema.

## Consecuencias

- Un cambio incompatible hace fallar el CI salvo que se declare, con una fecha y un motivo, o se publique como una
  versión nueva.
- Los documentos del repositorio son lo que comprueba el CI, así que no pueden apartarse del código sin una ejecución en
  rojo.
- Lo que cuenta como incompatible en la API es lo que oasdiff reporta como error o como warning, con los niveles que
  este repositorio sube donde los propios de oasdiff dejarían que un programa cliente notara un cambio. Un reporte que
  no es una ruptura real se declara con su motivo, no se oculta.
- La primera comparación no tiene contra qué comparar: main todavía no publica ningún documento, y la comprobación lo
  dice.
- Solo una prueba fallida de los esquemas es un cambio incompatible de los eventos: una corrida que se detiene antes de
  sus pruebas (Maven sin descargar, el código sin compilar), o que termina sin correr ninguna, no comparó nada, y el
  comando falla y lo dice. Comprueba primero esos veredictos, contra un sustituto de Docker
  (`deploy/test/contracts-verdicts.sh`).

# 143. La pila completa de pruebas es un perfil del archivo de compose

[English](../../adr/0143-the-full-stack-under-test-is-a-compose-profile.md) <!-- source: sha256 8498dcb0d64e4335 -->

- Estado: aceptada; modificada por [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md),
  [ADR 179](0179-no-log-carries-a-secret-or-a-persons-data.md), [ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md),
  [ADR 211](0211-dashboards-as-code.md), [ADR 212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md),
  [ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md), [ADR 215](0215-telemetry-without-personal-data.md) y
  [ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)
- Fecha: 1 de diciembre de 2026

## Contexto

Las pruebas del núcleo (ADR 123) corren las piezas de los servicios en una sola aplicación de pruebas sobre una base de
datos de pruebas, con Kafka reemplazado por la lectura propia de la bandeja de salida. No se probaba lo que solo
muestran las piezas reales juntas: eventos a través de un bróker real, dos instancias de la API que publican una misma
bandeja de salida, cada consumidor en su propio proceso, el riel y el banco simulados por HTTP, el servidor del panel
delante de la API, y todo eso sobreviviendo a un proceso que se mata en cualquier momento.

## Opciones consideradas

1. Testcontainers: cada clase de prueba arranca desde la JVM los contenedores que necesita. Necesita el socket de Docker
   dentro del contenedor de las pruebas, lo que le da a ese contenedor el control de todos los contenedores de la
   máquina.
2. Un segundo proyecto de compose con su propio archivo.
3. Un perfil del mismo archivo de compose, con sus propios servicios, su red y su volumen, conducido por un script de
   shell.

## Decisión

Opción 3, que corre con `make test-stack`.

- La pila de pruebas son las imágenes de la pila de desarrollo, corridas otra vez como otros contenedores: una base de
  datos en memoria, un nodo de Kafka con un volumen propio, el simulador, dos instancias de la API, tres workers (uno por
  consumidor, ADR 144) y el servidor del panel. Viven en una red propia donde responden a los nombres de desarrollo, así
  que los servicios no necesitan una configuración propia para ella. Nada se publica en el host, cada contenedor tiene
  un límite de memoria, y ninguno se reinicia.
- Los ejecutores de las pruebas (el mismo JDK y el mismo Maven de las pruebas del núcleo) y de los ejemplos de la guía
  de la API se unen a esa red. El script conduce las fases en orden: los datos de demostración cargados dos veces, los
  ejemplos de la guía, las pruebas de la pila, el caos bajo carga, las invariantes, el simulador ausente y, al final,
  los mensajes que el bróker rechaza.
- El script y las pruebas que corren a su lado se coordinan con archivos en la carpeta de la corrida, nunca con esperas
  fijas. Al salir, el script guarda el registro de cada servicio en esa carpeta y borra los contenedores y el volumen.
- La pila de desarrollo debe estar apagada: una pila a la vez, y la base de datos de desarrollo nunca recibe una
  conexión de una prueba.
- Una semilla nombra cada corrida, para que los tiempos del caos se puedan repetir.

## Consecuencias

- Las pruebas nunca reciben el socket de Docker; solo el script, que corre la persona o el CI, arranca y mata
  contenedores.
- La pila de pruebas son las mismas imágenes que corren en desarrollo, así que lo que demuestra se cumple para ellas.
- Una corrida toma minutos y necesita la pila de desarrollo apagada; es un target de make y un trabajo del CI propios,
  no parte de `make test`.
- Una fase se puede correr sola para investigarla (`STACK_ONLY=chaos`); el CI siempre las corre todas.

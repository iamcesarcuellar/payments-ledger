# 123. Cómo se prueba el backend, y qué se prueba después

[English](../../adr/0123-how-the-backend-is-tested.md) <!-- source: sha256 682512e540f46a19 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Las promesas del libro mayor tratan del dinero que no debe aparecer ni desaparecer, bajo reintentos, carreras y
fallas. Cada promesa necesita una prueba que pueda fallar, que corra igual en cualquier máquina y que diga
qué mostró y qué no.

## Opciones consideradas

1. Pruebas dentro de cada módulo, junto a su código.
2. Un módulo de pruebas, `backend/tests`, que solo se compila con el perfil de Maven `tests` y que corre la API y
   los trabajos del worker contra una base de datos propia, con un comando por cada conjunto de pruebas.

## Decisión

La opción 2. Las imágenes de los servicios nunca lo compilan. Sus conjuntos, cada uno con su propio comando y su
propio resumen:

- **Sin la base de datos** (`make test-unit`): reglas puras, como la aritmética de los cargos, los formatos de los
  archivos y las firmas.
- **Garantías** (`make test-guarantees`): cada regla que hace cumplir la base de datos, leída de la propia base de
  datos ya migrada, se rompe a propósito una vez y se rechaza (ADR 128).
- **Propiedades** (`make test-properties`): operaciones generadas al azar a partir de una semilla se comparan
  con un modelo o con una identidad que se debe cumplir (ADR 125).
- **Concurrencia** (`make test-concurrency`): muchas solicitudes a la vez sobre las mismas filas, ronda tras ronda
  (ADR 126).
- **Casos límite** (`make test-edge-cases`): una prueba por caso: un doble envío, una respuesta perdida, un tiempo
  límite y su reintento, lo que llega dos veces o fuera de orden, el instante de un vencimiento, los bordes de los
  tamaños y de los textos.

`make test` los corre todos sobre una base de datos de pruebas nueva. Lo que puede afirmar cada conjunto, y nada
más: las pruebas de propiedades exploran casos generados al azar y no son exhaustivas; las pruebas de concurrencia
muestran que el defecto no apareció en las corridas hechas, no que sea imposible; las pruebas de las garantías
muestran que la base de datos rechaza cada violación que se intentó.

## Consecuencias

- Una prueba que falla es un hallazgo: o la prueba o el producto está mal, y el producto se corrige cuando el error
  es suyo. Una prueba nunca se debilita, se apaga ni se vuelve a correr hasta que pase; una prueba que falla solo a
  veces es un defecto cuya causa se busca.
- Ninguna prueba espera un tiempo fijo: cada una espera una condición, con un límite (ADR 129 para el reloj del
  producto).
- Se prueban después, cada uno con su propia decisión: Kafka, el simulador y el panel en contenedores reales, los
  contratos de la API y de los eventos, los flujos de extremo a extremo, las pruebas propias del panel y su
  comprobación mecánica, las reglas de arquitectura de los módulos, el análisis estático, la cobertura y el CI;
  luego la seguridad; luego la carga y el caos.

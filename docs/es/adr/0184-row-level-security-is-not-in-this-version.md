# 184. La seguridad a nivel de fila no está en esta versión

[English](../../adr/0184-row-level-security-is-not-in-this-version.md) <!-- source: sha256 e6009f6ead2584eb -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Los datos de todas las organizaciones comparten las mismas tablas. Lo que impide que una organización lea o cambie los
de otra es el código: cada consulta lleva la organización activa (ADR 8), y la membresía y el rol se leen en cada
solicitud. PostgreSQL puede agregar una segunda barrera debajo del código: políticas en cada tabla que dejan que una
sesión de la base de datos vea solo las filas de la organización que declara, para que una consulta que olvidara su
organización aun así no encontrara nada de otra.

## Opciones consideradas

1. Seguridad a nivel de fila en cada tabla que tiene una organización, con la organización puesta en cada transacción.
2. Sin políticas; mantener la organización en cada consulta, y probar que ninguna operación cruza de una organización
   a otra.

## Decisión

La opción 2, en esta versión.

- **Qué la reemplaza hoy.** Cada consulta de los servicios nombra su organización. `IsolationTest` recorre cada
  operación de la API que recibe un identificador con los identificadores de otra organización, de todos los tipos:
  cada una le responde 404 a un propietario de esta, las filas de la otra organización son las mismas, tabla por
  tabla, antes y después de cada solicitud, y ninguna respuesta lleva sus identificadores. Los roles de los servicios
  no son dueños de nada (ADR 176), así que tampoco ninguno puede apagar una política después: esa parte del terreno
  está preparada.
- **Lo que costaría.** Una política en cada una de las tablas con organización, y la organización puesta como
  parámetro de cada transacción, en cada camino: las solicitudes de la API, los consumidores y los trabajos de fondo
  del worker (varios de los cuales leen de todas las organizaciones a propósito: el publicador de la bandeja de salida,
  las purgas, el sellado, las invariantes sobre todas las organizaciones), los trabajos de migración. Los trabajos que
  leen de todas las organizaciones necesitarían un rol que se salte las políticas, que es el hueco que las políticas
  deben cerrar. Cada plan de consulta llevaría la condición de la política, y las pruebas que cuentan filas tendrían
  que poner primero la organización.
- **Qué la haría necesaria.** Un despliegue en el que personas ajenas al personal de las organizaciones puedan correr
  SQL contra la base de datos (reportes, analistas, herramientas de soporte); que un cliente o un regulador exija un
  aislamiento que haga cumplir la base de datos; o un defecto que encuentre la prueba de aislamiento y que la
  disciplina del código no haya evitado.

## Consecuencias

- Una consulta que olvidara su organización sería la única barrera entre organizaciones; la prueba de aislamiento es
  lo que la encuentra, para cada operación que publica la API.
- Una operación nueva que recibe un identificador queda cubierta por la prueba de aislamiento por sí sola, a partir
  del mapeo de la API; un camino nuevo que no es una operación de la API (un trabajo de fondo, un consumidor) no, y
  debe nombrar su organización como lo hacen los demás.

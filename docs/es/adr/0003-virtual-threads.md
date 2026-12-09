# 3. Hilos virtuales para atender las solicitudes

[English](../../adr/0003-virtual-threads.md) <!-- source: sha256 1a04c76406c98d40 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Los servicios pasan la mayor parte de su tiempo esperando a PostgreSQL, a Kafka y al riel simulado. Con hilos de
plataforma, cada solicitud que espera ocupa un hilo de un pool limitado, y el tamaño del pool se vuelve el techo del
rendimiento. Java 25 trae los hilos virtuales como una función estable, sin el anclaje en `synchronized` que los
limitaba en versiones anteriores.

## Opciones consideradas

1. Hilos de plataforma con un pool de Tomcat ajustado.
2. Una pila reactiva (WebFlux y R2DBC).
3. Hilos virtuales con la pila bloqueante (Spring MVC, JDBC).

## Decisión

La opción 3, con `spring.threads.virtual.enabled=true` en cada servicio. El código sigue siendo simple y
bloqueante; la concurrencia se limita donde está el recurso real, el pool de conexiones.

## Consecuencias

- Código simple, que se puede depurar, y stack traces legibles, con alta concurrencia.
- El límite es el pool de la base de datos, no el de hilos; hay que dimensionarlo y vigilarlo, y las consultas
  deben seguir siendo cortas para que ninguna conexión quede ocupada mientras se espera otra cosa.
- El estado local de cada hilo se debe usar con cuidado: puede haber millones de hilos virtuales.

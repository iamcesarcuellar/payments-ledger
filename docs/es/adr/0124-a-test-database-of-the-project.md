# 124. Una base de datos de pruebas del proyecto, no contenedores que las pruebas arrancan

[English](../../adr/0124-a-test-database-of-the-project.md) <!-- source: sha256 938c1dc6254ae6ea -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Las pruebas necesitan PostgreSQL 18 con cada migración, y la máquina que las corre también guarda la base de datos
de desarrollo, cuyos datos nunca se deben tocar. Arrancar contenedores desde dentro de las pruebas necesita el
socket de Docker dentro de un contenedor.

## Opciones consideradas

1. Contenedores que las pruebas arrancan a través de una librería que maneja Docker.
2. Una base de datos de pruebas declarada en `compose.yaml`, detrás de su propio perfil, que `make` arranca nueva
   para cada corrida.

## Decisión

La opción 2. El perfil `test` agrega `test-database` (la imagen fijada de PostgreSQL del proyecto, con los datos en
memoria, que se eliminan con su contenedor al final de cada corrida) y `tests` (la imagen fijada del JDK que corre
Maven, con las dependencias en un volumen del proyecto). Los dos viven en una red propia, separada de la de la pila
de desarrollo; no se publica ningún puerto; ninguno se reinicia; cada uno tiene un límite de memoria, y las JVM se
dimensionan según ellos. El socket de Docker nunca se monta.

Una protección corre antes de la primera prueba y se niega a seguir a menos que la base de datos se llame
`ledger_test` y su servidor diga `ledger.environment = test`. Cada conexión de las pruebas se identifica como
`payments-ledger-tests`, así que una mirada a las conexiones de la base de datos de desarrollo muestra que ninguna
vino de ellas.

## Consecuencias

- Desde las pruebas no se puede llegar a la base de datos de desarrollo: otra red, otro nombre, otro parámetro,
  y la protección detiene la corrida antes de que se escriba nada.
- Cada corrida empieza con una base de datos vacía: las migraciones se aplican desde la primera cada vez.
- Lo que cuesta: las pruebas corren solo a través de `make` (o de los mismos servicios de compose), y los dos
  contenedores del perfil deben caber en la memoria de la máquina con la pila de desarrollo detenida o en marcha.
- Los datos en memoria limitan lo que puede guardar una corrida: la corrida larga guarda muchas más filas que la
  normal, así que le da a la base de datos de pruebas un límite de memoria mayor y más espacio para sus datos
  (`make test-soak`).

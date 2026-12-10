# 239. Las migraciones no necesitan un superusuario

[English](../../adr/0239-the-migrations-need-no-superuser.md) <!-- source: sha256 f1c92597c5781f13 -->

- Estado: aceptada; modifica [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Fecha: 6 de diciembre de 2026

## Contexto

Los trabajos de migración se conectan como el administrador de la base de datos, que era un superusuario en todos los
lugares donde habían corrido. El administrador de una base de datos administrada no lo es: es dueño de su base de datos
y crea roles, y PostgreSQL le niega el resto. Al probarlo en PostgreSQL 18.7 con un administrador así, el trabajo del
libro mayor se detuvo en su migración número cuarenta, la que crea los roles, con `permission denied to alter role`:
esa migración declara cada atributo de cada rol, y solo un superusuario puede declarar tres de ellos (`NOSUPERUSER`,
`NOREPLICATION`, `NOBYPASSRLS`), incluso para negarlos. La migración ha corrido en todas las bases de datos que
existen, así que su texto no puede cambiar.

## Opciones consideradas

1. Pedir un superusuario: ninguna base de datos administrada.
2. Editar la migración, y reparar el historial de cada base de datos que la ha corrido.
3. Una segunda versión de esa migración para las bases de datos administradas: dos historiales que difieren para
   siempre.
4. El trabajo corre el mismo texto sin esos tres atributos cuando su administrador no es superusuario, comprueba que
   los roles no tengan ninguno de ellos y anota la migración como en cualquier otro lugar.

## Decisión

La opción 4. Con un administrador que no es superusuario, y solo hasta que el dueño de los esquemas esté preparado, el
trabajo corre las migraciones anteriores a esa, hace que Flyway la anote sin correrla, con su propia versión y su
propia suma de comprobación, y luego, en una transacción, corre su texto sin los tres atributos, le pasa el historial
al dueño y comprueba que ningún rol del producto tenga lo que niegan los atributos. Un rol que ya estaba ahí con más
privilegios detiene el trabajo. Si el trabajo muere a mitad de camino, el dueño no queda preparado y el siguiente
trabajo lo hace otra vez.

## Consecuencias

- Con un superusuario no cambia nada: las mismas sentencias, en el mismo orden.
- La base de datos que resulta es la misma: una prueba migra una con cada tipo de administrador y compara la suma de
  comprobación de cada migración, el dueño de cada objeto y los privilegios de cada rol (`ManagedDatabaseTest`).
- El administrador debe ser dueño de la base de datos y poder crear roles, como el de una base de datos administrada.

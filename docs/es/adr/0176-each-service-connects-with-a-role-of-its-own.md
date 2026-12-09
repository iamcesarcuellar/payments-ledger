# 176. Cada servicio se conecta con un rol propio, y las migraciones corren aparte

[English](../../adr/0176-each-service-connects-with-a-role-of-its-own.md) <!-- source: sha256 02fd96cb6f8776b3 -->

- Estado: aceptada; modifica [ADR 6](0006-plain-sql-migrations.md), [ADR 32](0032-migration-history-in-public.md),
  [ADR 43](0043-simulator-state.md) y [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md);
  modificada por [ADR 239](0239-the-migrations-need-no-superuser.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Cada servicio se conectaba como el administrador de la base de datos, el rol que es dueño de cada objeto y puede
hacer cualquier cosa: apagar los triggers que guardan los asientos, truncar una tabla, leer los esquemas del
otro lado. La API corría las migraciones del libro mayor al arrancar, y el simulador las suyas, así que ambos
necesitaban ese rol. Un SQL colado en cualquier servicio, por un defecto que las comprobaciones no vieron, habría
tenido todo el poder sobre el pasado.

## Opciones consideradas

1. Conservar un solo rol, y confiar en el código y en sus comprobaciones.
2. Un rol por servicio, con lo que necesita su código, y las migraciones corridas por un trabajo propio, como el
   dueño de los esquemas.
3. Además, seguridad a nivel de fila, por organización (ADR 184).

## Decisión

La opción 2.

- **Roles.** `ledger_owner` es dueño de cada esquema del producto y de todo lo que hay en él, y no puede
  conectarse. `ledger_api`, `ledger_worker` y `rail_simulator` se conectan, no son dueños de nada, no pueden
  crear nada (ningún esquema, ninguna tabla, ninguna tabla temporal, nada en `public`) y no son miembros de
  ningún rol. Cada uno recibe, tabla por tabla, lo que su código lee y escribe, y para las actualizaciones,
  columna por columna: las columnas que los triggers de las tablas dejan cambiar, y nada de lo que guardan.
  Ningún rol puede borrar lo que guarda un trigger, truncar, agregar triggers o referencias, ni hacer
  mantenimiento de una tabla. El rol del simulador alcanza solo los esquemas del simulador, y los roles del libro
  mayor, ninguno de ellos. La migración que crea los roles otorga privilegios solo en `common`; cada módulo los
  otorga en su propio esquema, en una migración propia justo después de ella, así que el SQL de ningún módulo
  nombra el esquema de otro (ADR 26).
- **Una columna para un bloqueo.** PostgreSQL deja bloquear una fila con `FOR UPDATE` solo a quien puede
  actualizar alguna de sus columnas: el trabajo de incorporación de los deltas de saldo bloquea los deltas que
  toma antes de borrarlos, así que los dos roles del libro mayor tienen `UPDATE` sobre
  `ledger.balance_deltas.created_at`, y el trigger de la tabla sigue rechazando cada actualización.
- **Trabajos de migración.** Dos contenedores de un solo uso, hechos con las imágenes de la API y del
  simulador, corren antes que sus servicios: primero el del libro mayor, que crea los roles, y luego el del
  simulador. Cada uno se conecta como el administrador y corre sus migraciones como el dueño; en una base de
  datos donde el dueño todavía no está preparado, el del libro mayor corre como el administrador hasta la
  migración que lo crea (esa migración le pasa al dueño cada objeto que ya existe), y el resto como el dueño. El
  historial de cada conjunto pasa al dueño desde el trabajo, entre las dos partes, porque Flyway lo tiene
  bloqueado mientras corre una migración. Cada trabajo fija las contraseñas de sus servicios a partir de su
  configuración, como verificadores SCRAM que calcula el driver, y vuelve a cifrar lo que una rotación dejó con
  una clave antigua (ADR 173). Los servicios ya no migran.
- **Quién tiene qué.** Solo los trabajos tienen la contraseña del administrador; cada servicio tiene la
  contraseña de su propio rol.

## Consecuencias

- Con su rol, un servicio no puede apagar un trigger, cambiar ni borrar lo que guardan los triggers, truncar una
  tabla, volverse el dueño o el administrador, terminar otras sesiones, leer los archivos del servidor ni
  ejecutar programas, aunque se le cuele SQL: una prueba intenta cada una de estas cosas con cada rol y espera el
  rechazo por falta del privilegio.
- La aplicación de las pruebas se conecta con un rol de las pruebas que es miembro del rol de la API y del rol
  del worker, así que cada prueba corre el código del producto con los privilegios de los servicios; lo que una
  prueba prepara o comprueba pasa por el administrador.
- Los privilegios sobre una tabla o una columna nueva se deben otorgar en la migración que la agrega, o el
  servicio que la necesita falla de inmediato: las pruebas lo muestran en la primera corrida.
- `make up`, la pila de pruebas y el CI corren los trabajos antes que los servicios; un trabajo que falla detiene
  los servicios que dependen de él.
- Los roles pertenecen al servidor entero, así que otra base de datos en él los reutiliza; si el dueño está
  preparado se le pregunta a cada base de datos.

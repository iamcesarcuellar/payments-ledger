# 191. La migración es un paso propio en el chart

[English](../../adr/0191-the-migration-is-a-step-of-its-own-in-the-chart.md) <!-- source: sha256 eb665327707d2ec9 -->

- Estado: aceptada; modifica [ADR 6](0006-plain-sql-migrations.md)
- Fecha: 3 de diciembre de 2026

## Contexto

En la pila local, dos trabajos migran la base de datos antes de que arranque cualquier servicio: el del libro mayor,
desde la imagen de la API, y el del simulador, desde la suya, después del trabajo del libro mayor, que crea los roles
(ADR 176). Son los únicos contenedores que reciben la contraseña del administrador: migran como el dueño de los
esquemas, ponen la contraseña del rol de cada servicio y vuelven a cifrar lo que una rotación de claves dejó bajo una
clave vieja (ADR 173, 174). Los servicios se conectan con sus propios roles, que no son dueños de nada.
En un clúster, el mismo orden se tiene que cumplir en cada instalación y en cada actualización, y una migración
fallida debe impedir que arranque la versión nueva.

## Opciones consideradas

1. Los hooks de Helm: los dos trabajos corren antes de que se apliquen los demás objetos del release,
   en la instalación y en la actualización.
2. Un contenedor de inicialización en el pod de cada servicio.
3. Un trabajo fuera del chart, que corre quien despliega antes del chart.

## Decisión

La opción 1.

- **Los trabajos.** `migrate`, desde la imagen de la API, y, solo con `simulator.enabled`, `simulator-migrate`, desde
  la del simulador, como los corre compose: la misma clase, las mismas opciones de la JVM, los mismos parámetros.
  Hooks de `pre-install` y `pre-upgrade` con sus pesos: primero la cuenta de servicio y la política de red de los
  trabajos (que solo abren el servicio DNS y la base de datos), luego el trabajo del libro mayor, luego el del
  simulador. Helm espera a que termine cada trabajo antes del siguiente, y aplica los servicios solo después del
  último.
- **Solo ellos reciben la contraseña del administrador**, y la contraseña del rol de cada servicio, para ponerla; los
  servicios reciben solo la contraseña de su propio rol (ADR 192).
- **Una falla detiene el release.** Un trabajo no vuelve a intentarlo por defecto (`migrations.backoffLimit: 0`; el
  esquema permite hasta seis) y tiene un plazo (`migrations.activeDeadlineSeconds`, treinta minutos). Si falla o se
  le acaba el tiempo, la instalación o la actualización falla ahí: los Deployments nuevos no se aplican, así que no
  arranca ningún servicio nuevo, y en una actualización los pods de la versión anterior siguen corriendo. Flyway
  aplica cada migración en una transacción propia (ADR 6): una que falla deja la base de datos como la dejó la
  migración anterior.
- **Lo que queda.** Cada trabajo se queda después de terminar, con sus registros, hasta que lo reemplaza la siguiente
  instalación o actualización (`hook-
  delete-policy: before-hook-creation`).

Un contenedor de inicialización migraría una vez por pod, en paralelo, y le daría al pod de cada servicio la
contraseña del administrador. Un trabajo fuera del chart se podría olvidar, o correr después de los servicios.

## Consecuencias

- Helm espera a los hooks hasta su `--timeout` (cinco minutos por defecto): una instalación o una actualización cuya
  migración pueda tardar más se corre con un tiempo límite por encima de `migrations.activeDeadlineSeconds`.
- `helm uninstall` deja los últimos trabajos, su cuenta de servicio y su política de red: los hooks no son parte
  de los objetos del release. Se eliminan por sus etiquetas.
- Una migración de una versión más nueva tiene que dejar una base de datos sobre la que pueda correr la versión
  anterior, si las dos van a correr a la vez (ADR 190).
- Nada de esto ha corrido todavía en un clúster.

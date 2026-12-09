# 205. Una persona cambia su propia contraseña

[English](../../adr/0205-a-person-changes-their-own-password.md) <!-- source: sha256 a9621fcff6266b52 -->

- Estado: aceptada; modifica [ADR 119](0119-the-menu-and-the-shared-components.md) y
  [ADR 185](0185-a-second-factor-other-providers-and-password-recovery-wait.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Una persona elige una contraseña cuando se registra (ADR 157), y hasta ahora nadie podía cambiarla después: ni la
persona ni un propietario. Una contraseña que se filtró, o una en la que la persona ya no confía, se quedaba hasta que
se abandonaba la cuenta de usuario. Una contraseña olvidada es otro asunto, que necesita un canal que demuestre quién
la pide, y queda por fuera (ADR 185).

Un cambio de contraseña pide el mismo cuidado que un inicio de sesión. Quien tiene una sesión que no es suya (un
computador que quedó abierto) no debería poder apoderarse con ella de la cuenta de usuario, ni adivinar a través de
ella la contraseña más rápido que a través del formulario de inicio de sesión; y una contraseña que se filtró suele
cambiarse porque alguien más puede haber iniciado sesión con ella.

## Opciones consideradas

1. Cambiarla solo con la sesión.
2. Cambiarla con la sesión y la contraseña actual, contar una contraseña actual equivocada como un inicio de sesión
   fallido, y terminar las otras sesiones de la persona.
3. La opción 2, con un mensaje enviado a la dirección de correo de la persona, como una segunda prueba.

## Decisión

La opción 2, como `PUT /api/v1/me/password`, para una persona con sesión iniciada (nunca un token de API), con el
token CSRF, como cualquier escritura del panel:

- El cuerpo lleva `currentPassword` y `newPassword`. Una contraseña actual equivocada se responde con `403
  current-password-incorrect`, nunca con `401`, que le diría al panel que la sesión terminó; cuenta como un inicio de
  sesión fallido de la cuenta de usuario y de la dirección (ADR 155), así que, pasados unos pocos, cada intento
  espera, y durante una espera la respuesta es `429` con `Retry-After`, incluso con la contraseña correcta, como la de
  un inicio de sesión.
- La contraseña nueva cumple la política (ADR 157), con los mismos problemas que al crear la cuenta de usuario. Su
  hash se calcula con Argon2id fuera de toda transacción, como al crear la cuenta de usuario.
- En una sola transacción se reemplaza el hash, terminan todas las demás sesiones vivas de la persona, y la bitácora de
  seguridad guarda una fila `password_changed` (ADR 181); una contraseña actual equivocada deja una fila
  `password_change_failed`, y la espera que impuso, si la hubo, como lo hace la falla de un inicio de sesión. La
  sesión desde la que se hizo el cambio sigue, y la respuesta es `204`.
- Las cuentas de usuario de ejemplo de la pila local conservan la contraseña
  que publica la demostración (ADR 160): su cambio se responde con `403
  sample-account`, ya que los datos de la demostración, sus ensayos y las pruebas del panel inician sesión con ella.
- El panel tiene una pantalla para esto, a la que se llega desde el menú de la cuenta de usuario, que pide la
  contraseña nueva dos veces, para que un error al escribirla se detecte antes de que deje a la persona sin poder
  entrar. El panel dice un rechazo de este tipo con sus propias palabras: un `403` se muestra como un permiso que le
  falta al rol solo cuando su problema es de permisos.
- `ledger.identity.password.changes` cuenta los cambios por resultado: realizados, fallidos y limitados.

La opción 3 necesita un canal de correo saliente que el producto no tiene, y una persona que todavía tiene su
contraseña y una sesión ya dio dos pruebas. La opción 1 deja que una sesión que quedó abierta se apodere de la cuenta
de usuario.

## Consecuencias

- Una persona puede reemplazar una contraseña en la que ya no confía, y terminar sus otras sesiones cierra las que
  puedan haberla usado.
- Adivinar una contraseña a través de una sesión robada no es más rápido que a través del formulario de inicio de
  sesión, y deja lo mismo en la bitácora.
- Las cuentas de usuario de ejemplo de la demostración no pueden cambiar su contraseña, por diseño; una cuenta de
  usuario propia sí puede.
- Una contraseña olvidada sigue sin forma de recuperarse (ADR 185).

# 185. Un segundo factor, otros proveedores y la recuperación de la contraseña esperan

[English](../../adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md) <!-- source: sha256 b34031f1e9fffa87 -->

- Estado: aceptada; modificada por [ADR 205](0205-a-person-changes-their-own-password.md) y
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Una persona inicia sesión solo con una dirección y una contraseña (ADR 157). Tres cosas suelen acompañar a una
contraseña: un segundo factor (un código de una aplicación de autenticación, una clave de seguridad física), iniciar
sesión por medio de otro proveedor (el proveedor de identidad de una organización, por OpenID Connect o SAML) y
recuperar una contraseña olvidada con un enlace enviado por correo electrónico.

## Opciones consideradas

1. Construirlos ahora.
2. Dejarlos para después de esta versión, en la hoja de ruta, y hacer que la contraseña y las sesiones sean tan fuertes
   como puedan serlo por sí solas.

## Decisión

La opción 2.

- **La recuperación por correo electrónico** necesita un servicio que envíe los correos, su dominio y su
  entregabilidad, y una dirección confirmada antes; esta versión no envía ningún correo ni confirma ninguna dirección.
  Hasta entonces, a una persona que olvida su contraseña la ayuda quien opera el producto, por fuera de la API.
- **Otro proveedor** necesita un proveedor de identidad en el cual confiar, su configuración por organización y la
  correspondencia de sus personas con miembros y roles; esta versión no corre ninguno, y agregar uno a la pila local
  solo probaría una simulación de él.
- **Un segundo factor** con códigos de una aplicación de autenticación no necesita ningún servicio externo, pero
  trae todo un flujo: la inscripción, los códigos de recuperación, la elevación de la sesión y lo que pasa cuando se
  pierde el dispositivo, que termina otra vez en la recuperación.
- Lo que protege hoy a la contraseña sola: contraseñas largas que no están entre las más comunes, guardadas con hash
  Argon2id (ADR 157); inicios de sesión fallidos que esperan más cada vez, por cuenta de usuario y por dirección
  (ADR 155); sesiones que vencen y terminan en el servidor (ADR 158); y una bitácora de cada inicio de sesión, falla y
  espera, que leen los propietarios y los administradores (ADR 181).

La hoja de ruta del README nombra los tres, con estas razones.

## Consecuencias

- Una contraseña robada basta para iniciar sesión como su persona. La API tampoco tiene cambio de contraseña en esta
  versión: quien opera el producto reemplaza el hash, y la bitácora de seguridad muestra de dónde vino cada inicio de
  sesión. Cambiar la propia contraseña desde el panel entra a la hoja de ruta con los tres.
- Una persona que olvida su contraseña depende de quien opera el producto.
- Agregar un segundo factor después cambia las respuestas del inicio de sesión: es un cambio de la API que hay que
  declarar.

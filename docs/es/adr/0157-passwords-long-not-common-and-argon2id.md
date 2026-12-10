# 157. Contraseñas: largas, ninguna de las más comunes, con hash Argon2id

[English](../../adr/0157-passwords-long-not-common-and-argon2id.md) <!-- source: sha256 17a3fa75daae8935 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Una contraseña tenía de 8 a 72 bytes, lo máximo que lee bcrypt, y se aceptaba cualquiera, incluidas las más comunes.
Las reglas de composición (una mayúscula, un dígito, un símbolo) hacen que las contraseñas sean más difíciles de
recordar sin hacerlas mucho más difíciles de adivinar, y las recomendaciones actuales prefieren la longitud y una lista
de contraseñas conocidas. La primera versión no tiene segundo factor: la contraseña es toda la credencial de una
persona.

## Opciones consideradas

1. Mantener de 8 a 72 bytes y bcrypt.
2. Reglas de composición.
3. Al menos 15 caracteres y como mucho 128, ninguna regla de composición, una lista de las contraseñas más comunes, que
   se rechazan, y un hash que exige mucha memoria.

## Decisión

Opción 3. Una contraseña tiene de 15 a 128 caracteres, de cualquier tipo. Se rechaza cuando es una de las 17.950
contraseñas que más usa la gente, una lista que viene con el producto (`identity/common-passwords.txt`, tomada de
@zxcvbn-ts/language-common, MIT, que la armó a partir de listas publicadas); cuando repite un fragmento corto o común;
o cuando es el correo electrónico de la persona, la primera parte de ese correo, el nombre de la persona o el nombre
del producto, sin distinguir mayúsculas de minúsculas. `GET /api/v1/auth/settings` da los límites, para que el panel
pueda decirlos antes de que se envíe un formulario.

Los hashes nuevos son Argon2id, de Bouncy Castle (licencia MIT), con 19 MiB de memoria, 2 pasadas y 1 carril, los
parámetros más bajos de los que se suelen recomendar. Una instancia calcula como mucho 4 a la vez, para que los
inicios de sesión no puedan tomar más de 76 MiB de un contenedor de 768 MiB. Un hash bcrypt todavía se verifica, y se
reemplaza por uno Argon2id en el siguiente inicio de sesión exitoso de la persona.

## Consecuencias

- Quienes eligieron antes una contraseña corta siguen iniciando sesión con ella; la política se aplica a las
  contraseñas que se elijan de ahora en adelante, y su hash se reemplaza en su siguiente inicio de sesión.
- `password-too-short` y `password-too-common` son tipos de problema nuevos; `password-too-long` dice 128 caracteres
  en lugar de 72 bytes.
- Un inicio de sesión cuesta más o menos tanta memoria y tanto tiempo como costaba uno con bcrypt, y un quinto
  a la vez espera a uno de los cuatro.

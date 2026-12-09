# 155. Los inicios de sesión fallidos esperan más cada vez, por cuenta de usuario y por dirección

[English](../../adr/0155-failed-sign-ins-wait-longer-each-time.md) <!-- source: sha256 29dcdaaeec79049e -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Iniciar sesión no tenía límite: un programa cliente podía probar contraseñas contra una cuenta de usuario, o una
contraseña contra muchas cuentas de usuario, tan rápido como respondiera la API. La API puede correr como varias
instancias detrás de una dirección (la pila de pruebas corre dos), así que un conteo que una instancia lleva sola
no es un límite. Un bloqueo que solo una persona puede levantar le permite a cualquiera que conozca un correo
electrónico dejar a su dueño sin acceso.

## Opciones consideradas

1. Bloquear una cuenta de usuario después de cierto número de fallas, hasta que alguien la desbloquee.
2. Contar las fallas en la memoria de cada instancia.
3. Contar las fallas en PostgreSQL, por cuenta de usuario y por dirección, y hacer que cada falla, pasadas unas pocas
   gratis, espere el doble que la anterior, hasta una espera máxima; nunca bloquear para siempre.
4. Un desafío para personas (un CAPTCHA), que necesita un tercero.

## Decisión

Opción 3. Una cuenta de usuario tiene 5 fallas gratis, y una dirección, 20; cada falla adicional hace esperar al
intento siguiente 30 segundos, luego 1, 2, 4 y 8 minutos, y como mucho 15. Mientras dura una espera, cada intento se
responde con `429
too-many-requests` y los segundos que faltan, incluso con la contraseña correcta, y no cuesta nada más. Un inicio de
sesión exitoso olvida las fallas de la cuenta de usuario; un conteo que nadie tocó durante 24 horas empieza de nuevo,
y el trabajo de fondo que borra las sesiones viejas borra los conteos viejos. Un correo electrónico que nadie registró
se cuenta exactamente igual que uno que alguien registró, así que las respuestas nunca los distinguen. La tabla guarda
resúmenes SHA-256 del correo electrónico normalizado y de la dirección del programa cliente, nunca ninguno de los dos.

La dirección del programa cliente es la que el servidor web del panel le dice a la API en `X-Forwarded-For`, que él
mismo pone. La API le cree a ese encabezado solo cuando viene de los proxies que nombra su parámetro
(`server.tomcat.remoteip.internal-proxies`, desde `LEDGER_TRUSTED_PROXIES`); por defecto no le cree a nadie. La pila
local confía en su propia red privada.

## Consecuencias

- Adivinar una contraseña cuesta horas por cuenta de usuario, y una contraseña probada contra muchas cuentas
  de usuario desde una dirección espera después de 20 fallas.
- Cualquiera puede hacer esperar a una cuenta de usuario hasta 15 minutos fallando a propósito; ninguna falla la
  bloquea por más tiempo.
- Detrás de un proxy que no se nombra como de confianza, todos los programas cliente comparten
  la dirección del proxy y su conteo.
- Las pruebas que fallan a propósito muchas veces desde una dirección corren con los conteos por dirección subidos,
  como lo hace la pila de pruebas; la regla misma se prueba en sus propias pruebas.

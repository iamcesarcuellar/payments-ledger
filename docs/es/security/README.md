# Seguridad

[English](../../security/README.md) <!-- source: sha256 25864d04d9f262d0 -->

Lo que el producto hace por su seguridad y lo que le deja a quien lo opera, para quien lo revisa.

- [Modelo de amenazas](threat-model.md): qué protege el producto, de quién, por qué puertas y, para cada frontera, el
  control y lo que queda sin cubrir.
- [Los controles y sus pruebas](controls.md): los controles, cada uno con dónde vive, su prueba y la decisión que lo
  explica.
- [Los datos de las personas](data.md): qué guarda el producto sobre las personas, dónde, quién lo ve, cuánto tiempo se
  conserva y cómo se atendería una corrección o un borrado.
- [Reportar una vulnerabilidad](../../../SECURITY.es.md).

Nada en estos documentos es una certificación ni una declaración de conformidad con ninguna norma. El producto funciona
contra simuladores con datos sintéticos; lo que debe agregar quien lo opere de verdad se enumera al final del modelo de
amenazas.

## Lo que hay

Cada uno con una prueba que falla cuando se quita, salvo la búsqueda en los registros y en la telemetría, y las
comprobaciones del CI, que son su propia prueba:

- **El inicio de sesión**: esperas cada vez más largas después de los inicios de sesión fallidos; invitaciones;
  contraseñas largas que no están entre las comunes; una contraseña que solo cambia quien da la actual, y ese cambio
  termina sus otras sesiones; sesiones que terminan en el servidor; cookies estrictas y un encabezado CSRF.
- **La API**: solicitudes contadas por sesión, por token y por dirección; cuerpos con límite; errores que no dicen nada
  del interior.
- **El navegador**: una política de seguridad de contenido en el panel y en la API.
- **Webhooks** que nunca apuntan dentro de una red, salvo a los receptores que nombran una pila local o las pruebas.
- **Secretos**: los que el producto vuelve a leer, guardados cifrados con claves que se pueden rotar.
- **La base de datos**: un rol propio para cada servicio, que no es dueño de nada.
- **Los contenedores del producto**: sin privilegios, en sistemas de archivos de solo lectura.
- **Los datos de las personas**: documentos y cuentas bancarias enmascarados en las respuestas de la API, completos solo
  donde el trabajo los necesita (el resumen de retenciones de un comercio, con un permiso propio, el archivo de lote
  para el banco y el código QR de una llave); y los registros, y la telemetría de la pila de pruebas, revisados en busca
  de los secretos, los documentos y las cuentas bancarias que usó una corrida de las pruebas
  ([cuáles](../testing.md#la-pila-completa-de-pruebas)).
- **Una bitácora** de eventos de seguridad, para propietarios y administradores.
- **El CI** se detiene ante una vulnerabilidad conocida de gravedad alta o crítica, una licencia que impone
  obligaciones, un secreto en el historial o una alerta de un escaneo pasivo de la pila.

## Lo que no hay

- Un segundo factor, el inicio de sesión con otro proveedor y la recuperación de la contraseña
  ([ADR 185](../adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md)).
- Seguridad a nivel de fila en la base de datos ([ADR 184](../adr/0184-row-level-security-is-not-in-this-version.md)).
- TLS más allá de la entrada del clúster local, y más allá de una base de datos y un Kafka configurados para ello; la
  custodia de las claves y la vigilancia de los ataques:
  [para que los agregue quien opera el producto](threat-model.md#lo-que-debe-agregar-quien-opere-el-producto-de-verdad). El
  [entorno de la nube](../operations/cloud.md) que describe parte de esto para AWS nunca se aplicó.
- Firmas en imágenes que no sean las de una versión: solo las cuatro imágenes que publica una versión se firman y
  reciben sus atestaciones, con su flujo de publicación sobre el tag de la versión
  ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)).

Las políticas de red del chart se hacen cumplir en el clúster local, cuyo ensayo lo demuestra
([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)).

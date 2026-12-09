# Los datos de las personas

[English](../../security/data.md) <!-- source: sha256 10e49fc3bc7aa50c -->

Qué guarda el producto sobre las personas, en qué tablas, quién lo ve, cuánto tiempo se conserva y cómo se atendería
una solicitud de corregirlo o borrarlo cuando el libro mayor mismo nunca cambia. Describe el producto tal como lo
construye este repositorio, para que quien lo opere parta de ahí; no es un concepto jurídico y no declara conformidad
con ninguna ley ni norma. Cada valor de la demostración, de las pruebas y de los simuladores es sintético.

## Qué se guarda, y dónde

| De quién | Qué | Tablas |
| --- | --- | --- |
| Usuarios | Correo electrónico, nombre para mostrar, hash de la contraseña (Argon2id, o bcrypt hasta su siguiente inicio de sesión; ADR 157) | `identity.users` |
| Personas invitadas | Correo electrónico, que se guarda después de que la invitación se acepta o se cancela | `identity.invitations` |
| Usuarios | Sesiones, como el hash SHA-256 de su token, con sus fechas y horas | `identity.sessions` |
| Quien no logra iniciar sesión o da una contraseña actual equivocada, y quien se registra | Conteos de inicios de sesión fallidos y de intentos de crear una cuenta de usuario, bajo hashes del correo electrónico y del programa cliente, nunca bajo el correo electrónico ni el programa cliente mismos (ADR 155, 156, 205) | `identity.attempts` |
| Usuarios, y quien no logró iniciar sesión o tuvo que esperar para registrarse | Sus inicios de sesión, fallas, esperas, cierres de sesión y cambios de contraseña, y los cambios de acceso y las decisiones sobre ajustes que hicieron o que les conciernen, con la dirección del programa cliente completa (ADR 181, 205) | `identity.security_events` |
| Titulares de billeteras | Nombre, tipo de titular, la referencia que les da la organización, tipo y número del documento de identidad | `accounts.holders` |
| Titulares de billeteras | Su nombre, como nombre de cada una de las cuentas del libro mayor de sus billeteras | `accounts.accounts` |
| Titulares de billeteras | Llaves de pago: un número de celular, un correo electrónico, el documento del titular o una llave alfanumérica hecha con hasta diez letras de su nombre | `payments.wallet_keys` |
| Pagadores | Nombre, cuenta bancaria y banco, tal como los trae el mensaje del riel; la llave a la que pagaron | `payments.incoming_payments` |
| Titulares de cuentas de destino | Nombre, tipo y número de documento, banco, tipo y número de cuenta | `payouts.destinations` |
| Titulares de cuentas de destino | Lo mismo, dentro de cada archivo de lote enviado al banco | `payouts.batches` (`file_content`) |
| Comercios | Por medio de su titular: su documento, en el resumen de retenciones | `accounts.holders` |
| Quienes hacen una escritura | La respuesta enmascarada, durante 24 horas, para repetirla (ADR 24, 180) | `common.idempotency_keys` |
| El directorio simulado del riel | El valor de cada llave, el nombre de su titular y la referencia de su cuenta en el participante | `rail.directory_keys` |
| Las transferencias simuladas del riel | Nombres y cuentas del pagador y del beneficiario, la llave | `rail.transfers` |
| El banco simulado | Los nombres, los documentos y las cuentas bancarias de los titulares de cada lote recibido; los archivos de lote mismos | `bank.transactions`, `bank.files` |

Los datos propios de la organización (su nombre, y la razón social, el NIT y la dirección de su agente de retención) son
de una empresa, no de una persona, y se guardan en `identity.organizations` y `pricing.withholding_agents`. Los textos
libres que escribe una organización (la descripción de un asiento o de una reserva, la nota de un ajuste de
conciliación, la descripción de un webhook, el nombre de un token) llevan lo que escriba su gente; el producto no
escribe a ninguna persona en ellos.

Donde el producto no escribe datos de ninguna persona: los asientos, las líneas, las reservas, los saldos, los sellos y
los movimientos del libro mayor (desde el ADR 180, sus descripciones nombran un pago por el identificador del riel y una
cuenta de destino por su banco); los eventos, en Kafka, en la bandeja de salida y en las entregas de los webhooks, que
llevan identificadores, estados, motivos y montos, nunca el nombre, el documento ni la cuenta bancaria de una persona;
los archivos de liquidación y las diferencias de la conciliación; y los registros (ADR 179).

## Quién lo ve

- **Por la API y el panel**, un miembro o un token ve lo que permite el permiso de cada recurso (los
  [permisos](../api/README.md)), dentro de su propia organización (ADR 8). Los documentos de identidad y las cuentas
  bancarias van enmascarados sin importar quién pregunte, en cada respuesta y en una repetición de ella: el documento de
  un titular, el valor de una llave de pago que es un documento (en las llaves y en los pagos a ellas), la cuenta
  bancaria de un pagador, y el número de una cuenta de destino y el documento de su titular. Una máscara son cuatro
  asteriscos y luego los últimos caracteres, cuatro como mucho y nunca más de la mitad del valor (`****0123`). Solo
  aparecen completos en el resumen de retenciones de un comercio con `personal.data.view` (los propietarios y los
  administradores, y un token al que se le conceda), en el archivo de lote con `payout.batches.close` y en el código QR
  de una llave con `keys.manage` (ADR 180). Los nombres, los números de celular y las llaves de correo electrónico se
  muestran tal como se registraron. Los correos electrónicos de los miembros se ven con `members.view`; la bitácora de
  seguridad, con sus direcciones, la ven los propietarios y los administradores en persona.
- **Los roles de los servicios en la base de datos** leen lo que necesita su código (ADR 176): los roles de la API y
  del worker leen los esquemas del libro mayor; el rol del simulador lee solo los suyos, y ningún rol del libro mayor
  lee los del simulador.
- **La consola del simulador** muestra su directorio, sus transferencias y sus lotes con los documentos y las cuentas
  bancarias enmascarados, y no sirve ninguno de los archivos de lote que recibió su banco.
- **Quien administra la base de datos, o tiene una copia de seguridad**, lee cada valor completo: los datos personales
  no se cifran campo por campo (ADR 175); el cifrado del almacenamiento le corresponde a quien opera el producto.

## Cuánto tiempo se conserva

El producto borra por sí solo únicamente lo que sirve por un momento: una clave de idempotencia y su respuesta
enmascarada después de 24 horas, una sesión una semana después de que venció o se revocó, el conteo de inicios de
sesión fallidos de una cuenta de usuario cuando esa cuenta de usuario vuelve a iniciar sesión, un conteo de inicios de
sesión fallidos o de intentos de crear una cuenta de usuario cuando su espera terminó y su último intento tiene más de
una semana, y los eventos de la bandeja de salida una semana después de publicarse. Todo lo demás se queda mientras la
base de datos lo guarde: el producto no fija un plazo de conservación para los titulares, los pagos, las dispersiones,
las cuentas de destino, los usuarios, las invitaciones ni la bitácora de seguridad. Cuánto tiempo se debe guardar cada
uno, y cuándo se debe borrar, le toca decidirlo a quien opera el producto, según las normas que le aplican.

## Corregir o borrar a una persona

El libro mayor nunca cambia: sus asientos y sus líneas rechazan cualquier actualización o borrado, y los sellos
mostrarían un cambio en un asiento sellado (ADR 21, 106, 109). Por eso el producto no escribe los datos de nadie en el
libro mayor: lo que identifica a una persona vive en filas propias, fuera de él, y el libro mayor se refiere a ellas
solo por identificadores. Corregir o borrar a una persona nunca toca un asiento: los asientos siguen cuadrando y los
sellos siguen pasando la verificación, y lo que una persona escribió en la descripción de un asiento se queda ahí.

- **Corregir.** La API no corrige a ninguna persona en esta versión. El documento de un titular se da una sola vez y
  ningún otro lo reemplaza (ADR 40); una cuenta de destino nunca se edita, una equivocada se desactiva y se crea una
  nueva; el nombre de un miembro es el que registró; y el nombre y la cuenta bancaria de un pagador son lo que dijo el
  mensaje del riel, guardados como evidencia de él. Una corrección es un procedimiento de quien opera el producto, a
  cargo del administrador de la base de datos: el nombre de un titular, y los nombres de las cuentas de sus billeteras,
  son columnas que la base de datos deja cambiar; un documento ya dado solo cambia si se desactiva su trigger.
- **Borrar.** Ningún rol de un servicio puede borrar esas filas, por diseño, y las tablas que guardan sus filas tal
  como se escribieron se lo niegan a todos menos al administrador de la base de datos. Un borrado es un procedimiento de
  quien opera el producto, a cargo del administrador de la base de datos: reemplazar los campos de la persona (nombre,
  documento, cuenta bancaria, llave, correo electrónico) por textos que no nombren a nadie y cumplan las restricciones
  de cada columna, donde la base de datos los deja cambiar, y decidir, con sus propias reglas, si las filas guardadas
  tal como se escribieron (el documento de un titular ya dado, las llaves de pago de una billetera, el pagador de un
  pago, una cuenta de destino, un archivo de lote enviado al banco, la bitácora de seguridad, las tablas del simulador)
  se deben borrar o guardar como evidencia; cambiarlas exige desactivar su trigger durante el cambio. Las copias de
  seguridad guardan los valores hasta que vencen.
- **La base de datos de la pila local**: los asientos registrados antes del ADR 180 conservan los nombres sintéticos de
  pagadores y titulares que llevaban entonces sus descripciones; la demostración no carga a ninguna persona real.

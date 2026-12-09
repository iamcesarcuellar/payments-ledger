# 179. Ningún registro lleva un secreto ni los datos de una persona

[English](../../adr/0179-no-log-carries-a-secret-or-a-persons-data.md) <!-- source: sha256 5dfb64c390378c5b -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Cada servicio escribe líneas JSON con el identificador de la traza (ADR 9); el servidor web del panel escribe
una línea por solicitud; PostgreSQL, Kafka y los trabajos de migración escriben las suyas. Nada comprobaba qué
llevaban esas líneas, y la revisión encontró tres formas en que un valor podía llegar a ellas:

- PostgreSQL dice los valores de una fila que rechaza en el detalle de su error (la clave que ya existe, la fila
  que rechazó una restricción check), y el driver copia ese detalle en el mensaje de su excepción, que una línea de
  error o una traza pueden llevar.
- PostgreSQL escribe por defecto ese detalle y la sentencia que falló en su propio registro.
- nginx escribe la línea completa de una solicitud fallida, con su cadena de consulta, en su registro de
  errores, y la consola del riel simulado en el panel resuelve una llave por su tipo y su valor en la cadena de
  consulta: un documento es uno de esos valores.

## Opciones consideradas

1. Un filtro en cada logger que reescriba lo que parezca un documento, una cuenta o un token.
2. Impedir, donde nacen, que los valores lleguen a los registros, y revisar los registros de toda la pila,
   después de sus pruebas de extremo a extremo, en busca de los valores mismos que usó la corrida.
3. Las dos.

## Decisión

La opción 2. Un filtro adivina por formas: un número de diez dígitos es por igual una cuenta, un documento y un
monto, y una forma nueva pasa sin que nadie la vea. Los lugares de donde puede salir un valor son pocos y
conocidos; una comprobación que busca los valores mismos encuentra lo que una conjetura pasaría por alto.

- **Los servicios.** A cada pool de conexiones se le dice que no copie el detalle de la base de datos en los
  mensajes del driver (`logServerErrorDetail=false`, que fija un bean de la configuración de telemetría que
  carga cada servicio), y lo mismo a cada conexión de los trabajos de migración. El mensaje conserva el nombre de
  la restricción; el detalle se queda en los campos propios del error, que ningún código del producto registra
  ni responde. Los problemas de las respuestas no dicen nada del interior (ADR 163).
- **Las bases de datos.** Las tres de `compose.yaml` registran sus errores sin detalle, sugerencia, consulta ni
  contexto (`log_error_verbosity=terse`) y sin la sentencia que falló (`log_min_error_statement=panic`).
- **El servidor web.** Su registro de accesos guarda la ruta sin su cadena de consulta, y ninguna cookie ni
  ningún cuerpo, como antes. La ruta de la API del simulador registra solo los errores críticos.
- **La comprobación.** `deploy/test/logs.sh` corre en `make test-stack` y `make test-web` después de sus
  pruebas de extremo a extremo, antes de que se quite la pila de pruebas, sobre los registros de cada uno de sus
  servicios. Busca, como palabras completas, los secretos de la propia pila tal como los recibieron sus
  contenedores (las contraseñas de las bases de datos, las claves que cifran los secretos, el secreto de firma
  del riel, el token de operaciones del worker), cada documento, cada llave de tipo documento, cada cuenta de
  pagador y cada cuenta de destino de la base de datos de la pila, y los tokens, las contraseñas, las cookies de
  sesión y de CSRF y los secretos que se muestran una sola vez que las pruebas anotaron mientras corrían. Nombra
  el registro y la línea donde encuentra uno, nunca el valor, y hace fallar la corrida. Los valores que anotan
  las pruebas se borran con la pila.
- **Las pruebas.** `DatabaseErrorDetailTest` provoca un rechazo con un documento en su detalle, por el pool de
  los servicios y por la conexión de un trabajo de migración; `ContainersTest` lee los parámetros de las bases
  de datos en `compose.yaml`; y mientras el simulador no está, las pruebas de la pila le piden al servidor web
  resolver una llave de tipo documento, para que la comprobación de los registros falle si el servidor web
  escribió la línea de la solicitud.

## Consecuencias

- Una fila rechazada se diagnostica por la restricción que nombra el mensaje, y por los campos del error en el
  código: los valores no están en los registros.
- La comprobación busca los valores que usó una corrida y que tienen ocho caracteres o más y no son una palabra
  común (una palabra común se encontraría en cualquier texto): la contraseña de ejemplo de la pila local es una
  de esas palabras, y no se busca.
- Los registros todavía llevan identificadores de filas (organizaciones, billeteras, pagos, asientos) y las
  rutas de las solicitudes. Dónde se guardan los registros, por cuánto tiempo y quién los lee le toca decidirlo a
  quien opera el producto (`docs/security/threat-model.md`).

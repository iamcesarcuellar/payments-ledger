# Modelo de amenazas

[English](../../security/threat-model.md) <!-- source: sha256 f4e7710ba4dd51ba -->

Qué protege el producto, de quién y por qué puertas, y, en cada frontera, las amenazas, el control que responde
a cada una y lo que queda sin cubrir: para quien revisa la seguridad del producto. Describe el producto tal como
este repositorio lo construye y lo corre: tres servicios Java, el panel, PostgreSQL y Kafka en una red de compose,
con el riel y el banco simulados. No es una certificación, y no declara conformidad con ninguna norma. Un control
que enlaza a [Los controles y sus pruebas](controls.md) aparece allí con la prueba que falla cuando se quita el
control y la decisión que lo explica.

## Lo que se protege

| Bien protegido | Por qué importa | Dónde está |
| --- | --- | --- |
| Dinero | Los saldos y sus movimientos son el producto: un peso creado, perdido o movido dos veces es el peor resultado. | Esquemas `accounts` y `ledger`: cuentas, saldos, asientos y sus líneas; reservas. |
| Integridad del libro mayor | Los asientos son evidencia: no deben cambiar una vez escritos, y un cambio debe poder detectarse. | Tablas de solo inserción y sus triggers; sellos con huellas encadenadas. |
| Credenciales | Quien tiene una actúa como su dueño. | Hashes de las contraseñas, de las sesiones y de los tokens (identity); los secretos de firma de los webhooks y la clave de cada organización con el riel, cifrados por la aplicación; las contraseñas de los roles de la base de datos, las claves que cifran y el token de operaciones del worker, en la configuración de los servicios. |
| Datos personales | Nombres, documentos de identidad, cuentas bancarias, números de celular y correos electrónicos de titulares, pagadores y miembros; las direcciones desde las que las personas inician sesión. | Esquemas `identity`, `accounts`, `payments`, `payouts` y `common`, archivos de los lotes, los esquemas del simulador ([data.md](data.md) lista cada tabla). |
| Disponibilidad | Un libro mayor que no puede escribir detiene todos los pagos. | Cada servicio, la base de datos y el bróker. |

## Quién puede atacar

| Actor | Con qué empieza | Qué quiere |
| --- | --- | --- |
| Alguien de afuera | Acceso de red al panel o a la API, sin cuenta de usuario. | Adivinar o robar una credencial, saber quién está registrado, agotar un servicio. |
| Miembro con pocos permisos | Una sesión con el rol de observador o de operador en una organización. | Hacer lo que el rol no permite, ver lo que no debe. |
| Token de API robado | El secreto de un token, copiado de la configuración o de los registros de un programa cliente. | Actuar como el token mientras funcione, más allá de sus alcances si puede. |
| Otra organización | Una cuenta de usuario legítima en otra organización. | Leer o cambiar datos de una organización a la que no pertenece. |
| Cliente del producto con una dirección de webhook hostil | Un miembro con permiso para administrar webhooks, en su propia organización. | Hacer que el producto llame a direcciones internas, conocer la red interna o mantener ocupado al worker. |
| Impostor del riel o del banco | Acceso de red a los endpoints a los que llama el riel, o a las respuestas del banco a las llamadas del libro mayor. | Acreditar dinero que nunca llegó, repetir o alterar un mensaje, hacer caer el parser. |
| Punto de apoyo dentro de la red | Un contenedor o un servicio comprometido en la red de compose. | Llegar a la base de datos, al bróker o a los endpoints de gestión con lo que tiene ese contenedor. |
| Cadena de suministro | Una dependencia, una imagen o un paso de CI comprometidos. | Ejecutar código en la compilación o en las imágenes. |

## Puntos de entrada

| Entrada | Quién la usa | Autenticación |
| --- | --- | --- |
| Panel (`web`, nginx) | Personas, en un navegador | Cookie de sesión que pone la API; token CSRF en las escrituras |
| API `/api/v1` | El panel y otros sistemas | Cookie de sesión, o token de API de portador con alcances |
| Endpoints del riel `/rail/v1` y las respuestas del banco | El riel y el banco simulados | Firma HMAC de cada mensaje con la clave propia del participante, dentro de una ventana de tiempo |
| Webhooks salientes | El worker llama a direcciones de los clientes del producto | Cada entrega, firmada con el secreto del destino |
| Kafka | El publicador de la API escribe; el worker lee, y escribe sus tópicos de reintentos y de fallidos | Ninguna en la pila local (solo la red) |
| PostgreSQL | Los tres servicios Java y los dos trabajos de migración | Cada servicio, con la contraseña de un rol propio; los trabajos, con la del administrador |
| Endpoints de gestión (`/actuator`) | Las comprobaciones de salud y quienes operan el producto | La salud es pública; las operaciones del worker piden su token de operaciones |
| API del simulador | Las pantallas del simulador en el panel, el cargador de la demostración | Ninguna: una herramienta local |
| CI y dependencias | Los pull requests, Dependabot, la compilación | Los permisos de GitHub; acciones e imágenes fijadas |

## Fronteras

Cada frontera lista sus amenazas, el control que responde a cada una y lo que no se cubre.

### Del navegador al panel y a la API

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Adivinar contraseñas en línea | [Los inicios de sesión fallidos, entre ellos una contraseña actual equivocada dada para cambiarla, hacen esperar más cada vez, por cuenta de usuario y por dirección; nunca un bloqueo definitivo](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | Los intentos repartidos entre muchas direcciones solo esperan por cuenta de usuario; cualquiera puede hacer esperar a una cuenta de usuario hasta 15 minutos fallando a propósito; no hay segundo factor (hoja de ruta) |
| Una contraseña filtrada, o una sesión que quedó abierta | [Una persona cambia su propia contraseña solo si da la actual, y todas sus otras sesiones terminan](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones); [la bitácora guarda cada cambio y cada falla](controls.md#la-bitácora-de-seguridad) | Una contraseña olvidada no tiene forma de recuperarse (hoja de ruta) |
| Saber quién está registrado | [Iniciar sesión e invitar responden igual para cualquier correo electrónico; registrarse se cuenta por dirección](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | Registrarse dice si un correo electrónico ya está tomado, porque ningún mensaje de correo lo confirma (hoja de ruta) |
| Contraseñas débiles | [Contraseñas largas, ninguna de las más comunes, con hash Argon2id](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | Se acepta una contraseña filtrada en otra parte, pero que no está entre las más comunes |
| Robo o fijación de la sesión | Un token aleatorio, [guardado solo como su SHA-256](controls.md#los-secretos-en-reposo), y una sesión nueva en cada inicio de sesión; [sesiones que terminan en sus límites y al cerrar sesión, en el servidor; el rol y la membresía, leídos en cada solicitud; cookies estrictas, Secure y con prefijo una vez que TLS está activo](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | La pila local usa HTTP plano, así que sus cookies no son Secure ni tienen prefijo; una persona no puede listar sus sesiones ni terminarlas una por una |
| Falsificación de solicitudes entre sitios | [Un token CSRF de doble envío, leído solo de su encabezado; cookies SameSite=Strict](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | Un script que corre en el propio origen del panel puede hacer todo lo que puede la persona: lo que mantiene afuera a un script así es la política de seguridad de contenido |
| Inyección de scripts en el panel | React escapa el texto; [ningún HTML, código ni dirección armados con datos llega a la página, y las reglas de lint del panel lo mantienen así; una política de seguridad de contenido sin código en línea y sin nada de otro origen](controls.md#el-panel) | Las reglas leen el código del panel, no el de sus librerías |
| Incrustación en marcos, adivinación del tipo de contenido y filtraciones por el referrer | Encabezados de seguridad desde [el servidor del panel](controls.md#el-panel) y desde [la API](controls.md#el-perímetro-de-la-api) | La seguridad de transporte estricta necesita TLS, que agrega quien opere el producto de verdad |
| Secretos o cuentas de usuario de ejemplo que quedan en un despliegue | [Fuera de la pila local, los servicios se niegan a arrancar con ellos](controls.md#las-personas-el-inicio-de-sesión-y-las-sesiones) | Un secreto débil propio de quien opera el producto no se juzga, salvo el token de operaciones del worker, que se rechaza si tiene menos de 16 caracteres |
| Documentos y cuentas bancarias de las personas, vistos por quien usa el panel o la API | [Enmascarados en cada respuesta y en cada repetición, sin importar quién pregunte, y completos solo donde el trabajo los necesita; enmascarados en la consola del simulador; ninguna persona escrita en los asientos del libro mayor](controls.md#los-datos-de-las-personas) | Los nombres, los números de celular y las llaves de correo electrónico se muestran tal como se registraron; quien lee la base de datos o una copia de seguridad lee cada valor completo (ADR 175) |
| Negar un cambio de acceso o una decisión sobre un ajuste | [Una bitácora de seguridad del acceso y de las decisiones, con quién, cuándo y desde qué dirección, en filas que el rol de ningún servicio puede cambiar, y que leen los propietarios y los administradores](controls.md#la-bitácora-de-seguridad) | El administrador de la base de datos todavía puede cambiarla; no se copia en ningún otro lugar, y nada alerta sobre ella |

### Los programas cliente y el perímetro de la API

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Un token usado más allá de sus alcances o de su creador | [Los alcances, verificados en cada operación, y el rol del creador, en cada solicitud](controls.md#las-organizaciones-y-los-tokens-de-api); un vencimiento | — |
| Agotar la API con solicitudes | [Conteos por sesión, por token de API y por dirección, respondidos con `429`](controls.md#el-perímetro-de-la-api) | Cada instancia cuenta sola, así que n instancias permiten hasta n veces la tasa; detener una avalancha desde muchas direcciones le toca a la red que está delante |
| Cuerpos demasiado grandes o muy anidados | [Un tope para el cuerpo, y una longitud declarada mayor, rechazada antes de leer el cuerpo; límites de forma en el JSON y un máximo para cada lista; solo los tipos de contenido y los métodos declarados](controls.md#el-perímetro-de-la-api) | — |
| Errores que revelan detalles internos | Problemas RFC 9457 con frases fijas; [errores inesperados respondidos de forma genérica, y una salud que solo dice si el servicio está arriba o caído](controls.md#el-perímetro-de-la-api) | — |
| El tiempo que toman las comparaciones de secretos | [Firmas, resúmenes y secretos comparados en tiempo constante, y una regla de arquitectura que lo mantiene así](controls.md#el-perímetro-de-la-api) | Un secreto comparado como texto se le escaparía a la regla |
| Inyectar SQL | [Cada texto SQL armado con piezas del propio código, y cada valor, un parámetro](controls.md#lo-que-el-producto-lee-y-sirve) | — |
| Un reporte que se ejecuta al abrirlo en una hoja de cálculo | [Un texto que empieza como una fórmula, escrito con un apóstrofo delante; los montos, conservados como números](controls.md#lo-que-el-producto-lee-y-sirve) | — |
| Una descarga que decide su propio lugar o su tipo | [Cada archivo, con el nombre y el tipo que le pone el servicio, como un adjunto que las cachés no guardan, y su nombre recortado otra vez por el panel](controls.md#lo-que-el-producto-lee-y-sirve) | — |

### Organización contra organización

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Leer o cambiar los datos de otra organización | [Cada consulta lleva la organización activa; la membresía se verifica en cada solicitud](controls.md#las-organizaciones-y-los-tokens-de-api) | No hay una segunda barrera en la base de datos (seguridad a nivel de fila) |

### El riel y el banco contra el libro mayor

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Mensajes falsificados o repetidos | Una firma HMAC con la clave propia del participante sobre el método, la ruta, la marca de tiempo y el cuerpo, dentro de una ventana de tiempo; [un participante que el libro mayor no conoce, rechazado, y un efecto por cada mensaje](controls.md#los-webhooks-y-las-llamadas-del-riel); [la clave de cada organización, solo suya, hecha por el libro mayor y entregada al riel solo en la inscripción, y una inscripción de la misma referencia con otra clave, rechazada](controls.md#los-secretos-en-reposo) | La inscripción, que lleva la clave, es una llamada a la propia API del simulador, sin autenticación ni TLS en la pila local |
| XML hostil | [XML leído sin tipo de documento, entidades externas, expansión de entidades ni XInclude, dentro de límites de profundidad y de longitud](controls.md#lo-que-el-producto-lee-y-sirve) | — |
| Respuestas grandes | [Las respuestas del riel y del banco, leídas hasta un límite, y no más allá](controls.md#lo-que-el-producto-lee-y-sirve) | — |
| El simulador inducido a llamar dentro de la red | [Solo entrega a los hosts que nombra su configuración, verificados cuando un participante se inscribe y en cada entrega](controls.md#los-webhooks-y-las-llamadas-del-riel) | Su API no tiene autenticación: una herramienta local, publicada solo en 127.0.0.1 |

### Las llamadas del libro mayor a los destinos del webhook

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Llamadas a direcciones internas (falsificación de solicitudes) | [Solo http y https, sin información de usuario; un host que resuelve solo a direcciones públicas, verificado cuando se crea el destino y en cada intento; receptores internos, nombrados solo en una pila local o en las pruebas](controls.md#los-webhooks-y-las-llamadas-del-riel) | Los servicios propios de quien opera el producto, en direcciones públicas, no se distinguen: eso lo hace una política de salida de la red (infraestructura) |
| Mantener ocupado al worker | [Cada intento, incluida la resolución de su nombre, se ciñe a su tiempo y al máximo de la respuesta que lee; no se sigue ninguna redirección](controls.md#los-webhooks-y-las-llamadas-del-riel) | — |
| Sondear la red a través de los errores | [Un intento sin respuesta muestra `unreachable`, sin estado, duración ni motivo](controls.md#los-webhooks-y-las-llamadas-del-riel); el motivo queda en el registro del worker | Todavía se ve si una dirección pública responde HTTP, como debe mostrarlo el estado de una entrega |
| Entregas falsificadas | [Cada entrega firmada, y verificada con un margen de 5 minutos por el ejemplo de la guía](controls.md#los-webhooks-y-las-llamadas-del-riel) | — |

### Servicios, Kafka y PostgreSQL

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Cambiar el pasado del libro mayor | [Tablas de solo inserción que rechazan UPDATE, DELETE y TRUNCATE con un trigger, y sellos que detectan un cambio](controls.md#el-pasado-del-libro-mayor), cuya verificación también corre una invariante; [un rol propio para cada servicio, que no es dueño de nada y no puede apagar un trigger, cambiar ni borrar lo que guardan los triggers, truncar ni volverse otro rol](controls.md#los-roles-de-la-base-de-datos), aun con SQL que se le cuele | Los trabajos de migración se conectan como el administrador, que puede hacer cualquier cosa: quien tiene su contraseña tiene el pasado |
| Un servicio que llega a los datos de otro | Fronteras entre módulos en el código, que mantiene `ArchitectureTest`; [el rol del simulador no llega a nada de los esquemas del libro mayor, ni los roles del libro mayor a nada de los del simulador](controls.md#los-roles-de-la-base-de-datos) | El rol de la API y el del worker llegan a cada módulo del libro mayor que usa su código: dentro de un servicio, las fronteras entre módulos son las del código |
| Leer secretos de la base de datos o de una copia de seguridad | [Los secretos que el producto vuelve a leer, cifrados con una clave de la configuración, atados a su fila y rechazados sin cifrar por la base de datos; contraseñas, tokens y sesiones guardados como hashes](controls.md#los-secretos-en-reposo) | Quien lee la configuración de un servicio lee su clave; los datos personales no se cifran campo por campo ([ADR 175](../adr/0175-personal-data-is-not-encrypted-field-by-field.md)) |
| Espiar o inyectar eventos | [El bróker no se publica fuera de la red de compose](controls.md#los-contenedores) | Sin TLS entre los servicios y Kafka o PostgreSQL, y sin autenticación con Kafka, en la pila local |
| Secretos o datos personales en los registros | Registros estructurados sin cuerpos ni cookies; [el detalle de la base de datos, fuera de cada excepción y de los registros de las bases de datos; ninguna cadena de consulta en el registro de acceso del servidor web; el registro de cada servicio, revisado después de las pruebas de extremo a extremo en busca de los valores que usó la corrida](controls.md#los-registros) | Un valor que ninguna prueba usó, o uno de menos de ocho caracteres o una palabra común, no se busca; dónde guarda sus registros un despliegue real, por cuánto tiempo y quién los lee le corresponde a quien opera el producto |

### Contenedores y host

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Escapar de un contenedor o abusar de él | [Cada servicio del producto corre como un usuario con nombre y sin privilegios, en un sistema de archivos de solo lectura, sin capacidades, sin ganar privilegios y con 512 procesos como máximo; sin política de reinicio, sin contenedores privilegiados, sin el socket de Docker](controls.md#los-contenedores) | La herramienta de observabilidad conserva los valores por defecto de su imagen; los contenedores usan el filtro de llamadas al sistema que Docker trae por defecto, no uno propio |
| Llegar a los servicios de datos desde el host | Solo se publican el panel, la API, el simulador y Grafana, [en 127.0.0.1, y ningún servicio que guarda datos publica un puerto](controls.md#los-contenedores) | — |
| Operaciones de gestión | [Las operaciones del worker piden su token de operaciones, comparado en tiempo constante; solo su salud no pide nada](controls.md#las-operaciones-del-worker) | Quien tiene la configuración del worker tiene el token; viaja sin TLS dentro de la red |

### CI y dependencias

| Amenaza | Control | Sin cubrir |
| --- | --- | --- |
| Acción o imagen comprometida | [Las bases de las imágenes que se construyen aquí, fijadas por digest, como las nombra compose.yaml](controls.md#las-dependencias-las-imágenes-y-la-pila-en-ejecución) | Acciones fijadas por commit, las demás imágenes fijadas por tag y flujos del CI sin permiso de escritura por defecto, sin una prueba; solo se firman las imágenes de una versión ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)) |
| Dependencia vulnerable | [Una vulnerabilidad conocida de gravedad alta o crítica hace fallar la auditoría; una excepción dice por qué y hasta cuándo](controls.md#las-dependencias-las-imágenes-y-la-pila-en-ejecución) | Las gravedades media y baja no la hacen fallar: GitHub las lista como alertas de Dependabot |
| Secreto filtrado | [Escaneo de secretos en todo el historial](controls.md#las-dependencias-las-imágenes-y-la-pila-en-ejecución) | — |
| Una debilidad que solo muestra la pila en ejecución (un encabezado que se perdió, una cookie sin sus atributos, un servidor que dice su versión, una librería vulnerable en el código del panel) | [Un escaneo pasivo de la pila de pruebas después de las pruebas del navegador, que falla con cualquier alerta que quede](controls.md#las-dependencias-las-imágenes-y-la-pila-en-ejecución) | No inicia sesión ni envía ningún ataque; lee solo la pila de pruebas, no un despliegue |

## Lo que debe agregar quien opere el producto de verdad

Este repositorio corre en un portátil. Quien lo corra de verdad debe agregar, al menos: TLS en cada conexión
(navegador, API, base de datos, bróker), con certificados que administre; la custodia de las claves y los secretos
en un servicio propio, fuera de los archivos de entorno, y su rotación, incluidas las claves que cifran los
secretos; políticas de red entre los servicios, que haga cumplir su clúster (las del chart se hacen cumplir en el
clúster local, [ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)); monitoreo y alertas sobre
los eventos de seguridad que registra el producto, y una vigilancia de los ataques; copias de seguridad y su
cifrado en reposo; y una revisión de este modelo frente a su propio despliegue. Solo se firman las imágenes que
publica una versión; las que se construyen desde cualquier otro commit, no
([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)).

El [entorno de la nube](../operations/cloud.md) describe parte de esto como código para AWS: TLS desde el navegador
hasta los nodos, hasta la base de datos y hasta Kafka; los secretos y las claves, en los servicios de AWS para
ellos; y las copias de la base de datos, cifradas. Nunca se ha aplicado. Deja por fuera la vigilancia de los
ataques, un firewall web y TLS entre los pods, y lo que le pertenece a la cuenta de AWS
([ADR 255](../adr/0255-what-belongs-to-the-account.md)).

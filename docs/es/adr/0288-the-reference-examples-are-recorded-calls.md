# 288. Los ejemplos de la referencia son llamadas grabadas

[English](../../adr/0288-the-reference-examples-are-recorded-calls.md) <!-- source: sha256 f4d73487899524b6 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

Una referencia muestra cada operación con un ejemplo: la llamada, como se puede copiar, y lo que responde la API. Un
ejemplo escrito a mano dice lo que creía quien lo escribió, y se separa de la API la primera vez que cambia un campo. Los
ejemplos tienen que salir de llamadas que ocurrieron, contra la API como está, con los datos de demostración; y se
guardan en el repositorio, así que dos grabaciones tienen que dar los mismos archivos, o cada grabación los reescribiría
todos. En ellos no puede aparecer ningún secreto de un sistema real.

## Opciones consideradas

1. Ejemplos escritos a mano en las anotaciones (`@ExampleObject`), junto a las descripciones.
2. Ejemplos tomados de las pruebas de extremo a extremo, como efecto de sus corridas.
3. Una orden que graba una llamada de cada operación contra la pila de pruebas con los datos de demostración, en un orden
   fijo, y escribe lo que vio con lo que cambia de una corrida a otra vuelto fijo; y una comprobación de que cada ejemplo
   guardado sigue cumpliendo su esquema.

## Decisión

La opción 3. `make examples` construye las imágenes, levanta la pila de pruebas, carga los datos de demostración y corre
un grabador en el contenedor de la demostración (Node sin paquetes). El grabador llama a la API como la llama el panel, a
través del servidor web del panel con la sesión de una persona y su token CSRF, y con un token de API donde una operación
lo acepta; crea lo que necesita (una organización propia, un token con todos los alcances que puede otorgar, un miembro
para invitar, una billetera, una reserva, una dispersión y su lote, una propuesta), para que cada operación se llame
sobre algo que existe. El sellado del worker y la evaluación de las invariantes corren una vez por hora mientras graba,
para que sea el grabador quien sella y evalúa. Escribe un archivo por cada grupo de la API, en `docs/api/examples`: de
cada operación (`METHOD path`), su solicitud (método, ruta, credencial, `Organization-Id`, encabezados y cuerpo) y su
respuesta (estado, tipo y cuerpo).

La salud del sistema es una foto de un sistema vivo: sus eventos se reparten entre las particiones de cada tema por los
identificadores de sus cuentas, que la API sortea. Por eso su ejemplo se graba primero, en la pila antes de los datos de
ejemplo, cuando todavía no se ha publicado ningún evento, con la sesión del propietario de una organización registrada
para eso, una vez que el worker ha medido cada consumidor y cada trabajo.

Antes de escribir, los vuelve fijos: cada identificador que creó la corrida pasa a ser `019ae000-0000-7000-8000-` con su
número de aparición (los identificadores fijos de la demostración se quedan), y lo mismo el identificador hexadecimal de
un mensaje o de una traza y el cursor de una página, cada uno con uno de mentira numerado. Cada instante pasa al 2 de
diciembre de 2026. Un instante de la grabación pasa a ser el instante de la llamada en la que cae, diez minutos después
del comienzo de la hora más cinco segundos por cada llamada anterior, para que lo que el sistema hace en segundo plano
mientras el grabador lo espera caiga siempre en la misma llamada. Un instante de la carga de los datos de ejemplo pasa a
cinco minutos después del comienzo de la hora; uno anterior a los datos de ejemplo, a su puesto entre esos; una
medianoche o una hora en punto conservan su distancia a la de la grabación; y un vencimiento o el fin de un periodo
conservan su distancia al instante desde el que se cuentan. Un instante que dice cuándo midió algo el worker por última
vez pasa al último segundo de la hora, los instantes propios de una entrega de webhook pasan a los de su evento, y una
antigüedad se vuelve a contar desde los instantes que une. Una duración medida en segundo plano (cuánto tarde se cerró
una diferencia, cuánto tardó el intento de una entrega) pasa a una fija, y un código de comercio, que el libro mayor
sortea, a uno fijo también. Cada secreto pasa a uno que dice que no es real (`plt_EXAMPLE-not-a-real-token-1`), y cada
hash, a un patrón fijo. Antes de los reportes y de las entregas, el grabador espera a que el worker mida a cada
consumidor al día, para que lo que muestran no dependa de lo rápido que viajaron los eventos. Además de las operaciones,
graba los errores que más ve quien integra: un campo que no es válido, un permiso que falta, la misma clave con otro
cuerpo y fondos que no alcanzan. Una operación que no llama, o que llama solo para mostrar su error más común, lleva su
razón en el archivo: las dos operaciones del riel piden una firma que solo tiene el riel.

`make lint` falla cuando la solicitud o la respuesta de un ejemplo no cumplen su esquema en el documento, cuando un error
no es un problema del catálogo con su estado, y cuando una operación no tiene un ejemplo de una llamada que funcionó ni
una razón. Grabar no es trabajo del CI: necesita la pila, y el CI comprueba los archivos guardados.

## Consecuencias

- Un ejemplo muestra lo que respondió la API: la referencia muestra su estado, que el documento todavía no dice para
  cada operación.
- Un cambio de un esquema que los ejemplos guardados ya no cumplen hace fallar `make lint` hasta que `make examples` los
  vuelve a grabar; un cambio de lo que responde la API sin un cambio de su esquema solo se ve cuando se vuelven a grabar.
- Grabar toma minutos y necesita la pila de desarrollo abajo: corre cuando cambia la API, no en cada cambio.
- Dos grabaciones escriben los mismos archivos; las respuestas tal como llegaron se guardan en `target/examples-raw`,
  para ver de dónde viene una diferencia entre dos grabaciones.
- El ejemplo de la salud muestra un sistema quieto, con cada desplazamiento en cero; el tablero y las invariantes
  muestran los de la demostración.
- Los ejemplos llevan datos sintéticos, ambientados en Medellín, de la demostración.

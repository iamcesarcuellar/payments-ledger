# 209. Los objetivos, sus metas y sus ventanas

[English](../../adr/0209-objectives-their-targets-and-their-windows.md) <!-- source: sha256 2a03fe0e1411a42e -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

Los servicios emiten muchas señales (ADR 207), y ninguna dice si el producto hace lo que sus usuarios necesitan: que
una operación que mueve dinero funcione y sea rápida, que cada hecho llegue a tiempo a los lectores de sus eventos
y que el trabajo que nadie pide siga corriendo. Sin una meta escrita, una alerta solo puede dispararse por una causa
en la que alguien pensó de antemano, y nadie puede decir cuánto de una hora mala puede permitirse el producto.

El producto no ha tenido tráfico real, así que una meta no puede salir de lo que logró. Tiene que salir de lo que
necesitan sus usuarios y de lo que permite su diseño.

## Opciones consideradas

1. Un objetivo de disponibilidad y de latencia para cada ruta de la API.
2. Pocos objetivos, dichos desde el lado de quien usa el producto, cada uno con un indicador calculado a partir de
   señales que existen, una meta, una ventana y un presupuesto de errores.
3. Ningún objetivo escrito: solo alertas por causas.

Sobre la ventana: siete días (una semana tranquila esconde una mala), un mes calendario (su duración varía) o 28 días
móviles.

## Decisión

La opción 2, con una ventana móvil de 28 días: cuatro semanas completas, con cada día de la semana contado el mismo
número de veces. Cinco objetivos, escritos como reglas de grabación en `deploy/observability/rules/objectives.yaml` y
en palabras en `docs/operations/objectives.md`; `ObservabilityAsCodeTest` falla cuando los dos no coinciden.

| Objetivo | Indicador: buenos / juzgados | Meta | Presupuesto de errores en 28 días |
|---|---|---|---|
| `money-availability` | solicitudes a las operaciones que mueven dinero respondidas sin un 5xx / esas solicitudes, sin los 4xx | 99,9 % | 0,1 %: todas fallando durante 40 min 19 s |
| `money-latency` | de las respondidas con 2xx, las que tardaron 0,5 s o menos en el servidor | 99 % | 1 %: 6 h 43 min |
| `event-delivery` | eventos que un consumidor aplicó a más tardar 30 s después de que se registraron / eventos aplicados, fuera de una reconstrucción | 99 % | 1 % |
| `event-backlog` | momentos, cada 15 s, en que ni la bandeja de salida ni ningún consumidor pide atención ni está mal / momentos medidos | 99,5 % | 0,5 %: 3 h 21 min 36 s |
| `background-work` | momentos en que ningún trabajo de fondo está mal y ninguna invariante deja de cumplirse / momentos medidos | 99 % | 1 %: 6 h 43 min |

Por qué estos:

- **Las operaciones que mueven dinero** son las once rutas POST que nombra `MoneyOperations` (registrar, reversar,
  reservar, capturar y liberar, reembolsar y devolver, dispersar y cancelar, y los dos mensajes del riel). Las lecturas
  no se juzgan: no mueven dinero, y una lectura lenta se ve en el tablero del camino del dinero. Los errores propios de
  quien llama (4xx) tampoco se juzgan: un programa cliente que envía un monto equivocado no gasta el presupuesto. Una
  solicitud a una de estas rutas que termina antes de que se elija su controlador, por ejemplo rechazada en la puerta
  por una autenticación que no puede llegar a la base de datos, conserva la ruta a la que se envió: su error del
  servidor cuenta como la operación fallida que vio quien llamó. El ensayo de las alertas encontró ese hueco, con la
  base de datos en pausa: cada operación falló en la puerta, bajo la ruta `UNKNOWN`, y el objetivo no gastó nada.
- **99,9 %** para responder sin un error del servidor: una operación fallida es un pago que no ocurrió. Una meta más
  alta afirmaría más de lo que pueden prometer una sola base de datos y un solo Kafka, sin respaldo; una más baja
  dejaría que el camino del dinero fallara durante horas al mes sin que nadie lo notara.
- **Medio segundo en el servidor, el 99 % de las veces**: una operación que mueve dinero consiste en unas pocas
  sentencias cortas en un orden fijo de los bloqueos (ADR 58 y 66), y las cuentas de alta concurrencia no llevan una
  restricción de saldo que las haga esperar (ADR 22); medio segundo deja espacio para el lado del riel y un momento
  lento de la base de datos. Sus buckets (`MoneyOperations.BUCKETS`) tienen un límite en 0,5 s, así que el indicador
  es exacto, no interpolado.
- **30 segundos para que un evento tenga efecto**: el publicador sondea sin parar (ADR 70) y el propio umbral de
  atención de la bandeja de salida es de 30 segundos (la salud del sistema, ADR 116); una línea de un extracto, un
  webhook o un movimiento de la conciliación que llegue después de eso llega tarde para quien lo espera. Cada
  consumidor mide la demora desde que se registró el evento hasta su efecto (`ledger.events.delivery.delay`), con la
  espera del publicador, Kafka y cada reintento incluidos; una reconstrucción queda por fuera, porque aplica otra vez
  eventos viejos a propósito.
- **Ir al día y el trabajo que corre por sí solo** se juzgan por tiempo, a partir de la salud del sistema tal como la
  calcula el panel (ADR 218): el 99,5 % del tiempo para la bandeja de salida y los consumidores, de los que depende
  cada escritura, y el 99 % para los trabajos de fondo, cuyos umbrales ya permiten minutos. Un momento que nadie midió
  (con la API caída, o con el propio contenedor de observabilidad caído) no lo juzgan estos dos; las alertas por causa
  y los tableros de cada servicio dicen que un servicio ya no está.

Los objetivos son metas: nada en el repositorio dice que se cumplieron, y ninguna cifra de ellos es una disponibilidad
o una latencia medida.

## Consecuencias

- La proporción de errores de cada objetivo se graba en ventanas de 5 minutos, 30 minutos, 1 hora y 6 horas, para las
  alertas (ADR 212), y en sus 28 días, con la parte del presupuesto que queda (`slo:error_budget:remaining`), para el
  tablero de resumen.
- Las metas del camino del dinero se miden en el servidor; la red del programa cliente y la velocidad propia del panel
  quedan por fuera de ellas.
- Cambiar una meta es cambiar juntos las reglas, el documento y esta acta; la prueba mantiene iguales los dos primeros.

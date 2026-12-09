# 213. Un ensayo de las alertas contra la pila real

[English](../../adr/0213-a-rehearsal-of-the-alerts-against-the-real-stack.md) <!-- source: sha256 89244ec052b69116 -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Las pruebas de las alertas con series inventadas (ADR 212) demuestran la aritmética de las reglas, no que el producto
envíe las señales que leen las reglas cuando la falla de verdad ocurre, ni que una notificación salga de Prometheus,
cruce Alertmanager y llegue. Una alerta que nunca se disparó delante de nadie es una suposición.

Las ventanas reales duran horas: una falla tendría que durar una hora para que se disparara una alerta rápida, y seis
para una lenta.

## Opciones consideradas

1. Confiar en las pruebas con series inventadas.
2. Un ensayo en la pila de pruebas: provocar cada falla con lo que el producto ya tiene, bajo carga, y exigir que cada
   alerta se dispare, llegue al receptor y se resuelva, dentro de unos límites; con las ventanas acortadas por
   configuración y las reglas sin cambios.
3. El mismo ensayo con las ventanas reales, corrido durante un día.

## Decisión

La opción 2, `make test-alerts` (`deploy/test/alerts.sh`), una fase de la pila de pruebas que solo corre cuando se la
nombra.

- **Las mismas reglas y alertas.** Solo cambian dos cosas, por configuración: las ventanas de los objetivos
  (`deploy/observability/windows/rehearsal.yaml` en lugar de `operating.yaml`: 1 y 3 minutos para el par rápido, 2 y 6
  para el lento, 30 minutos para la del propio objetivo), y el ritmo al que los servicios miden y juzgan
  (`deploy/observability/rehearsal.env`: métricas cada 5 segundos, la salud medida cada 5 segundos con umbrales más
  cortos para la bandeja de salida y los trabajos de fondo). `ObservabilityAsCodeTest` comprueba que los dos archivos
  de ventanas graben las mismas series.
- **Bajo carga.** Un runner de las pruebas de la pila (`AlertRehearsalLoadTest`) mantiene a una organización moviendo
  dinero todo el tiempo: asientos, reservas y capturas, pagos entrantes por el riel, dispersiones y sus lotes.
- **Cuatro rondas de fallas**, cada una provocada con lo que el producto ya tiene, y luego retirada:
  1. el simulador detenido (la conciliación no puede leer su buzón), un saldo alterado en la propia base de datos de la
     pila (una invariante no se cumple), el simulacro de un consumidor encendido (rechaza las dispersiones y los lotes
     de la carga, ya que sin el simulador no entra ningún pago) y el tópico de los sellos configurado para no aceptar
     ningún mensaje tan grande como el evento de un sello, para que Kafka rechace el siguiente sello de los asientos de
     la carga y su carril se detenga; cada evento es entonces del propio producto, con su hecho, y las invariantes se
     cumplen otra vez cuando las fallas ya no están; al retirarlas: el simulador arrancado, el saldo restaurado, el
     simulacro apagado y los eventos fallidos reprocesados, el límite del tópico devuelto y la detención del carril
     levantada, como dicen las guías de respuesta;
  2. los tres workers detenidos: la acumulación crece y los trabajos de fondo se ponen mal; luego arrancados otra vez:
     los eventos se entregan tarde;
  3. una oleada de operaciones mientras la base de datos está en pausa: los pools esperan, las operaciones fallan;
  4. la base de datos pausada y reanudada a tirones cortos: las operaciones van lentas.
- **Lo que debe hacer cada alerta.** Dispararse dentro de los 7 minutos siguientes a su falla, llegar al receptor local
  (ADR 214) dentro de los 8 y, una vez retirada la falla, resolverse dentro de los 10 y decirlo en el receptor dentro
  de los 11. Entre rondas, la pila debe estar en calma: ninguna alerta pendiente ni disparada, y la última notificación
  de cada alerta en el receptor, una resolución. Alertmanager notifica una alerta que se dispara otra vez solo cuando
  ya envió la resolución de esa alerta, en el siguiente intervalo de su grupo; una ronda que empezara antes vería una
  alerta, disparada como efecto secundario de la ronda anterior, dispararse otra vez y nunca notificarse, como lo
  encontró una corrida del ensayo. Esperar es siempre preguntar, cada 5 segundos, dentro de su límite, y una falla
  nombra la alerta, lo que no pasó, qué alertas estaban disparadas en ese momento y cuáles se le notificaron por
  última vez al receptor como disparadas.
- **Su resultado** es una tabla en el resumen de la corrida: cada alerta, su gravedad, la falla provocada, cuándo se
  disparó, cuándo la tuvo el receptor, cuándo se resolvió y cuándo tuvo el receptor su resolución. El ensayo falla si
  falta en ella alguna de las dieciséis alertas.

La opción 1 nunca demuestra una notificación. La opción 3 toma un día por cada cambio de una regla.

## Consecuencias

- El ensayo dice que cada alerta se disparó y se resolvió, en esta máquina o en una corrida de la pila de pruebas, con
  la falla provocada; no que a una persona se le avisó.
- Toma unos cuarenta minutos y corre cuando se pide, no en cada ejecución del CI: el CI corre las pruebas de las reglas
  y las comprobaciones de la pila sobre las señales que leen las reglas.
- Una alerta nueva necesita su falla en una ronda, o el ensayo falla por su ausencia.

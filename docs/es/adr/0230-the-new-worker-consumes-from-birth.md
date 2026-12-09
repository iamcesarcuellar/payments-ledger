# 230. El worker de la versión nueva consume desde que nace

[English](../../adr/0230-the-new-worker-consumes-from-birth.md) <!-- source: sha256 52c372d73182f6f5 -->

- Estado: aceptada
- Fecha: 5 de diciembre de 2026

## Contexto

Durante un cambio, las dos versiones corren contra la misma base de datos y el mismo Kafka
([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)). Las dos API registran asientos y publican su
bandeja de salida (cada una, con su publicador); los workers de las dos versiones consumen los mismos tópicos. Los pods
de un worker se unen a sus grupos de consumidores en cuanto arrancan, y los grupos reparten las particiones entre los
workers de las dos versiones. Cada evento tiene un solo efecto, lo consuma quien lo consuma: la bandeja de entrada anota
el identificador de cada evento por consumidor, y una segunda entrega lo encuentra aplicado
([ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)). El worker nuevo no tiene un tráfico propio que
contener: su trabajo viene de Kafka.

## Opciones consideradas

1. El worker nuevo consume desde que nace, y el análisis previo mide los indicadores de los eventos de todo el sistema,
   que incluyen lo que él consume.
2. El worker nuevo arranca con sus consumidores en pausa y se une a los grupos solo una vez que el cambio quedó en
   firme: un interruptor que el producto no tiene, y un worker que el análisis no podría medir antes del paso a la
   versión nueva.

## Decisión

La opción 1. El worker de la versión nueva se une a los grupos de consumidores cuando sus pods están listos, y consume
eventos reales, al lado del worker que sirve, antes de que termine el análisis previo. El worker pasa a la versión
nueva (el viejo se detiene) una vez que el cambio de la API quedó en firme
([ADR 231](0231-the-api-changes-first-then-the-panel.md)); si el cambio se deshace, Argo Rollouts conserva sus pods
medio minuto después de la cancelación, consumiendo, y luego los detiene.

## Consecuencias

- Lo que la forma azul-verde promete antes de la medición se refiere a la API: ninguna solicitud de la entrada llega a
  una API nueva antes de que su análisis haya pasado. Un worker nuevo procesa eventos reales antes de eso, con efectos
  reales: un worker que los aplica mal lo hace durante esos minutos, en su parte de las particiones. Los análisis lo
  detectan solo a través de los indicadores de los eventos (fallas, reintentos, acumulación), no a través de lo que
  escribió.
- Cada evento sigue teniendo un solo efecto: el caso del ensayo de una versión rota de nacimiento cuenta lo que aplicó
  el worker de la versión rota, exige que ninguno se haya aplicado dos veces entre las dos versiones, y exige que se
  cumpla cada invariante, con la proyección de movimientos igual al libro mayor línea por línea
  ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).
- Los rebalanceos de un cambio mueven particiones dos veces, y un consumidor que sale le envía a Kafka su aviso de
  salida. La entrega sigue siendo al menos una vez: un evento que se entrega otra vez alrededor de un rebalanceo o de
  una detención se encuentra ya aplicado en la bandeja de entrada, y el ensayo cuenta esos eventos por worker.

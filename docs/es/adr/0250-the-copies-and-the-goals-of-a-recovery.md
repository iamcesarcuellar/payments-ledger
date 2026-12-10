# 250. Las copias, y las metas de una recuperación

[English](../../adr/0250-the-copies-and-the-goals-of-a-recovery.md) <!-- source: sha256 b7bbfb7961238e52 -->

- Estado: aceptada; modificada por [ADR 269](0269-after-the-database-goes-back.md) y [ADR 296](0296-in-the-cloud-a-restore-starts-with-no-worker.md)
- Fecha: 6 de diciembre de 2026

## Contexto

Cuánto se puede perder cuando algo falla, y qué tan pronto tiene que volver, decide la mayor parte de lo que cuesta el
tamaño de producción. Todo lo que no se puede volver a hacer está en la base de datos: el libro mayor, las operaciones,
la bandeja de salida, las proyecciones y las bandejas de entrada de los consumidores. Los tópicos de Kafka son una copia
de los hechos, a partir de la cual se reconstruye una proyección (ADR 78).

## Opciones consideradas

1. Sin metas: cada servicio con las copias que trae.
2. Metas para lo que falla dentro de una región: una máquina, una zona, un error.
3. Metas también para la región, con otra de respaldo: el doble de máquinas, y en la hoja de ruta.

## Decisión

La opción 2. En el tamaño de producción, el diseño apunta a esto:

| Qué falla | Lo que se pierde, como mucho | De vuelta en | Con qué |
| --- | --- | --- | --- |
| Un pod o un nodo | nada | 5 minutos | los demás nodos del clúster |
| Una zona | nada | 15 minutos | nodos y una salida en cada zona, la segunda máquina de la base de datos, y tres réplicas de cada evento, de las que dos tienen cada escritura |
| Los datos, por un error | los últimos 5 minutos | 4 horas | la base de datos como estaba un momento antes: una copia cada noche durante 35 días, y lo que cambió desde entonces, cada cinco minutos |
| La región | sin meta | sin meta | las copias están en ella |

El tamaño pequeño no tiene metas. Guarda los datos sintéticos de una demostración, con una semana de copias, y se vuelve
a hacer desde cero.

## Consecuencias

- Son metas, no mediciones: ninguna zona ha fallado, y ninguna copia se ha restaurado.
- Una restauración crea otra base de datos, y apuntar el entorno hacia ella se hace a mano
  ([despliegue](../operations/cloud-deployment.md)).
- **Después de una restauración, Kafka va por delante de la base de datos.** Sus tópicos todavía guardan los eventos de
  lo que el libro mayor perdió. Las proyecciones, restauradas con el libro mayor, coinciden con él, salvo por los eventos
  que iban en camino en ese momento; una reconstrucción por relectura traería de vuelta movimientos que el libro mayor ya
  no tiene. Las invariantes detectan cualquiera de los dos casos (`projection-matches-ledger`). Qué hacer entonces no
  está decidido: ni el producto ni el procedimiento tienen todavía una respuesta.
- Las copias solo se abren con las claves del entorno: una clave que se borra, después de su espera de treinta días, se
  las lleva con ella. Y sin las claves de cifrado, una base de datos restaurada guarda secretos que nadie puede abrir
  (ADR 173).

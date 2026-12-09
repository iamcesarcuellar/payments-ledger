# 251. Dos tamaños, solo por sus valores

[English](../../adr/0251-two-sizes-by-their-values-alone.md) <!-- source: sha256 7c7066ec07abf157 -->

- Estado: aceptada; modifica [ADR 34](0034-the-simulated-rail.md)
- Fecha: 6 de diciembre de 2026

## Contexto

Una demostración y una producción no cuestan lo mismo. Dos entornos escritos por separado serían dos cosas que probar,
y el que es barato de probar no diría nada del otro. La demostración más barata todavía tiene que mostrar lo que dice que
muestra: el producto entero, con sus cambios de versión, sobre los servicios que usa el tamaño de producción.

## Opciones consideradas

1. Un tamaño, el de producción: demasiado para una demostración.
2. Dos entornos, cada uno con su código.
3. Un código que pregunta qué tamaño es, y decide.
4. Un código que pide cada cosa, y un archivo de valores para cada tamaño.

## Decisión

La opción 4. Todo lo que cuesta dinero es una variable con un tipo, una descripción y una validación, y sin valor por
defecto; los dos archivos son `examples/small.tfvars` y `examples/production.tfvars`:

| | Pequeño | Producción |
| --- | --- | --- |
| Zonas | 2 | 3 |
| Gateways NAT | 1 | 3 |
| Nodos | 2 `t3.large` | 3 `m7i.large` |
| PostgreSQL | `db.t4g.small`, en una zona | `db.m9g.large`, en dos |
| Las copias de la base de datos | 7 días | 35 días |
| Kafka | 2 brókeres `kafka.t3.small` | 3 brókeres `kafka.m7g.large` |
| Réplicas de cada evento, y cuántas tienen cada escritura | 2, 1 | 3, 2 |
| La API, el worker y el panel | 1 de cada uno | 3 de cada uno |
| Registros | 7 días | 90 días |
| Protegido | no | sí |

El tamaño pequeño es tan pequeño como puede ser sin dejar de ser honesto: las menos zonas que admiten EKS, RDS y MSK,
con la memoria para dos versiones a la vez, que es lo que necesita un cambio de versión.

Solo `protected` cambia lo que hace el código, y no solo cuánto hay de él: nada se puede borrar por error, un secreto o
una clave borrados se pueden recuperar, y la base de datos deja una última copia. El código rechaza un entorno protegido
sin una base de datos en dos zonas, un mes de copias y tres réplicas de cada evento.

## Consecuencias

- Cada prueba y cada regla corren con los valores de los dos (ADR 253), y el costo también (ADR 254).
- En el tamaño pequeño, una zona que falla se lleva la demostración con ella. Está hecho para crearse, mostrarse y
  borrarse.
- El tamaño de producción se reparte en tres zonas por diseño; nadie lo ha puesto a prueba.
- Cuántos nodos hay es un valor: nada agrega una máquina, ni un costo, por sí solo.
- Los dos tamaños despliegan el riel y el banco simulados: son los únicos que hay.

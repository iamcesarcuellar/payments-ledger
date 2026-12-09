# 257. Los escenarios de la carga, y los objetivos como sus umbrales

[English](../../adr/0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md) <!-- source: sha256 8dfa5e6a2102b024 -->

- Estado: aceptada
- Fecha: 7 de diciembre de 2026

## Contexto

Una carga dice algo que un lector puede usar cuando se parece a los días del producto: uno corriente, uno de mucha
demanda, todos sobre la misma cuenta, y el punto en el que cede. Y necesita una línea divisoria entre lo que está bien y
lo que no, que la propia corrida pueda trazar.

## Opciones consideradas

1. Una latencia elegida para cada escenario, como su umbral.
2. Los objetivos del producto (ADR 209) como los umbrales de cada escenario.
3. Ningún umbral: solo cifras.

## Decisión

La opción 2. `make load` lee las metas de los objetivos en las reglas que evalúa Prometheus
(`deploy/observability/rules/objectives.yaml`): las de las operaciones que mueven dinero son los umbrales de k6; las
demás se juzgan con las señales propias de la pila. La pila es la de `make test-stack`, con sus contenedores y sus
límites, y una base de datos durable: sus confirmaciones esperan al disco, como deben esperar las de un libro mayor.
Como en esa pila, el límite de la frecuencia con la que un token puede pedir (ADR 161) no estorba: cuatro tokens envían
toda la carga.

- **La mezcla**: de cada cien solicitudes, setenta transferencias entre billeteras, cinco reservas y sus cinco capturas,
  cinco dispersiones, diez pagos por el riel simulado y cinco lecturas, todo por la API, con el token de cada
  organización.
- **sustained**: 100 solicitudes por segundo durante cinco minutos. **spike**: 50 por segundo, cuatro veces eso durante
  medio minuto, y 50 otra vez.
- **accounts**: 200 transferencias por segundo durante un minuto, tres veces: entre muchas billeteras; con un extremo en
  la cuenta bancaria de la organización, que toca cada transferencia y que no tiene límite (ADR 22); y con un extremo en
  una sola billetera, que no puede quedar en negativo y por eso toma sus transferencias una tras otra. Los dos objetivos
  de las operaciones que mueven dinero dejan por fuera la última vez: está ahí para mostrar que esas transferencias
  esperan en fila.
- **steps**: la mezcla de sustained durante un minuto a 100, 200, 300, 400, 600, 800 y 1.000 solicitudes por segundo,
  hasta que un escalón rompa un objetivo.
- **Después de cada uno se comprueba el producto**, no solo la carga: una vez aplicado cada evento, las líneas propias
  del libro mayor (`deploy/load/checks.sql`: ningún saldo por debajo de su límite, cada asiento y cada moneda cuadrados,
  cada saldo igual a la suma de sus líneas, la proyección igual al libro mayor, cada evento publicado y aplicado una
  vez, un asiento por cada clave) y las invariantes. Los trabajos de fondo del producto emiten eventos propios en
  cualquier momento, así que las líneas se leen en una sola transacción con los eventos que esperan en ella
  (`deploy/load/checks.sh`): lo que se dice de los eventos se juzga cuando ninguno espera; lo demás, siempre.

## Consecuencias

- Un escenario que rompe un objetivo, o cuyas comprobaciones fallan, hace fallar la corrida; los escalones son la
  excepción, porque romper uno es lo que buscan.
- Una corrida en la que k6 dejó por fuera más de una solicitud de cada mil también falla: midió una carga menor de la que
  dice.
- Lo que dicen las cifras es de esta mezcla y de estos tamaños; otro negocio cargaría el producto de otra forma.

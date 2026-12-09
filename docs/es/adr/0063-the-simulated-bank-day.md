# 63. El día hábil del banco simulado se cierra a mano, y sus resultados dependen solo de los datos

[English](../../adr/0063-the-simulated-bank-day.md) <!-- source: sha256 b4cd2ddeed1bb524 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Un riel por lotes responde más tarde que uno inmediato: el banco simulado responde cuando se cierra su día hábil, de
lunes a viernes. La demostración, las comprobaciones y una persona en el panel deben poder hacer que eso pase cuando
quieran, ver cada resultado que da un banco (pagada, cada motivo de rechazo, una devolución después de pagar) y
repetirlo, sin esperar a un reloj.

## Opciones consideradas

1. Un día hábil que sigue el reloj real y se cierra a una hora fija.
2. Una fecha del día hábil que solo avanza cuando alguien cierra el día, con resultados que deciden los datos de cada
   transacción.
3. Resultados aleatorios con porcentajes configurables.

## Decisión

La opción 2.

- **La fecha.** Una fila guarda la fecha del día hábil del banco, siempre un día entre semana; empieza en el primer día
  entre semana a partir del día de la migración en Colombia y pasa al siguiente día entre semana cuando se cierra el
  día, desde la API del simulador o desde el panel. El banco no modela festivos. Un archivo que llega mientras corre un
  cierre lo espera y queda con la fecha del día hábil siguiente.
- **El cierre**, en una sola transacción: las dispersiones que deben regresar se devuelven (la cuenta del cliente en el
  banco sube, un camt.054 por cliente); se publican los reportes aplazados que tocan en este cierre; los lotes
  recibidos ese día se deciden en orden de llegada y, dentro de cada uno, en el orden del archivo; la fecha avanza.
- **Las reglas**, siempre las mismas para los mismos datos: un banco de destino fuera del directorio
  (9001 «Banco Simulado Uno», 9002 «Banco Simulado Dos», 9003 «Cooperativa Simulada Tres») es RC01; un número de
  cuenta que termina en 0001 es AC01; en 0004, AC04; en 0006, AC06; una cuenta del cliente sin saldo suficiente es AM04;
  todo lo demás se paga y sale de la cuenta del cliente, que nunca queda por debajo de cero. Una dispersión pagada a una
  cuenta que termina en 0090 regresa en el cierre siguiente con AC04.
- **Fallas simuladas**, que se encienden y se apagan como las del riel (apagada, la siguiente, encendida): un reporte
  demorado (publicado un cierre después), un reporte repetido (publicado dos veces, como dos archivos con el mismo
  mensaje), un reporte perdido (publicado solo cuando el cliente pregunta por su lote) y la devolución de lo que se
  pagó (las dispersiones pagadas de un lote regresan en el cierre siguiente con MS03).
- **Cuentas.** Cada cliente tiene una cuenta en COP con un saldo, que se abre la primera vez que se necesita; las
  consignaciones llevan una referencia que se usa una sola vez por cuenta.

## Consecuencias

- Cada resultado se puede obtener a propósito, con un número de cuenta bancaria, y los mismos datos siempre dan el mismo
  resultado.
- Nada pasa en el banco hasta que alguien cierra el día; la demostración y las comprobaciones lo cierran solo cuando lo
  necesitan.
- Los números de cuenta que parecen reales no significan nada: sus terminaciones son reglas de este simulador, y los
  códigos de motivo son códigos externos de ISO 20022 con el significado que ISO les da.

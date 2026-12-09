# 121. Lo que detectan las invariantes, y lo que no

[English](../../adr/0121-what-the-invariants-detect.md) <!-- source: sha256 101981c08cd230bf -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Es fácil leer las invariantes (ADR 115) como algo más de lo que son. Lo que prometen, y lo que no, se debe decir
donde se muestran y en los documentos.

## Opciones consideradas

1. Presentarlas como un control de los libros.
2. Decir exactamente qué detecta cada una y qué queda más allá de ella.

## Decisión

La opción 2. Las invariantes son comprobaciones que el producto hace sobre sus propios datos. Detectan una
inconsistencia entre datos que el producto guarda (un asiento que no cuadra, un saldo que no corresponde a sus
líneas, una reserva que no se contó, un evento que falta o que se repite, una proyección que difiere, una operación
sin su asiento, una cadena de sellos que no pasa la verificación, un cuadre de la conciliación que deja algo sin
explicar). No la evitan: lo que la evita son las restricciones de la base de datos y la forma en que escribe el
camino del dinero, que existían antes que ellas. No la reparan: no cambian nada de lo que encuentran, y una falla
se queda en el historial después de que se recupera. Que se cumplan dice que el libro mayor es coherente consigo
mismo; si coincide con lo que pasó afuera (en el riel, en el banco), lo dice la conciliación. No detectan lo que
deja coherentes todas las reglas (un asiento registrado a propósito en la cuenta equivocada, por ejemplo, o un
cambio hecho en todos los lugares que compara una regla), lo que pasó antes de que un evento se borrara de la
bandeja de salida (de los hechos antiguos, la regla de los eventos solo busca copias), ni nada fuera de los datos
de este producto. No son una auditoría, ni un control interno certificado, ni el cumplimiento de ninguna norma.

## Consecuencias

- El panel, la guía y docs/invariants.md usan estas palabras, y solo estas.
- Lo que cuesta: no se afirma nada más de lo que sostienen los datos; un lector que necesite más necesita más que
  este producto.

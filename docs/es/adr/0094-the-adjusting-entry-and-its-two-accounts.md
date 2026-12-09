# 94. El asiento de ajuste: lo fija la diferencia, en dos cuentas, y un sobrante no es un ingreso

[English](../../adr/0094-the-adjusting-entry-and-its-two-accounts.md) <!-- source: sha256 9fc724d70cb4c76a -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Una diferencia se resuelve con un asiento que hace que el libro mayor diga lo que dice el archivo de ese elemento.
Nadie debería escribir cuentas ni montos, y el asiento debe significar algo: el dinero que según el riel tiene la
organización y que el libro mayor no ha identificado es dinero de alguien, no una ganancia de la organización; el
dinero que según el riel no está es una pérdida que la organización asume hasta que lo recupere.

## Opciones consideradas

1. Un miembro escribe el asiento de ajuste a mano.
2. La diferencia fija el asiento, en cuentas del plan de cuentas de ejemplo del producto.
3. Un sobrante va a ingresos, y un faltante, a gastos.

## Decisión

Opción 2. Las cuentas, del plan de cuentas de ejemplo del producto (no el PUC ni ningún catálogo oficial): 1100
«Compensación del riel de pagos inmediatos» (un activo en COP, que sube con los débitos); 5300 «Ajustes de
conciliación» (un gasto en COP, que sube con los débitos); y 2800 «Fondos del riel por identificar», un pasivo en
COP, que sube con los créditos, con la función de sistema `unidentified_rail_funds`, bajo Pasivo,
agregada al plan de cuentas inicial en su versión 4 (los planes que ya existen la reciben cuando arranca la API).

- **Positiva** (el riel dice que hay más): débito a 1100, crédito a 2800, por el monto de la diferencia. No es un
  ingreso: es dinero de alguien que el libro mayor no ha identificado.
- **Negativa** (el riel dice que hay menos): débito a 5300, crédito a 1100. La organización asume el faltante
  hasta que lo recupere.
- **Tardía** (deshace un ajuste aprobado): el inverso del asiento de ese ajuste, con sus mismas dos cuentas.
- **Cómo se registra.** Aprobar registra el asiento en la misma transacción, por el punto de entrada público del
  libro mayor, con un tipo propio, `reconciliation_adjustment`, y el ajuste como su origen
  (`reconciliation_resolution`); el libro mayor mantiene un asiento por ajuste (V019),
  y el ajuste nombra su asiento con una clave foránea compuesta sobre su organización y su origen.
  Si el libro mayor rechaza el asiento, no se aprueba nada.
- **Nunca a mano.** Un asiento de ajuste viene de una operación: nunca se reversa a mano (ADR 57);
  la conciliación lo deshace, con una diferencia tardía, cuando llega lo que faltaba.

## Consecuencias

- Después del asiento, el libro mayor y el archivo dicen lo mismo de ese elemento;
  la 2800 tiene lo que espera a que lo identifiquen, y la 5300, lo que se perdió.
- Lo que cuesta: recuperar un faltante de una billetera o devolver lo que espera en la 2800 necesita una decisión
  propia, más adelante. La opción 1 invita a errores; la opción 3 reportaría el dinero de alguien
  como ingreso de la organización.
- El asiento es una anotación interna de este producto, no un tratamiento tributario ni regulatorio.

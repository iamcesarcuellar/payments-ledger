# 14. Plan de cuentas: cinco clases, cuentas agrupadoras y auxiliares, funciones de sistema, códigos exclusivos

[English](../../adr/0014-chart-of-accounts-model.md) <!-- source: sha256 005d198240a33cf3 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Cada movimiento de dinero será un asiento en cuentas del plan de una organización. El libro mayor debe saber la
naturaleza de cada cuenta, qué cuentas reciben asientos y en qué moneda, qué saldos nunca pueden quedar en
negativo, y dónde están las cuentas propias del sistema (la cuenta de compensación del riel, las comisiones, los
impuestos). Más adelante se agregan cuentas de sistema a planes que ya existen, junto a cuentas que cada
organización creó por sí misma.

## Opciones consideradas

1. Una lista plana de cuentas con códigos libres y una clase de cuenta.
2. Una jerarquía cuyas reglas viven solo en la capa de servicios.
3. Una jerarquía cuyas reglas hace cumplir la base de datos: clases de cuenta, cuentas agrupadoras y cuentas
   auxiliares, restricciones de saldo, funciones de sistema para las cuentas de sistema y un espacio de códigos
   exclusivo de ellas.

## Decisión

La opción 3.

- **Clases de cuenta.** Activo, pasivo, patrimonio, ingresos y gastos. La naturaleza (débito para los activos y
  los gastos, crédito para el resto) es una columna generada: se deriva, y nunca se guarda por separado.
- **Cuentas agrupadoras y cuentas auxiliares.** Solo las cuentas auxiliares recibirán asientos, y cada una tiene
  exactamente una moneda; las cuentas agrupadoras no tienen ninguna y solo reúnen cuentas. Una cuenta hija tiene
  la misma clase de cuenta y la misma organización que su cuenta superior, y esta es una cuenta agrupadora que la
  acepta. Una clave foránea compuesta hace cumplir todo esto, al hacer coincidir la organización, la cuenta
  superior, la clase de cuenta y la columna generada `fits` de la hija con la organización, el identificador, la
  clase de cuenta y la columna generada `accepts` de la superior: las cuentas de billetera solo caben en cuentas
  agrupadoras de billeteras, y cualquier otra cuenta, solo en las demás cuentas agrupadoras. La cuenta superior
  nunca cambia.
- **Restricción de saldo.** `none` o `non_negative` (el saldo, del lado de su naturaleza, nunca queda por debajo
  de cero). Ya se guarda y se valida; el libro mayor la hace cumplir con los asientos. Las cuentas agrupadoras no
  tienen ninguna.
- **Cuentas de sistema.** Las cinco clases y las cuentas en las que otros módulos registran asientos llevan una
  función de sistema, como `rail_clearing` o `customer_wallets`. La función de sistema y la moneda identifican una
  cuenta de sistema en su organización; los otros módulos la encuentran a través de la interfaz `SystemAccounts`,
  nunca por su código ni por su nombre. Las cuentas de sistema no llevan restricción de saldo (las más ocupadas
  nunca deben hacer esperar al libro mayor), siempre están activas y no se pueden cambiar a través de la API. Solo
  ellas son raíces.
- **Códigos.** Únicos en cada organización. Una restricción CHECK hace que los códigos de cuatro dígitos (`1100`)
  sean exclusivos de las cuentas de sistema. Las cuentas que crea una organización toman el código de su cuenta
  superior, un punto y un segmento (`5000.TRAVEL`); las cuentas de billetera toman el código de su cuenta
  agrupadora y un número (`2100.0000001`). Por eso, una cuenta de sistema que se agregue después nunca puede
  chocar con una cuenta que ya exista.
- **Ciclo de vida.** Las cuentas nunca se borran: se cierran y se pueden reabrir. Un trigger rechaza los borrados
  y solo deja cambiar el nombre y el estado. Una cuenta agrupadora se cierra solo cuando todas las cuentas que
  contiene están cerradas, y una cuenta se crea o se reabre solo dentro de una cuenta agrupadora activa; la cuenta
  superior se bloquea (`FOR SHARE`) antes que la hija (`FOR UPDATE`), así que estas comprobaciones se cumplen
  también con concurrencia.

El plan de cuentas inicial es un ejemplo propio del producto (ver el ADR 16). No es el PUC de Colombia ni ningún
catálogo oficial.

## Consecuencias

- Ni la API ni ningún código posterior pueden escribir un plan roto: la base de datos lo rechaza.
- Las organizaciones no pueden crear códigos de cuatro dígitos; sus códigos crecen con la profundidad del árbol.
- Cerrar una cuenta que tiene saldo se debe rechazar una vez que existan los saldos.
- Las reglas viven tanto en la migración como en Java; cambiar un lado significa cambiar los dos.

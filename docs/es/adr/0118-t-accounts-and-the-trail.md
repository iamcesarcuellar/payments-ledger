# 118. Las cuentas T desde la API, y el recorrido de una operación por los orígenes de los asientos

[English](../../adr/0118-t-accounts-and-the-trail.md) <!-- source: sha256 b5493b2184a1f7fe -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un asiento leído como una tabla de líneas dice poco de lo que le hizo a cada cuenta; una operación (un pago con su
devolución y sus reembolsos, una dispersión con sus pasos) deja varios asientos, y nada los mostraba juntos.
El panel no debe hacer aritmética decimal, y no debería sumar dinero en absoluto.

## Opciones consideradas

1. Dibujar las cuentas T en el navegador a partir de las líneas, sumando allí los montos.
2. Un endpoint del recorrido en cada módulo, y cada uno conoce los asientos de su operación.
3. El libro mayor le da a cada asiento sus cuentas T y su comprobación de débitos y créditos por moneda, y lista
   los asientos de cualquier conjunto de orígenes con su efecto neto; el panel nombra los orígenes de la operación
   que muestra.

## Decisión

La opción 3. `GET /api/v1/entries/{id}` lleva `tAccounts` (una por cada cuenta y moneda que toca el asiento: sus
líneas de débito, sus líneas de crédito, el total de cada lado, la clase y la naturaleza de la cuenta, y lo que el
asiento le hace a su saldo de ese lado, `change` y `effect`: aumento, disminución o ninguno), `checks` (los débitos
y los créditos por moneda, y si son iguales) y `sealNumber`. `GET /api/v1/entries/trail?origin=type:id…` (hasta 20
orígenes) lee en una sola instantánea cada asiento cuyo origen es uno de ellos, en el orden en que se registraron,
cada uno con sus cuentas T y su sello, y el efecto neto de todos ellos en cada cuenta, armado de la misma forma a
partir de todas sus líneas: por cuenta, la suma de sus débitos y la de sus créditos, y el cambio del lado de su
naturaleza. La lista de asientos gana los filtros `originType`, `originId`, `recordedByKind` (persona, token o
sistema) y `recordedBy`, y cada asiento, su `sealNumber`; un índice por organización, tipo de origen y origen sirve
a los dos. El recorrido de un pago nombra el pago, su devolución y la reserva de su devolución, y las reservas de
sus reembolsos (el origen de una captura es su reserva); el de una reserva, la reserva; el de una dispersión, la
dispersión; el de un ajuste de la conciliación, el ajuste. Una cuenta en un periodo se dibuja como una T
a partir de su extracto (ADR 104): la misma fuente y los mismos límites, su saldo inicial del lado de su
naturaleza, sus movimientos de cada lado, los totales del periodo y su saldo final.

## Consecuencias

- Cada cifra de una T viene de la API como un entero de la unidad menor de la moneda; el navegador solo le da
  formato.
- Lo que cuesta: el panel sabe qué orígenes forman el recorrido de una operación (la página del pago nombra las
  reservas de su devolución y de sus reembolsos), y la respuesta de un asiento es más grande. Un recorrido
  de muchos asientos los lee todos con sus líneas.

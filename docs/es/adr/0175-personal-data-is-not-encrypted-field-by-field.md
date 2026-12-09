# 175. Los datos personales no se cifran campo por campo

[English](../../adr/0175-personal-data-is-not-encrypted-field-by-field.md) <!-- source: sha256 b86eac2496a93b79 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El producto guarda datos personales: los nombres y los documentos de identidad de los titulares de billeteras,
las cuentas bancarias y los documentos de los titulares a los que van las dispersiones, las llaves de pago de
las billeteras (un número de celular, un correo electrónico o un documento), los nombres y las cuentas de los
pagadores tal como los traen los mensajes del riel, y los nombres y los correos electrónicos de los miembros
(`docs/security/data.md` lista cada tabla). Quien lee la base de datos, o una copia de ella, lo lee todo. Desde
el ADR 173, la aplicación cifra los secretos que el producto debe leer; lo mismo se podría hacer con cada campo
personal.

## Opciones consideradas

1. Cifrar cada campo personal con la clave de la aplicación, como se cifran los secretos.
2. Cifrar los campos de cada persona con una clave propia de esa persona, para que destruir la clave borre a la
   persona, también en las copias de seguridad.
3. Guardar los campos tal cual, confiar en el cifrado del almacenamiento que ponga quien opera el producto, y
   mostrarlos enmascarados en la API y en el panel.

## Decisión

La opción 3, en esta versión, por tres razones.

- El producto busca estos valores y los mantiene únicos: una llave se resuelve por su valor exacto, hay una
  sola cuenta de destino por billetera, banco y cuenta, y los archivos de lote y los mensajes del riel deben
  llevarlos completos. Los campos cifrados necesitarían un índice ciego para cada búsqueda y cada regla de
  unicidad, y un cambio en cada consulta que los lee.
- La clave viviría donde vive la contraseña de la base de datos, en la configuración de los mismos servicios:
  quien lee una lee la otra. El cifrado por campo vale lo que cuesta cuando la clave se guarda aparte, en un
  servicio de claves con sus propias reglas de acceso y su propia auditoría, que le corresponde a la
  infraestructura y no es parte de esta versión.
- Lo que hoy baja la exposición es más barato y cubre más: los campos salen enmascarados en la API y en el
  panel, y completos solo con un permiso propio (ADR 180); ningún registro los lleva (ADR 179); el rol del
  simulador en la base de datos no puede leerlos (ADR 176); y los asientos del libro mayor no llevan ninguno,
  así que el libro mayor nunca tiene que cambiar para corregir o borrar a una persona (`docs/security/data.md`).

Lo que cambiaría la decisión: una base de datos o unas copias de seguridad en manos de personas que no deben ver
los datos; que un cliente o un regulador exija cifrar los campos mismos; o tener a mano un servicio de claves.
Con un servicio de claves, la opción 2 también daría una forma de borrar a una persona de copias de seguridad
que no se pueden editar.

## Consecuencias

- El cifrado en reposo de la base de datos, de sus volúmenes y de sus copias de seguridad le corresponde ponerlo
  a quien opera el producto, con el resto de lo que debe agregar quien lo opere de verdad
  (`docs/security/threat-model.md`).
- Quien puede leer la base de datos o una copia de seguridad puede leer los datos personales; quien solo puede
  usar la API o el panel los ve enmascarados, salvo que se le dé el permiso de verlos completos.

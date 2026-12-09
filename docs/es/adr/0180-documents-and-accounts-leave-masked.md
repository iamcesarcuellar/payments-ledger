# 180. Los documentos y las cuentas salen enmascarados

[English](../../adr/0180-documents-and-accounts-leave-masked.md) <!-- source: sha256 64d7acbe25ee5a8e -->

- Estado: aceptada; modifica [ADR 56](0056-the-withholding-summary.md) y [ADR 67](0067-the-simulated-bank.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Cada lector con derecho a ver una billetera, una dispersión o un pago recibía completos los documentos de identidad y
las cuentas bancarias de sus personas: el documento de un titular, el número de una cuenta de destino y el documento de
su titular, la cuenta de un pagador, el valor de una llave de tipo documento. El almacén de idempotencia guardaba esas
respuestas completas, para repetirlas. La consola del simulador mostraba su directorio, sus transferencias y los lotes
que recibió el banco con los mismos valores, y servía los archivos de los lotes que recibió el banco, que los llevan
todos. Y los asientos y las reservas del libro mayor nombraban al pagador o al titular de la cuenta de destino en sus
descripciones: un asiento nunca cambia (ADR 21), así que un nombre escrito allí nunca se podía corregir ni borrar.

## Opciones consideradas

1. Completos para los propietarios y los administradores, enmascarados para los otros roles y para los tokens.
2. Enmascarados en cada respuesta, la pida quien la pida; completos solo donde el trabajo necesita el valor completo,
   cada lugar detrás de un permiso.
3. Enmascarados por defecto, con un parámetro que pide el valor completo, detrás de un permiso.

## Decisión

La opción 2. La mayor parte del trabajo nunca necesita el valor completo: una persona distingue dos cuentas por sus
últimos dígitos. Un rol que lo ve todo completo lo mostraría en cada pantalla de las personas que más usan el panel, y
un parámetro haría de cada respuesta un lugar donde buscarlo.

- **La máscara.** Cuatro asteriscos por lo que se oculta, y luego los últimos caracteres: cuatro como mucho, y nunca
  más de la mitad del valor, para que no se sepa ni la parte oculta ni la longitud (`9990000123` es `****0123`).
- **Enmascarados.** Los documentos de los titulares de las billeteras; los valores de las llaves de tipo documento, en
  las llaves y en los pagos a ellas (un número de celular o una llave de correo electrónico se muestran tal como se
  registraron: el titular la publica para que le paguen); los números de las cuentas de destino y los documentos de sus
  titulares, en las cuentas de destino y en las dispersiones; las cuentas de los pagadores. El simulador enmascara los
  mismos valores en su directorio, sus resoluciones de llaves, sus transferencias y los lotes que recibió su banco.
- **Completos, y dónde.** El documento de un comercio en su resumen de retenciones, para un certificado que el
  comercio necesita con su número, con el permiso nuevo `personal.data.view` (propietarios y administradores; se le
  puede otorgar a un token). El archivo del lote para el banco, que el banco debe leer completo, con
  `payout.batches.close`. El código QR de una llave, que lee la aplicación de un pagador, con `keys.manage`. La consola
  del simulador sirve los archivos que publicó su banco, y ya no los que recibió: su copia completa es la del libro
  mayor.
- **Repeticiones.** El almacén de idempotencia guarda la respuesta enmascarada, así que una repetición también sale
  enmascarada.
- **El libro mayor no nombra a nadie.** Los asientos y las reservas nombran un pago entrante por el identificador que
  le da el riel, y la cuenta de destino de una dispersión por su banco; el nombre y la cuenta del pagador y el titular
  de la cuenta de destino se quedan en sus propias filas, que se pueden corregir o borrar (`docs/security/data.md`).

## Consecuencias

- Los valores cambian y las formas no: cada respuesta que cambió se declara en `docs/api/declared-changes.md`, y
  la guía de la API dice qué campos van enmascarados y dónde van completos.
- El panel muestra lo que envía la API; el resumen de retenciones dice cuándo su número está enmascarado y quién lo ve
  completo.
- Una máscara no es anonimato: cuatro dígitos junto a un nombre todavía pueden señalar a alguien. Reduce lo que expone
  una pantalla, una imagen del panel o una respuesta guardada.
- Los asientos escritos antes de esta versión conservan los nombres que llevaban sus descripciones.
- El cargador de los datos de demostración ya no puede leer de la API el valor completo de una llave de tipo
  documento: guarda su propia copia, encuentra cada cuenta de destino por su banco y sus últimos cuatro dígitos, y
  encuentra por su identificador de extremo a extremo un pago que envió antes, así que una base de datos cargada antes
  de que los ejemplos pasaran a sus rangos (ADR 151) se vuelve a cargar sin error.

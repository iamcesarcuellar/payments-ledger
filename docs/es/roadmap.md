# Hoja de ruta

[English](../roadmap.md) <!-- source: sha256 4dd0c2aee9511d0a -->

Lo que el producto no hace, y lo que haría falta, para quien lo sopesa. Nada de esto tiene fecha, y nada de esto está
prometido.

## Por fuera de la versión 1

- **Conversión de monedas.** Los asientos cuadran en cada moneda, y nada convierte una en otra.
- **Crédito**, con cuotas, intereses diarios y mora.
- **Tarjetas**, con autorización, captura, contracargos y disputas.
- **Riesgo**: límites y reglas, con una cola para que una persona revise.
- **Para los comercios**: un portal propio, SDK para programas cliente y un sandbox.
- **El cierre mensual**, y los estados financieros.
- **Para un tamaño mayor**: tablas del libro mayor particionadas, réplicas de lectura, agregados sobre streams y una
  región de respaldo.

Dos cosas más quedan por fuera, y no están en la hoja de ruta: la debida diligencia de los clientes y la prevención del
lavado de activos, y una conexión real con cualquier riel, banco o institución.

## Nombrado, y aún sin hacer

- **Una comisión sobre las dispersiones.** La cuenta de ingresos por comisiones (4100) solo recibe la comisión sobre
  los pagos que entran.
- **Lo que el riel y el banco le cobran a la organización.** El plan de cuentas inicial tiene cuentas para eso, gastos
  del riel (5100) y gastos bancarios (5200 en COP, 5201 en USD), que no reciben nada.
- **El nombre de un titular** queda como era cuando se creó el titular: ninguna ruta lo cambia, y una billetera nueva
  del mismo titular lo deja como está.
- **Los tokens de API** no tienen rotación automática, y no se pueden limitar a algunas direcciones.
- **El inicio de sesión** es solo con contraseña. Un segundo factor, iniciar sesión con otro proveedor y recuperar una
  contraseña por correo electrónico necesitan servicios o flujos que esta versión no corre: un servicio de envío de
  correos, un proveedor de identidad, la inscripción y la recuperación de un dispositivo. Lo mismo pasa con confirmar
  una dirección, que impediría que la creación de cuentas de usuario revele si una ya está en uso
  ([ADR 185](adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md)).
- **Los reportes** no se generan en segundo plano, ni en PDF, ni según un horario.
- **Los sellos** no llevan firma digital, ni marca de tiempo de un tercero, ni ancla externa, y la verificación no
  compara la cadena con la copia que guarda `ledger.seals.v1` ([ADR 108](adr/0108-the-seal-as-an-event.md)).

## Límites conocidos, y lo que los levantaría

**Las invariantes leen toda la historia de cada organización en cada evaluación.** A medida que crezca el libro mayor,
comprobarían cada sello una vez y guardarían su resultado, evaluarían solo lo que vino después del último punto
comprobado, y correrían en una réplica de lectura.

**Lo primero que cede bajo carga es el consumidor que escribe los movimientos**, un solo hilo
([lo que cedió primero](performance/README.md#lo-que-cedió-primero)). Llegaría más lejos con una sola sentencia para
los movimientos de toda una lectura, donde hoy cada línea de un asiento es un `INSERT` propio; o con varios hilos, cada
uno con algunas de las particiones.

**Después de restaurar la base de datos desde una copia, dos cosas dependen de una persona** que siga
[el procedimiento](operations/restore.md#qué-hacer) ([ADR 269](adr/0269-after-the-database-goes-back.md)):

- Desde entonces, ninguna proyección puede reconstruirse por relectura: una reconstrucción vacía las marcas que el
  procedimiento dejó en su bandeja de entrada. Tendrían que vivir en una tabla que una reconstrucción no toque y que
  cada bandeja de entrada lea.
- Los trabajos de las dispersiones deben quedarse apagados, o el banco pagaría dos veces las dispersiones cuyo lote le
  falta a la copia. El producto tendría que notar que su base de datos volvió atrás, y detener los lotes por sí solo.

[Lo que pasó cuando se probó](operations/restore.md#lo-que-pasó) muestra lo primero; lo segundo
[no se probó](operations/restore.md#lo-que-no-se-puso-en-práctica).

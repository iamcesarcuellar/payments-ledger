# Hoja de ruta

[English](../roadmap.md) <!-- source: sha256 1a8ec4a72f77af73 -->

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
- **La lista de diferencias** dice cuáles están abiertas, no cuáles de ellas esperan la aprobación de un ajuste: lo dice
  la página de la propia diferencia. La lista necesitaría un campo de la API para eso.
- **Los sellos** no llevan firma digital, ni marca de tiempo de un tercero, ni ancla externa, y la verificación no
  compara la cadena con la copia que guarda `ledger.seals.v1` ([ADR 108](adr/0108-the-seal-as-an-event.md)).
- **Las marcas que llevaba el publicador** (`common.outbox_sent`) se quedan en la base de datos, sin que nadie las
  escriba desde que el publicador dejó de contar copias ([ADR 292](adr/0292-the-relay-no-longer-counts-copies.md)). Una
  versión posterior borra la tabla, cuando ya no pueda correr ninguna versión que la escriba.
- **Qué campos pueden ser `null`** lo dicen las descripciones y, una vez, la referencia de la API, no cada esquema del
  documento de la API ([ADR 297](adr/0297-the-document-declares-what-the-api-answers.md)). Declararlo campo por campo
  exige leer cada campo de las respuestas, y un error haría que un programa cliente generado rechazara una respuesta
  válida.
- **La cobertura de la pila completa y del panel en un navegador** no se mide. Ahí los servicios corren en
  contenedores propios, así que `make coverage` cuenta solo las pruebas que corren en su JVM, y el código propio del
  worker y del simulador, que corre sobre todo en la pila, sale bajo. Haría falta el agente de JaCoCo en los
  contenedores Java de la pila y la cobertura de V8 en el navegador ([cobertura](testing.md#cobertura)).
- **El panel no tiene tema oscuro.** Se dibuja solo en colores claros, y así son sus imágenes. Un tema oscuro pediría
  dos imágenes de cada pantalla, y documentos que muestren la del tema del lector.
- **El caos no está filmado.** [Qué pasa cuando muere una pieza](operations/chaos.md) se cuenta y se mide allí, con sus
  gráficas. Una película del panel la hace un script, y dos corridas suyas hacen los mismos archivos, byte a byte
  ([ADR 276](adr/0276-the-captures-come-from-a-script-that-drives-the-panel.md)); no hay dos corridas del caos iguales.
- **La imagen de la observabilidad** se queda en `grafana/otel-lgtm` 0.41.1, sobre la que corrieron todas las cifras
  de las mediciones y todos los ensayos de las alertas, aunque hay tags más nuevos. Tomar uno es un cambio propio:
  `make test-alert-rules`, `make test-dashboards` y `make test-alerts` vuelven a correr sobre él, y trae 2,8 GB más a
  la máquina y a las cachés del CI.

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

**Una llave podría terminar con el libro mayor y el directorio del riel en desacuerdo.** Está rastreado en el código y no
se ha reproducido. Los dos caminos que rechazan una llave pendiente le piden al riel que la olvide y después la rechazan
en el libro mayor: una solicitud que activa la llave en medio la deja activa en el libro mayor y fuera del riel, y en el
otro orden el riel podría quedarse con una llave que el libro mayor rechazó. El worker solo mira las llaves pendientes y
las que se están cancelando, así que no repararía ninguno de los dos casos. Haría falta primero una prueba que lo
reproduzca, y después un solo orden para los dos pasos bajo el bloqueo de la llave, o un worker que compare las llaves
activas y las rechazadas con el directorio.

**Bajo carga, las últimas métricas de un servicio pueden llegar tarde a Prometheus.** Cada servicio envía las suyas cada
quince segundos, y las cifras de la carga se leen veinte segundos después de aplicado el último evento; aun así, en
algunos escalones dos consumidores de los mismos eventos dieron cuentas distintas. Los veredictos sobre los objetivos
coinciden con lo que dijo la base de datos segundo a segundo, así que no cambia ninguna conclusión de
[las mediciones](performance/README.md). Haría falta leer las cifras solo cuando cada servicio haya enviado después del
último evento, y mirar las advertencias del exportador y lo que hacía el contenedor de observabilidad durante la corrida.

**Después de un release que falló, el proveedor de Helm de Terraform dice que su resultado siguiente no es el que
planeó.** Su versión 3.3.0, todavía la más nueva el 10 de diciembre de 2026, actualiza el release y luego dice que su
revisión y sus valores no son los que planeó, aunque un plan justo después no encuentra nada que cambiar. El ensayo de
un cambio de versión acepta ese error solo, y solo cuando lo sigue un plan así (`deploy/cluster/versions.sh`). Un
proveedor que ya no lo haga dejaría quitar esa excepción.

**Los hallazgos aceptados de la auditoría tienen fecha.** Cada excepción de Trivy (`.trivyignore.yaml`) dice por qué se
acepta, y las de los manifiestos del chart y las del entorno de nube vencen el 2027-03-01: desde ese día `make audit`
falla hasta que cada una se vuelva a mirar, y se renueve con su razón o se levante con un cambio. Desde el 2027-06-05,
`make lint` avisa que los precios guardados de la nube son viejos (`make cloud-prices`, y después `make cloud-cost`).

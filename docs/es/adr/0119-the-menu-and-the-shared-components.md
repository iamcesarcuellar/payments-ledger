# 119. Un menú por grupos, y componentes compartidos para cada estado, tabla, lista y confirmación

[English](../../adr/0119-the-menu-and-the-shared-components.md) <!-- source: sha256 a28d5f327f54e51d -->

- Estado: aceptada; modificada por [ADR 205](0205-a-person-changes-their-own-password.md)
- Fecha: 27 de noviembre de 2026

## Contexto

El panel creció una pantalla a la vez: un menú plano, cada página con su propio marcado para la carga, los
errores y las listas vacías, su propia tabla y su propio «cargar más», el cuadro de confirmación del navegador,
y su propia forma de mostrar fechas, identificadores y quién hizo algo.

## Opciones consideradas

1. Dejar cada página como está y alinearlas a ojo.
2. Una librería de componentes.
3. Un pequeño conjunto de componentes propios del panel que usa cada página, para que las reglas se cumplan por
   construcción.

## Decisión

La opción 3, sin ninguna dependencia nueva.

- El menú tiene grupos, el tablero primero: Resumen (Tablero), Libro mayor (Cuentas, Billeteras, Asientos,
  Reservas, Sellos), Dinero que entra y sale (Pagos, Dispersiones, Tarifas), Control (Conciliación, Reportes,
  Salud del sistema), Integraciones (Webhooks, Tokens) y Organización. El simulador está aparte, al final, en un
  marco ámbar de línea discontinua con los letreros «Riel y banco simulados» y «No es parte del producto». Una
  entrada del menú se muestra solo a quien tiene su permiso. En una pantalla angosta, el menú se recoge detrás
  de un botón; un enlace salta al contenido.
- Los estados (`components/ui/states`): `LoadingState`, `EmptyState` (con lo que se puede hacer), `ErrorState` (el
  problema, traducido según su tipo, con el título que le dio la API y un botón para intentar de nuevo; un 403 se
  muestra como `ForbiddenState`) y `ForbiddenState`. Cada uno dice lo que es con palabras y con un ícono.
- `DataTable`: la única tabla; una ancha se desplaza dentro de su propia caja, una región con nombre que recibe el
  foco del teclado.
- `LoadMore`: la única paginación, por cursor, con cuántos se muestran.
- `ConfirmDialog` (`useConfirm`): el diálogo modal de la plataforma en lugar de cada `window.confirm`: la página que
  está detrás queda inerte, Escape cancela, el foco empieza en la opción segura y vuelve adonde estaba.
- `Money`, `DateTime` (un elemento `time` con el valor exacto), `Identifier` (recortado a sus primeros y últimos
  caracteres, con el valor completo para los lectores de pantalla y al pasar el puntero, y un botón para copiar) y
  `Actor` (una persona, un token o el sistema, cada uno con su ícono); las funciones de formato que tienen debajo
  son las únicas.
- Lo que cumple cada control, por construcción: se llega a él con el teclado y su foco se ve; tiene un nombre
  (etiquetas, `aria-label` en los botones de ícono); los diálogos atrapan el foco y lo devuelven; las tablas tienen
  celdas de encabezado con su ámbito; un estado nunca se dice solo con el color; el texto es como mínimo el gris
  neutral-500 sobre blanco. Los valores largos se parten o se recortan, y las cuadrículas usan columnas que dejan
  encoger su contenido.

## Consecuencias

- Una pantalla nueva obtiene los mismos estados y componentes al usarlos; una regla cambia en un solo lugar.
- Lo que cuesta: las páginas se cambiaron en bloque, y solo la comprobación de tipos y la compilación las
  comprobaron; cómo se ven, en los anchos que el panel debe atender, queda para una comprobación mecánica de la
  interfaz.

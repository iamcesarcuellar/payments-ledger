# 128. El inventario de garantías, y una prueba para cada una

[English](../../adr/0128-the-inventory-of-guarantees.md) <!-- source: sha256 318c80ec4ee49c81 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

La base de datos hace cumplir cientos de reglas: restricciones CHECK, claves únicas, claves foráneas y triggers,
escritas a lo largo de muchas migraciones. Una regla que ninguna prueba rompe se puede perder en una migración
posterior sin que nadie lo note.

## Opciones consideradas

1. Una lista escrita a mano de las reglas que hay que probar.
2. La lista leída de la propia base de datos de pruebas ya migrada, y una prueba que falla cuando una regla
   no tiene prueba.

## Decisión

La opción 2. El inventario lee del catálogo cada restricción y cada trigger de los esquemas del proyecto.
Cada uno es una garantía con un identificador (`schema.table.name`), y cada una tiene al menos un caso que la
rompe, dentro de una transacción que se deshace, y que comprueba que el rechazo vino de esa regla (su restricción,
o la función de su trigger) y de ninguna otra. Donde un borde tiene sentido (un límite, un estado que se permite),
un caso también muestra que la base de datos lo acepta. La prueba del inventario falla por una garantía sin caso y
por un caso cuya garantía ya no existe.

Las columnas NOT NULL, las claves primarias y las claves foráneas simples se prueban por tabla en vez de
con un caso cada una: para cada tabla, una fila con cada columna NOT NULL vaciada, su clave primaria repetida
y cada clave foránea simple apuntando a ninguna parte, armada a partir de una fila que el escenario dejó ahí. Unas
pocas claves a las que esta forma genérica no llega por sí sola tienen un caso escrito para ellas.

`make guarantees-doc` escribe docs/guarantees.md a partir del inventario: cada garantía, por esquema y tabla,
con su tipo.

## Consecuencias

- No se puede agregar una regla nueva sin un caso: la prueba del inventario la nombra.
- Las pruebas de las garantías muestran que la base de datos rechaza cada violación que se intentó.
- Las reglas que solo hacen cumplir los servicios se listan aparte, cada una con su motivo (ADR 134).

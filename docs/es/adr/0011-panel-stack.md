# 11. La pila del panel: React, Tailwind CSS con primitivas de Radix, TanStack Query e i18next

[English](../../adr/0011-panel-stack.md) <!-- source: sha256 0ab392f4b84b1ba2 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El panel es una herramienta de operaciones: densa, sobria y hecha sobre todo de formularios y tablas. Debe usar
claves de traducción desde su primer texto, no mostrar ningún valor de la API sin un texto traducible y tener
pocas dependencias, recientes pero ya probadas.

## Opciones consideradas

1. Una librería de componentes con su propio tema.
2. Componentes de shadcn/ui copiados en el repositorio.
3. Componentes pequeños propios sobre Tailwind CSS 4, con primitivas de Radix solo donde la accesibilidad es
   difícil de lograr bien (los menús).

## Decisión

La opción 3, sobre React 19, TypeScript 6 y Vite 8, con React Router para las rutas, TanStack Query para el estado
del servidor e i18next para los textos. Los roles, los permisos y los tipos de problema llegan como códigos y
siempre se muestran a través de claves de traducción. El panel sabe lo que puede hacer quien llama a partir de los
permisos que la API lista para cada organización, así que la tabla de permisos existe una sola vez, en el backend.
Las dependencias se fijan en su versión exacta; se conserva la edad mínima de publicación que pnpm trae por
defecto (un día), así que una versión se adopta solo cuando lleva un día publicada.

## Consecuencias

- Pocas dependencias y ningún componente de terceros copiado; el aspecto se mantiene neutro y coherente.
- Menús accesibles sin escribir a mano el manejo del foco.
- Todavía se pueden agregar componentes de shadcn/ui más adelante: las convenciones (Tailwind, Radix) coinciden.

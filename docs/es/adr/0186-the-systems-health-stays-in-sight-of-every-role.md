# 186. La salud del sistema queda a la vista de cada rol

[English](../../adr/0186-the-systems-health-stays-in-sight-of-every-role.md) <!-- source: sha256 ee4c29072fe2aa9d -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

`GET /api/v1/health` y la pantalla Salud del sistema del panel muestran cómo va el sistema entero: lo que espera en
la bandeja de salida, qué tan atrasado va cada consumidor de eventos, en qué punto está cada proyección, y cada trabajo
de fondo, con cuándo se midió cada uno y un estado (ADR 116). Se ven con el permiso `events.view`; cada rol lo tiene,
y se le puede otorgar a un token. Esas cifras son conteos y edades de todas las organizaciones, y nombran las partes
del sistema: tópicos, consumidores, trabajos de fondo. Las invariantes que están al lado son las de la organización
activa, con `invariants.view`.

## Opciones consideradas

1. Dejarlas a la vista de cada rol, y de un token al que se le otorgue `events.view`.
2. Solo los propietarios y los administradores, y sus tokens.
3. Solo quien opera el sistema entero, por fuera de cualquier organización.

## Decisión

La opción 1.

- No llevan datos de ninguna organización: ningún monto, ningún nombre, ningún identificador de nada que tenga una
  organización. Una bandeja de salida que espera o un consumidor atrasado es lo que le explica a cualquiera que use el
  panel por qué un pago, un movimiento o un webhook todavía no aparece.
- El monitoreo de un cliente puede vigilarlas con un token, que solo tiene acceso a ellas cuando se le otorga, y nunca
  más de lo que tiene su creador (ADR 101).
- Lo que le dicen a alguien ajeno al sistema es su forma (sus tópicos, consumidores y trabajos de fondo, ya públicos
  en el repositorio) y su carga en conjunto: en una pila que comparten organizaciones de distintos dueños, más o menos
  qué tan ocupadas están las otras. Eso se acepta aquí, donde todas las organizaciones son de quien opera el producto.

Qué cambiaría esto: un despliegue que atienda organizaciones de distintos dueños, donde la carga del conjunto no es de
nadie más que de quien opera el producto. Entonces, la opción 3: un permiso de quien opera el producto, por fuera de
las organizaciones, y para cada organización solo los retrasos que tocan sus propios datos.

## Consecuencias

- Cada rol conserva la pantalla Salud del sistema; nada cambia en la API ni en el panel.
- Un token con `events.view` sirve para el monitoreo; uno que se filtra le dice a quien lo tenga la carga del sistema,
  no los datos de una organización.

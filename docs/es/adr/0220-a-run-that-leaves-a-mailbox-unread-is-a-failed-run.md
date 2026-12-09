# 220. Una corrida que deja un buzón sin leer es una corrida fallida

[English](../../adr/0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md) <!-- source: sha256 882a0109883e5987 -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

La salud del sistema juzga un trabajo de fondo por la observación de cada una de sus corridas: una corrida que termina
sin un error terminó bien, y una que termina con un error falló ([ADR 116](0116-the-health-of-the-system.md)). Un
trabajo está mal cuando ninguna corrida terminó bien durante un tiempo, o cuando lo que tiene pendiente espera
demasiado.

El trabajo de la conciliación lee cada 30 segundos el buzón del riel de cada organización inscrita
([ADR 90](0090-settlement-files-through-a-mailbox-one-effect-each.md)). Cuando el riel no respondía, su programa
cliente lo tomaba como una falta de respuesta y el trabajo seguía, como debe ser: la corrida siguiente lee otra vez el
buzón. Pero nada de eso llegaba a la observación de la corrida, así que cada corrida terminaba bien, y lo que el
trabajo tiene pendiente, los archivos guardados y sin conciliar, no crece mientras no puede llegar ningún archivo. Con
el riel ausente durante horas, la salud del sistema mostraba el trabajo como ok, el objetivo background-work no gastaba
nada y la alerta `ReconciliationNotRunning`
([ADR 212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)) seguía callada. El ensayo de las alertas
([ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)) lo encontró: el simulador se detuvo, y la
alerta nunca se disparó.

El intercambio de archivos con el banco no tiene este vacío: un lote que el banco no toma se queda sin enviar, y lo que
el trabajo tiene pendiente, los lotes sin enviar desde su corte, envejece hasta que el trabajo está mal.

## Opciones consideradas

1. Dejar las corridas como estaban, y que una alerta lea las mediciones que toman los programas cliente de las llamadas
   al riel.
2. Una corrida que no pudo leer el buzón de alguna organización inscrita, porque el riel no respondió o la lectura
   falló, termina con un error en su observación: es una corrida fallida.
3. Contar los buzones sin leer como algo que el trabajo tiene pendiente.

## Decisión

La opción 2. `MailboxService.pollAll` responde cuántos buzones no pudo leer, y el trabajo termina la observación de su
corrida con el error `MailboxesUnread` cuando hay alguno, después de leer todos los demás buzones. La salud del sistema
muestra la corrida como fallida, con ese tipo; cuando ninguna corrida termina bien dentro del umbral del trabajo, el
trabajo está mal, y el objetivo y la alerta salen del mismo cálculo que lee el panel
([ADR 218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)). Una prueba de los casos límite deja
sin respuesta el buzón de una organización durante una corrida, y exige la corrida fallida y, con la respuesta
siguiente, una corrida que terminó bien.

La opción 1 juzgaría la conciliación por una medición de llamadas HTTP, que el panel no lee. La opción 3 llamaría
trabajo en espera a lo que en realidad es trabajo que nadie pudo empezar.

## Consecuencias

- Mientras el riel no responde, la pantalla de salud del panel muestra la última falla del trabajo, `MailboxesUnread`,
  y pasado su umbral (10 minutos) el trabajo está mal; la guía de respuesta de `ReconciliationNotRunning` nombra ese
  caso.
- La traza de una corrida fallida lleva su error, así que el muestreo en el colector la conserva
  ([ADR 210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md)): una traza cada 30 segundos mientras
  el riel está ausente.
- Una organización cuyo buzón no se puede leer hace fallar cada corrida, aunque los buzones de las demás se hayan
  leído: el trabajo se juzga como un todo, como todos los trabajos.

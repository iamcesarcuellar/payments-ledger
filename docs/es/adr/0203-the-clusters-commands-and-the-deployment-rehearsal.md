# 203. Los comandos del clúster y el ensayo del despliegue

[English](../../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md) <!-- source: sha256 f6aaa3ce53aefdb6 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md); modificada por
  [ADR 217](0217-the-observability-inside-the-local-cluster.md),
  [ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md),
  [ADR 234](0234-the-commands-of-the-changes-of-version.md) y
  [ADR 268](0268-what-the-ci-runs-of-the-measures.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El entorno local (ADR 197) debe levantarse con un comando y desaparecer con otro, y todo lo que la pila de desarrollo
ofrece a través de `docker compose exec` (los datos de demostración, las invariantes, las operaciones de los eventos y
de los sellos) debe tener su equivalente en el clúster. Un pod que no puede arrancar se debe nombrar de inmediato: una
espera que agota su tiempo ante una imagen que falta, o ante una migración que falló, no dice nada durante minutos. Y
un despliegue que funcionó una vez en un portátil no dice nada del cambio siguiente: cada cambio debe pasar por el
mismo despliegue, desde cero hasta no dejar nada, en el CI.

## Opciones consideradas

1. Esperar con la espera propia de Helm y con `kubectl rollout status`, cada una hasta que se le acabe el tiempo.
2. Esperar preguntándole al clúster, a intervalos cortos, por lo que no está listo y por lo que no puede arrancar, y
   detenerse en la primera falla, nombrada.
3. En el CI, una acción publicada que crea un clúster de kind, y pasos propios después de ella.
4. En el CI, el mismo target de make que en un portátil, con las mismas herramientas y las mismas sumas de
   comprobación.
5. El ensayo solo en main, o una vez cada noche.

## Decisión

Las opciones 2 y 4, en cada cambio.

- **`make cluster-up`** (`deploy/cluster/up.sh`), que se niega mientras corre la pila de desarrollo (una pila a la
  vez), aplica el entorno y espera: mientras Terraform aplica, un vigilante (`deploy/cluster/wait.sh`) le pregunta al
  clúster cada dos segundos si se rechazó un pod (Pod Security, una cuota), si a uno le falta su imagen, un Secret o
  una clave, si uno no se queda arriba, o si falló un trabajo, y detiene Terraform en el primer caso, con el pod o el
  trabajo, el porqué y sus últimas líneas. Luego espera, de la misma forma, hasta que cada Deployment y cada
  StatefulSet tenga sus réplicas listas según sus sondas. Termina con las direcciones, la cuenta de usuario sintética
  y el tiempo que tardó. **`make cluster-down`** lo destruye con Terraform y comprueba que no quede nada: ningún
  contenedor, red, volumen ni contexto de kubeconfig.
- **Las operaciones** aceptan `ON=cluster` (`deploy/cluster/operate.sh`): lo que compose corre en un contenedor corre
  en el propio pod del clúster, a través de `kubectl exec`, con el mismo programa de la misma imagen. Una que actúa
  sobre la memoria de cada réplica (un simulacro, el estado de un consumidor) corre en cada una; una reconstrucción de
  la proyección corre solo donde su worker tiene una sola réplica, y si no, dice cómo escalarlo. Los datos de
  demostración se cargan a través de la entrada.
- **`make test-cluster`** (`deploy/test/cluster.sh`, [pruebas](../testing.md)) construye las imágenes, levanta el
  entorno con el comando de `make cluster-up`, corre cada comprobación aunque haya fallado una anterior, mata un pod
  de cada carga de trabajo y comprueba otra vez, guarda los registros de cada carga de trabajo y los comprueba
  (ADR 179), y destruye todo con el comando de `make cluster-down`, al final, también cuando una comprobación falló o
  la corrida se interrumpió. Falla cuando alguna comprobación falló, y las nombra.
- **En el CI** es un séptimo trabajo, *Deployment rehearsal on a local cluster*, que carga de la caché las imágenes
  fijadas y corre `make test-cluster` en el Docker del runner. Las herramientas vienen de los mismos archivos,
  cotejadas con las mismas sumas de comprobación (ADR 196); las acciones se fijan por commit; el trabajo lee el
  repositorio y nada más, y no tiene ningún secreto. Guarda los registros de las cargas de trabajo y los reportes por
  cinco días en cada ejecución que no se canceló, haya pasado o fallado. Corre al lado de los demás trabajos, y las
  reglas de main lo exigen como exigen los demás (ADR 150).

## Consecuencias

- Ningún cambio llega a main a menos que el chart se instale en un clúster nuevo, sus migraciones corran antes que sus
  servicios, cada carga de trabajo quede lista dentro de sus límites y las comprobaciones pasen.
- El ensayo muestra un nodo, un PostgreSQL y un Kafka en una máquina: no otro clúster, ni una nube, ni una carga.
- El trabajo del CI descarga la imagen del nodo en cada ejecución, y necesita la memoria de Docker para el clúster
  entero; tarda más o menos lo mismo que la pila de pruebas, al lado de la cual corre.
- Una comprobación que se agrega al ensayo es una función de `deploy/test/cluster.sh`, que corre igual en el portátil
  y en el CI.

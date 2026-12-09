# 192. Los secretos del chart, por referencia, y sus valores de ejemplo, solo locales

[English](../../adr/0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md) <!-- source: sha256 7845a24ecef1a5f0 -->

- Estado: aceptada
- Fecha: 3 de diciembre de 2026

## Contexto

Los servicios y los trabajos de migración reciben ocho secretos: la contraseña del administrador de la base de datos,
una contraseña por cada rol de servicio (ADR 176), las claves que cifran los secretos del libro mayor y del riel
(ADR 173, 174), el token de las operaciones del worker (ADR 178) y la antigua raíz de firma del riel, que los
trabajos necesitan solo mientras una base de datos conserve participantes inscritos antes de que cada uno tuviera
una clave propia (ADR 174). Compose les da valores de ejemplo que solo puede tener la pila local: en cualquier otro
lugar, el producto se niega a arrancar con ellos (ADR 160). Un chart también podría llevar esos valores, en sus
valores por defecto o en un archivo de ejemplo, y un valor que se le da a Helm queda en el release que Helm guarda en
el clúster, donde lo puede leer quien pueda leer ese release.

## Opciones consideradas

1. El chart crea los Secrets a partir de sus valores.
2. El chart recibe cada secreto por referencia a un Secret que ya existe: su nombre, y la clave dentro de él.
3. El chart los lee de un gestor de secretos externo a través de un operador de Kubernetes que exige.

## Decisión

La opción 2.

- **Solo por referencia.** `secrets.<secret>.name` y `secrets.<secret>.key` (con una clave por defecto) nombran un
  Secret del namespace del release; cada variable que lleva un secreto es un `secretKeyRef` hacia él. El chart no
  crea ningún Secret, y ninguno de sus valores tiene un secreto. El esquema exige cada nombre que necesita un
  despliegue: los del simulador y del riel, solo donde se despliega el simulador, y el de la antigua raíz de firma,
  nunca, ya que una base de datos nueva no necesita ninguna y un trabajo que la necesita falla y lo dice. Cómo llegan
  a existir esos Secrets (a mano, con un operador de secretos externos, con sealed secrets) es asunto del clúster:
  cualquiera sirve, siempre que el Secret tenga el nombre dado.
- **Cada contenedor recibe lo que usa.** Los trabajos reciben la contraseña del administrador y las de los roles
  (para ponerlas); cada servicio, la contraseña de su rol y las claves con las que cifra; el worker, su token de
  operaciones.
- **Ningún secreto por otra puerta.** El mapa `environment` de un servicio, para los parámetros que no tienen un
  valor propio, rechaza un nombre que termine en `PASSWORD`, `SECRET`, `KEY`, `KEYS` o `TOKEN`, y cualquier parámetro
  que el chart fije por sí mismo.
- **Ningún entorno local por defecto.** `environment` no tiene valor por defecto y es obligatorio: un despliegue dice
  dónde corre. `test`, el entorno propio de las pruebas, que también permite los ejemplos (ADR 160), se rechaza.
- **Los valores de ejemplo se quedan en local.** `deploy/chart/values-local.yaml`, para un clúster local, nombra
  Secrets cuyos nombres terminan en `-local-only`, la marca de los ejemplos de la pila local. El chart se niega a
  generarse con cualquier conjunto de valores que nombre un Secret así, salvo que `environment` sea `local`, y dice
  qué valores los nombran y qué hacer: fijar `environment=local` en un clúster local, o nombrar Secrets propios en
  cualquier otro lugar. El propio rechazo del producto a los secretos de ejemplo fuera de la pila local (ADR 160)
  sigue detrás de él.

## Consecuencias

- Los valores del chart y su release, tal como lo guarda Helm, no tienen ningún secreto; quien puede leer los Secrets
  del namespace puede leerlos, como con cualquier Secret.
- Un Secret que falta en el momento de la instalación impide que arranque el pod del trabajo de migración: la
  instalación falla en el tiempo límite de Helm o en el plazo del trabajo, y no arranca ningún servicio (ADR 191).
- Un clúster local tiene que crear los Secrets que los valores de ejemplo nombran, a partir de los ejemplos de la
  pila local.
- Rotar una contraseña o una clave es cambiar su Secret y hacer una actualización, cuyo trabajo de migración pone las
  contraseñas de los roles y vuelve a cifrar con la clave activa (ADR 173, 176). Una clave activa nueva es un valor,
  así que los pods de los servicios se reemplazan con ella; si solo cambia un Secret, los pods que ya están corriendo
  no lo ven, porque lo leen al arrancar, así que se reinician después de la actualización (`kubectl rollout restart`).

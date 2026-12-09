# 253. La nube se prueba sin una cuenta de AWS

[English](../../adr/0253-the-cloud-is-tested-without-an-account.md) <!-- source: sha256 0ad69e94955ea857 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md) y
  [ADR 197](0197-the-local-environment-described-in-terraform.md)
- Fecha: 6 de diciembre de 2026

## Contexto

El entorno de nube no se puede aplicar (ADR 240), y un código que nadie corre dice lo que uno quiera. Lo que promete
(cifrado, redes privadas, permisos mínimos, copias) se tiene que comprobar en cada cambio, sin cuenta de AWS, sin
credenciales y sin ninguna llamada a un servicio de AWS.

## Opciones consideradas

1. El formato y la validación, como el ADR 197 comprueba el local, y una revisión de sus parámetros: dicen que el código
   está bien escrito, no que hace lo que promete.
2. Un plan contra una cuenta de AWS, desde el CI: una cuenta de AWS, y una credencial en el CI.
3. Un emulador de la API de AWS: probaría lo que cree el emulador.
4. Las pruebas propias de Terraform con un proveedor simulado, y reglas que leen el plan que ellas generan.

## Decisión

La opción 4, junto a la opción 1.

- **Las pruebas** (`deploy/terraform/environments/aws/tests`) le piden a cada módulo, y al entorno entero, lo que
  promete, con los valores de los dos tamaños; y que se rechace lo que se debe rechazar. Terraform conoce los recursos
  del proveedor real y sus argumentos, e inventa lo que respondería AWS.
- **El chart recibe lo que pide**: una prueba lo genera con los valores que le da el entorno. Un valor que pide su
  esquema y que nadie da falla, y también un Secret o un ConfigMap que el chart lee y que nadie crea.
- **Las reglas** (`deploy/cloud/rules.mjs`) leen el plan del entorno entero, recurso por recurso. Una prueba dice lo que
  hace su módulo; una regla dice lo que nada puede hacer, tampoco en un módulo escrito mañana: ir sin sus tags, llevar un
  comodín, abrir un puerto que nadie anotó, tener una dirección pública, guardar algo sin cifrar o poner un secreto en el
  plan.
- **Muerden**: `make cloud-bites` quita cada protección en una copia del código, una a la vez, y falla a menos que falle
  la comprobación que la protege.
- **Sin cuenta de AWS, de verdad.** Las comprobaciones corren en un contenedor sin red, en el que Terraform recibe un
  entorno hecho desde cero. Buscan una credencial, un perfil o un secreto de una nube en cada archivo que corre el
  repositorio, entre ellos los flujos del CI, y fallan con el primero.
- **Trivy** revisa el entorno con los valores de los dos tamaños. Lo que encuentra y no se cambia está en
  `.trivyignore.yaml`, con su razón y el día en que se vuelve a mirar.
- **OpenTofu** valida una copia, como el ADR 197 lo pone a hacer con el entorno local. El proveedor de AWS ocupa 777 MB
  en disco (su versión 6.75.0), así que se guarda una sola vez: OpenTofu lee el que descargó Terraform, cuya suma de
  comprobación fija el lockfile de Terraform.

Todo está en `make lint`, salvo las mordidas, que se corren a mano.

## Consecuencias

- Lo que se prueba es lo que el código le pide a AWS. Que AWS lo aceptaría, cuánto tardaría y cuánto aguantaría, no:
  [la nube](../operations/cloud.md) lista lo que no se muestra.
- Un proveedor simulado acepta un valor que AWS rechazaría: una clase en la que una versión no corre, un nombre ya
  tomado.
- Una regla conoce los tipos de recurso que hay: uno nuevo puede necesitar una línea nueva en ella.
- Quien corre las comprobaciones por primera vez descarga el proveedor de su registry público. Después, nada de ellas
  necesita red.

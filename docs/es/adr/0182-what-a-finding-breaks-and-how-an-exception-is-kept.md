# 182. Lo que un hallazgo hace fallar, y cómo se lleva una excepción

[English](../../adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) <!-- source: sha256 d393b6bbc7ee8d87 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) y
  [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)
- Fecha: 2 de diciembre de 2026

## Contexto

`make audit` (ADR 150) fallaba por una vulnerabilidad conocida de gravedad alta o crítica solo cuando había una versión
corregida publicada: una sin corrección ni siquiera aparecía en la lista. Las licencias que aceptaba decían por qué,
pero no hasta cuándo, y las excepciones de los contenedores (ADR 177) y del escaneo de la pila (ADR 183) tampoco
tenían fecha. Las alertas de Dependabot y las del code scanning de GitHub se leían a mano, de vez en cuando.

## Opciones consideradas

1. Fallar por lo que tiene corrección; dejarles el resto a las alertas de Dependabot.
2. Fallar por cada hallazgo de gravedad alta o crítica, con corrección o sin ella; dejar pasar una excepción solo con
   su razón y una fecha de revisión, después de la cual vuelve a fallar.

## Decisión

La opción 2.

- **Qué hace fallar el CI.** Una vulnerabilidad conocida de gravedad alta o crítica en una dependencia del backend o
  del panel, o en un paquete de cualquiera de las cuatro imágenes que entrega el proyecto, haya o no una versión
  corregida; una licencia de las categorías prohibidas o restringidas; un secreto en el historial o en los archivos.
  Las gravedades media y baja no lo hacen fallar: GitHub las lista, como alertas de Dependabot, y se leen con cada
  ronda de actualizaciones.
- **Cómo termina un hallazgo.** Corregido, actualizando lo que lo trae, a mano con los gestores de paquetes (nunca
  desde las ramas de Dependabot). O exceptuado: en `.trivyignore.yaml`, con un `statement` que dice por qué no llega al
  producto o por qué debe esperar, y un `expired_at`, su fecha de revisión: como mucho tres meses adelante para una
  vulnerabilidad, un año para una licencia. Desde esa fecha Trivy vuelve a contar el hallazgo, y la comprobación propia
  que la auditoría hace del archivo falla con cualquier excepción cuya fecha ya pasó, así que la revisión se vuelve
  forzosa. Lo que se permite en la búsqueda de secretos, en `.gitleaks.toml`, nunca es un secreto, y cada entrada dice
  por qué.
- **Las otras excepciones.** Un contenedor que conserva los valores por defecto de su imagen (ADR 177) y una alerta
  que acepta el escaneo pasivo de la pila (ADR 183) también llevan una razón y una fecha de revisión, como mucho un año
  adelante: la prueba de los contenedores y `make audit` fallan en cuanto pasa una fecha. Una actualización de versión
  aplazada en la configuración de Dependabot dice en su comentario por qué y a más tardar cuándo se revisa, y
  `make audit` también falla en cuanto pasa esa fecha.
- **Las alertas en GitHub.** Cada alerta abierta se corrige o se explica cuando se lee: un falso positivo se descarta
  con su razón, en GitHub, donde vive la alerta.

## Consecuencias

- Una vulnerabilidad alta o crítica sin corrección en una imagen base detiene el CI hasta que se corrige en su origen,
  se cambia la imagen o la excepción dice por qué y hasta cuándo.
- Una fecha de revisión pasa sola: el CI se pone en rojo ese día sin que nada más cambie, y quien revisa mueve la
  fecha o quita la excepción.
- `docs/testing.md` y el modelo de amenazas dicen cuál es la política.

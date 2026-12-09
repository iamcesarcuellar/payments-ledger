# 177. Los contenedores corren sin privilegios, en sistemas de archivos de solo lectura

[English](../../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md) <!-- source: sha256 d165066d6b20027c -->

- Estado: aceptada; modificada por [ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md),
  [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md) y
  [ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Las imágenes de los servicios ya corrían con usuarios propios, pero las pilas dejaban cada contenedor con los
valores por defecto de Docker: un sistema de archivos con escritura, las capacidades por defecto, el derecho a
ganar privilegios por medio de un programa que los tiene, y ningún tope de procesos. Un defecto en un servicio
podía escribir programas en el sistema de archivos de su imagen, subir sus privilegios o agotar los procesos del
host.

## Opciones consideradas

1. Conservar los valores por defecto y confiar en los usuarios de las imágenes.
2. Cada servicio del producto, en la pila de desarrollo y en la pila de pruebas: un usuario sin privilegios
   nombrado en `compose.yaml`, un sistema de archivos de solo lectura con un espacio temporal propio, ninguna
   capacidad, ningún privilegio nuevo y un tope de 512 procesos; lo que no puede correr así, nombrado con su
   motivo.

## Decisión

La opción 2, para PostgreSQL, Kafka, los dos trabajos de migración, la API, el worker, el simulador, el servidor
web del panel y el cargador de los datos de demostración.

- **Usuarios.** Los servicios Java y los trabajos corren como 10001, el servidor web como 101, PostgreSQL como
  el usuario 70 de su imagen, que es dueño de sus datos, y Kafka como el usuario 1000 de su imagen; el cargador
  de la demostración, como el usuario de Node.
- **Espacio temporal.** Cada uno tiene un `tmpfs` para lo que escribe aparte de sus datos: `/tmp` para las JVM,
  Tomcat y el servidor web; la carpeta del socket de PostgreSQL; la carpeta donde la imagen de Kafka escribe sus
  parámetros finales al arrancar. Un `tmpfs` toma el modo de la carpeta que cubre, pero no su dueño, así que el
  de Kafka se le asigna a su usuario. Los datos se quedan en sus volúmenes.
- **Registros solo en la consola.** La imagen de Kafka también escribe sus registros en archivos propios, que
  rota cada hora y nunca borra, y el registro de su recolector de basura: en un `tmpfs` ocuparían su
  memoria. Su configuración de registros se reemplaza por una que escribe solo en la consola
  (`deploy/kafka/log4j2.yaml`, los niveles de la imagen, y solo las advertencias de los loggers que la imagen
  guardaba en archivos), y el registro de su recolector no se escribe.
- **Puertos.** Solo la API, el panel, el simulador y la herramienta de observabilidad publican un puerto, en
  127.0.0.1; ningún servicio que guarda datos publica uno.
- **Excepciones.** El contenedor de observabilidad conserva los valores por defecto de su imagen: su imagen todo
  en uno arranca sus programas como root y escribe dentro de sus propias carpetas; es una herramienta de
  desarrollo detrás de su propio perfil, nunca parte de una pila de pruebas, y se baja al final de cada sesión.
  Los contenedores de las pruebas y de las comprobaciones son herramientas, no servicios del producto: corren
  como el usuario del host, la mayoría sin red y con el repositorio en solo lectura.

## Consecuencias

- Una prueba lee `compose.yaml` como lo hace Docker, con las anclas incluidas, y falla cuando un servicio del
  producto pierde una de estas reglas, publica un puerto en otro lugar que no sea 127.0.0.1, se conecta a la base
  de datos con un rol que no es el suyo, monta el socket de Docker, corre en modo privilegiado o se reinicia
  solo.
- Un servicio que debe escribir en un lugar nuevo necesita un `tmpfs` o un volumen para eso: la pila lo muestra
  de inmediato, como una escritura rechazada. La prueba del archivo no puede verlo; las pilas que arrancan los
  contenedores sí: `make up`, `make test-stack` y `make test-web` se detienen ante un servicio que no puede
  arrancar.
- Las reglas de red entre los contenedores, TLS y la firma de las imágenes le corresponden a la infraestructura
  (las políticas de red del clúster), no a esta versión.

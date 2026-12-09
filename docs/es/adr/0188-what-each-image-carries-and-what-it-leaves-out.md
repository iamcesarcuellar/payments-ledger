# 188. Lo que lleva cada imagen, y lo que deja por fuera

[English](../../adr/0188-what-each-image-carries-and-what-it-leaves-out.md) <!-- source: sha256 c8260f4592d229bf -->

- Estado: aceptada; modifica [ADR 10](0010-container-images.md) y [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md); modificada por [ADR 221](0221-a-services-heap-takes-half-of-its-containers-memory.md)
- Fecha: 3 de diciembre de 2026

## Contexto

Las imágenes de Java corrían sobre el JRE de Temurin sobre Alpine, y la del panel sobre la imagen Alpine de nginx:
cada una llevaba un shell, las herramientas de BusyBox, el gestor de paquetes y su base de datos y, en las de Java, un
runtime completo con sus herramientas. Nada de eso le sirve a un servicio en marcha; todo eso lo encuentra una
auditoría, y una parte le ayuda a quien entra a un contenedor. Los servicios arrancan por medio de un shell
(`sh -c 'exec java $JAVA_OPTS …'`), las comprobaciones de salud de compose llaman a `wget` por medio de él, y las
operaciones del Makefile corren `wget` dentro del contenedor del worker. Nada ataba la imagen con la que corrió una
prueba a la imagen que corre después, y las imágenes no decían nada de dónde venían.

## Opciones consideradas

1. Conservar las imágenes de runtime publicadas, quitando el gestor de paquetes en una última capa.
2. Construir cada imagen desde una vacía (`FROM scratch`), copiando de su base fijada solo lo que corre el servicio.
3. Una base distroless de otro proveedor.

## Decisión

La opción 2.

- **Las imágenes de Java** (`backend/Dockerfile`) llevan la librería de C y los archivos que nombran la distribución,
  tomados de la imagen fijada del JDK, con su base de datos de paquetes reducida a esos dos paquetes, para que el
  inventario y la auditoría vean lo que lleva la imagen; un runtime de Java hecho con `jlink` a partir de los módulos
  que usan los tres servicios (la construcción falla y nombra un módulo que un servicio usa y que al runtime le falta),
  solo con su lanzador y con los archivos de datos de clases de la JVM de los servicios y de la de las herramientas; y
  el servicio en las capas de Spring Boot (`backend/layers.xml`). Sin shell, sin gestor de paquetes, sin compilador,
  sin las herramientas del JDK.
- **Lo que hacía el shell, hecho sin él.** La JVM es el primer proceso del contenedor: el entrypoint es `java` con
  sus opciones (el heap en el 60 % del límite de memoria del contenedor, una salida cuando se queda sin memoria,
  UTC). La señal de detención le llega a ella, y Spring Boot deja de tomar solicitudes,
  termina las que están en curso y cierra (`server.shutdown:
  graceful`, 30 segundos como mucho). Dos clases pequeñas de la imagen, que corre el mismo runtime con un heap
  pequeño, reemplazan a `wget`: `Probe`, la comprobación de salud de compose, que le pregunta al servicio si está
  preparado, y `WorkerOperation`, el programa cliente de las operaciones del worker, que lee el token de operaciones
  del worker de su propio entorno (ADR 178).
- **La imagen del panel** (`web/Dockerfile`) lleva nginx, las librerías que enlaza y los archivos que nombran la
  distribución, con la base de datos de paquetes reducida a esos; su configuración, completa en la imagen, donde las
  direcciones de la API y del simulador son archivos propios (`conf.d`) que el chart reemplaza; el panel compilado; y
  el `package.json` y los archivos de licencia de cada paquete que pueda llevar el bundle, bajo
  `/usr/share/licenses/web`, para que sus avisos viajen con su código y el inventario encuentre cada uno. nginx se
  detiene con `SIGQUIT`, su propia detención ordenada.
- **Usuarios.** Las imágenes de Java corren como 10001 y la del panel como 10101 (era 101): las dos por encima de
  10000, para que ninguna sea, por su número, un usuario de la tabla propia de un host, y así el host y cualquier
  orquestador las resuelvan igual (ADR 177).
- **Capas.** Un cambio del código reconstruye solo las últimas capas: las dependencias se resuelven solo a partir de
  los archivos `pom.xml` y del lockfile, antes de copiar el código fuente, y el jar de cada servicio se copia como sus
  capas (dependencias, el cargador de Spring Boot, dependencias snapshot, las herramientas, la aplicación). Sin
  montajes de caché y sin heredocs: los Dockerfiles se construyen igual con el constructor propio del motor y con el
  clásico.
- **Etiquetas.** Cada imagen lleva las etiquetas OCI de su título, descripción, fuente, URL, licencia (MIT), versión y
  commit, con el commit marcado `-dirty` cuando el árbol de trabajo tiene cambios sin commit. Ningún nombre ni
  dirección de una persona.
- **La imagen probada es la imagen que corre.** `make test-stack` y `make test-web` guardan el identificador de cada
  imagen justo después de construirla y comprueban que cada contenedor de la pila de pruebas corre esa misma imagen,
  al principio y al final (`deploy/test/same-images.sh`); un contenedor que quedó de otra construcción hace fallar la
  corrida.

## Consecuencias

- No hay shell que abrir en un contenedor. Para mirar dentro de uno está `docker cp`, o un contenedor de un solo uso
  en su red; un volcado de hilos de Java es la respuesta de la JVM a `SIGQUIT`, en su salida.
- Los tamaños, según los midió `docker image inspect` el 3 de diciembre de 2026 (antes → después): api 343 075 176 →
  247 588 673 bytes y 11 → 7 capas; worker 341 419 543 → 246 112 866; simulador 276 189 094 → 180 882 417; panel
  28 681 336 → 11 800 112 bytes y 10 → 5 capas.
- Un servicio que empieza a usar un módulo del runtime que la imagen no tiene falla en su construcción, no en su
  arranque.
- Un cambio de un `pom.xml` o del lockfile vuelve a descargar las dependencias: no hay caché compartida entre
  construcciones aparte de las capas.

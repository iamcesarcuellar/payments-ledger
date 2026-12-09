# 216. La observabilidad configurada desde el repositorio, y en la pila de pruebas

[English](../../adr/0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md) <!-- source: sha256 3bb4e9af11186875 -->

- Estado: aceptada; modifica [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md) y
  [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)
- Fecha: 4 de diciembre de 2026

## Contexto

El contenedor de observabilidad (`grafana/otel-lgtm`: un colector de OpenTelemetry, Prometheus, Tempo, Loki y Grafana
en una sola imagen) corría con los parámetros propios de su imagen, detrás de su propio perfil, y nunca fue parte de
una pila de pruebas (ADR 177). Los objetivos, los tableros y las alertas ahora viven como código (ADR 209, 211, 212);
significan algo solo si el contenedor los corre como los escribe el repositorio, guarda sus datos dentro de un límite,
y si las comprobaciones que los prueban corren contra la pila de pruebas, donde las pruebas manejan el producto.

## Opciones consideradas

1. Conservar los valores predeterminados de la imagen, y agregar a mano los archivos del repositorio cuando haga falta.
2. Montar los parámetros del repositorio en la misma imagen, agregar un Alertmanager a su lado, guardar sus datos en un
   volumen del proyecto con un plazo de conservación, y darle a la pila de pruebas un contenedor propio con los mismos
   parámetros.
3. Contenedores separados para cada programa (colector, Prometheus, Tempo, Loki, Grafana).

## Decisión

La opción 2.

- **Parámetros desde el repositorio**, montados como solo lectura (`deploy/observability`): los del colector (sus
  receptores, su limitador de memoria, su muestreo de cola, ADR 210, y el receptor de webhooks de las alertas,
  ADR 214), los de Prometheus (sus reglas y las ventanas de los objetivos), los de Tempo y Loki (su conservación, sus
  carpetas dentro del volumen, los topes de Tempo), y el aprovisionamiento y los tableros de Grafana. Grafana deja que
  cualquiera mire y explore, y no guarda nada; no le pide nada a internet (ningún plugin, ninguna actualización,
  ninguna noticia, ningún reporte de uso).
- **Ningún programa reporta su uso.** Tempo, Loki y Pyroscope (que la imagen siempre arranca, y que nada aquí usa)
  envían cada uno un reporte anónimo de su uso a quien los desarrolla, salvo que se les diga que no: Tempo y Loki, por
  sus parámetros; Pyroscope, por su interruptor en el entorno del contenedor. Una prueba lee los tres y el de Grafana,
  y `make test-alert-rules` arranca Tempo con sus parámetros y lee de vuelta la configuración con la que corre.
- **Sus datos**, en el volumen del proyecto `observability-data`, acotados por la conservación de cada programa: las
  métricas, 30 días y nunca más de 1 GB; las trazas, 3 días; los registros, 7. Pyroscope no guarda nada: escribía en
  el volumen perfiles de sí mismo, 73 MB en un día de sesiones, y un segundo interruptor lo detiene (su propia
  conservación, 31 días, se queda como está). `make obs-down` detiene el contenedor y conserva el volumen; `make clean`
  lo elimina con los demás volúmenes del proyecto.
- **Su memoria**, limitada a 2 GB, como la de todo contenedor del proyecto (ADR 177), y compartida por seis programas.
  Con 1,5 GB, bajo la carga del caos de la pila de pruebas, Tempo con sus propios valores predeterminados (hasta 250 MB
  de trazas abiertas y 30 MB por segundo recibidos, con su heap libre para duplicarse) llevó el contenedor a su
  límite, y lo mataron. En su lugar, cada programa tiene un tope, para que rechace datos antes de que maten el
  contenedor: el colector, con su limitador de memoria; Tempo, con su heap mantenido cerca de una quinta parte del
  límite del contenedor, como mucho 64 MB de trazas abiertas y 15 MB por segundo recibidos; Loki, con sus límites
  predeterminados de lo que recibe; Prometheus, con el tope de series (ADR 207). Con esos topes, bajo el mismo caos,
  el contenedor llegó a 1,41 GB de los 1,5 GB que tenía entonces, con Tempo rechazando lo que no podía contener:
  demasiado cerca de su límite. Con 2 GB llegó a 1,68 GB, como lo cuenta Docker, con los archivos que leen sus
  programas guardados en la caché del kernel.
- **Un Alertmanager** a su lado (`prom/alertmanager`), asegurado como los servicios del producto (sin root, con la raíz
  de solo lectura, sin capacidades), que enruta cada notificación al receptor de prueba local (ADR 214).
- **En la pila de pruebas**, `stack-observability` y `stack-alertmanager`: las mismas imágenes y los mismos parámetros,
  más la copia que hace el colector de todo lo que recibe, para la comprobación de la telemetría (ADR 215). Cada
  servicio de la pila exporta hacia él, las pruebas lo leen (la traza, las series, los tableros), y no conserva nada
  después de la corrida. `make
  test-alerts` le da las ventanas del ensayo (ADR 213).
- `make up` sigue sin arrancar ninguna observabilidad: `make obs-up` la arranca y enciende la exportación de los
  servicios, y `make obs-down` apaga las dos.

Esto modifica la excepción del ADR 177: el contenedor de observabilidad sigue siendo una herramienta detrás de su
propio perfil que conserva el usuario de su imagen, pero ahora es parte de la pila de pruebas, donde recibe la
telemetría de la pila.

La opción 1 deja los tableros y las reglas fuera de lo que corre. La opción 3 multiplica los contenedores y las
imágenes que hay que fijar, para una herramienta local.

## Consecuencias

- La observabilidad de la pila de desarrollo muestra los mismos tableros y las mismas alertas que comprueba la pila de
  pruebas del CI.
- La pila de pruebas también necesita la imagen de observabilidad: su primera corrida en una máquina la descarga.
- El trabajo del CI de la pila completa la corre, y su tiempo se reporta con cada cambio.
- Cada servicio de la pila de pruebas ahora exporta su telemetría, y por eso la lleva en su memoria. Bajo el caos, el
  simulador, con 512 MB, llegó a su límite y este lo mató: tiene 768 MB, como la API y los workers, en compose y en el
  chart.

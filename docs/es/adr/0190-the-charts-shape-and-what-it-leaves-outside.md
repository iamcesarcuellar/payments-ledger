# 190. La forma del chart, y lo que deja afuera

[English](../../adr/0190-the-charts-shape-and-what-it-leaves-outside.md) <!-- source: sha256 8ec932612ca66df5 -->

- Estado: aceptada; modifica [ADR 47](0047-panel-and-simulator.md); modificada por [ADR 225](0225-versions-change-blue-green-not-by-percentages.md) y [ADR 238](0238-kafka-over-tls-with-a-user-by-configuration.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El producto corre en un portátil con compose (ADR 1, 10). Para correrlo en un clúster de Kubernetes necesita sus
manifiestos: los mismos servicios, con los mismos roles, secretos y límites que les da compose
(ADR 176, 173, 174, 177, 178), las migraciones como un paso antes de ellos (ADR 191), y nada que sea del clúster o de
quien lo opera. El chart se escribe y se valida sin un clúster (ADR 193); un clúster local viene después.

## Opciones consideradas

1. Manifiestos simples, con un overlay por entorno (Kustomize).
2. Un chart de Helm del producto, con sus valores comprobados por un esquema.
3. Un chart que también trae PostgreSQL y Kafka, como dependencias de otros charts.

## Decisión

La opción 2: un chart, `deploy/chart`. Los hooks de Helm llevan las migraciones como un paso propio, los valores
tienen un esquema que rechaza uno equivocado por su nombre, y un solo chart sirve a un clúster local y a cualquier
otro, que se distinguen por un valor obligatorio.

- **Lo que despliega.** La API (un Deployment, su Service en el 8080 y un presupuesto de interrupciones); el worker,
  como un Deployment, o uno por cada grupo de sus consumidores (`worker.groups`, cada uno con su presupuesto de
  interrupciones), como los separa la pila de pruebas de compose (ADR 144); el servidor web del panel (un Deployment,
  su Service, un presupuesto de interrupciones y un ConfigMap con sus dos archivos de `conf.d`, que nombran el
  Service de la API por su nombre completo y el servicio DNS del clúster); y, solo con `simulator.enabled`, el riel y
  el banco simulados, una instancia, anotada como una demostración con datos sintéticos que no se conecta a ningún
  riel ni banco reales. Cada uno con su cuenta de servicio, sus políticas de red y los trabajos de migración antes de
  ellos (ADR 191).
- **Lo que deja afuera.** PostgreSQL y Kafka: el chart recibe dónde están (`database.url`, `kafka.*`). Un PostgreSQL
  en un pod necesita un `/dev/shm` en memoria para sus consultas en paralelo, como el que compose le da al local.
  Ningún Secret (ADR 192), ni Ingress ni TLS, ni escalador automático, ni colector de telemetría, ni otro chart.
- **Sondas.** Los servicios de Java: una sonda de arranque que mira si están vivos, con dos minutos, como se los da
  compose; una sonda de vida que no les pregunta nada a sus dependencias, para que una base de datos ausente nunca
  los reinicie; y una sonda de preparación que le pregunta a la base de datos (y a Kafka, en el caso del worker), que
  saca un pod de su Service mientras no están. El servidor web del panel: su propia salud (`/healthz`) para las tres;
  su preparación no sigue a la de la API, ya que sirve los archivos del panel desde su imagen y le pregunta a la API
  en cada solicitud, donde la propia preparación de la API ya decide qué pod de la API responde.
- **Detención.** Un pod de Java sale de los endpoints de su Service, diez segundos después recibe su señal de
  detención, y la fase de detención ordenada de Spring Boot tiene treinta segundos para terminar lo que está
  corriendo; su periodo de gracia es de cincuenta. Las imágenes no tienen shell (ADR 188): los diez segundos son la
  acción `sleep` propia del kubelet, y por eso el chart pide Kubernetes 1.34 o posterior. El servidor web del panel
  espera cinco segundos y se detiene con `SIGQUIT`.
- **Recursos y seguridad.** Cada contenedor tiene sus solicitudes y sus límites (la solicitud de memoria igual a su
  límite, como lo fija compose) y el contexto de seguridad de compose (ADR 177): el usuario de su imagen, una raíz de
  solo lectura con un `/tmp` en memoria de tamaño acotado, ninguna capacidad, ningún escalamiento de privilegios y el
  perfil de llamadas al sistema por defecto del runtime. El límite de procesos por contenedor de compose
  (`pids_limit`) no tiene campo en un pod: es el `podPidsLimit` del kubelet.
- **Más de una réplica.** Dos réplicas de la API y del panel por defecto, repartidas entre los nodos hasta donde haya
  nodos, y un presupuesto de interrupciones de un pod no disponible para cada carga de trabajo. Varias instancias de
  la API publican la misma bandeja de salida (ADR 74) y varios workers de un grupo comparten un grupo de consumidores
  (ADR 144), como los corre la pila de pruebas de compose; en un clúster, esto es configuración que ningún clúster ha
  puesto a prueba todavía.
- **Red.** Cada pod del release rechaza todo el tráfico, de entrada y de salida, salvo el que abren sus políticas: el
  panel recibe tráfico solo de `networkPolicy.webFrom`; la API, del panel, del simulador y de
  `networkPolicy.apiFrom`; el worker, de nadie; el simulador, de la API, del worker y del panel. Hacia afuera: el
  servicio DNS; la base de datos, Kafka y el colector de la telemetría donde `networkPolicy` los nombra; el riel (el
  simulador, o los pares nombrados); y, para los webhooks del worker, solo direcciones públicas, en los puertos
  nombrados (el ADR 170 rechaza el resto dentro del producto). Ninguna cuenta de servicio monta las credenciales del
  clúster: ningún pod le pide nada a la API del clúster.
- **Valores.** Sus nombres siguen los de compose: los parámetros que compose nombra por variable de entorno son los
  que el chart fija a partir de sus valores; el mapa `environment` de un servicio recibe cualquier otro con el nombre
  de compose y rechaza uno que termine como el nombre de un secreto o uno que el chart fije por sí mismo.
  `docs/operations/chart.md` los pone lado a lado. Cada imagen se nombra por su tag y, opcionalmente, por su digest
  (`images.<image>.digest`), que entonces decide qué corre.

Lo que deja listo, sin construirlo:

- **Una entrada con TLS.** Un Ingress o un Gateway delante del Service del panel. El proxy en el que confía la API
  para la dirección del programa cliente es un valor (`api.trustedProxies`, ADR 161), como lo es el parámetro de TLS
  de las cookies (`api.secureCookies`, encendido por defecto, ADR 158); el servidor web del panel tomaría de la
  entrada la dirección del programa cliente, como se la reenvía a la API.
- **Métricas y trazas.** Salen por OTLP, como en la pila local: `telemetry.enabled` y `telemetry.otlpEndpoint`,
  con la dirección del colector en `networkPolicy.telemetry`.
- **Dos versiones a la vez, con el paso del tráfico de una a otra.** Dos releases del chart lado a lado, cada uno con
  sus propios Services, y ese paso en la ruta de la entrada; las migraciones de la versión más nueva tienen que dejar
  una base de datos sobre la que todavía corra la más antigua.

## Consecuencias

- El chart dice solo lo que está validado sin un clúster (ADR 193); instalarlo en un clúster todavía está por hacer.
- Un clúster cuyo plugin de red no hace cumplir las políticas de red corre los pods sin esa frontera; nada en el
  chart puede notarlo.
- Quien opera el clúster trae PostgreSQL, Kafka, los Secrets, la entrada y el colector de la telemetría.

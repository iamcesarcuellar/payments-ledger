# 9. Telemetría con el soporte de Spring Boot para OpenTelemetry, exportada solo cuando corre un colector

[English](../../adr/0009-telemetry.md) <!-- source: sha256 46e27dfabf0ef7e9 -->

- Estado: aceptada; modificada por [ADR 210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Cada servicio debe emitir trazas que sigan una solicitud hasta la base de datos, métricas del servicio y registros
JSON que lleven el identificador de la traza, todo sin datos sensibles. El colector (un solo contenedor Grafana
LGTM) es opcional en un portátil: cuando no está corriendo, los servicios no deben llenar sus registros con fallas
de exportación.

## Opciones consideradas

1. El agente Java de OpenTelemetry, acoplado a cada JVM.
2. El starter de Spring Boot del proyecto OpenTelemetry.
3. El starter de OpenTelemetry propio de Spring Boot (observaciones de Micrometer conectadas al SDK de
   OpenTelemetry, OTLP sobre HTTP), con datasource-micrometer para los spans de JDBC y el appender de Logback de
   OpenTelemetry para los registros.

## Decisión

La opción 3. Las observaciones siguen las convenciones semánticas de OpenTelemetry; cada traza se muestrea
localmente; los spans de JDBC llevan el texto del SQL, pero nunca los valores de sus parámetros; las sondas de
salud no generan trazas. Los registros son un objeto JSON de ECS por línea, con `traceId` y `spanId`. La
exportación de trazas, métricas y registros depende de un solo interruptor, `TELEMETRY_EXPORT_ENABLED`, que
`make obs-up` enciende y `make obs-down` apaga junto con el colector.

## Consecuencias

- No hay un agente que descargar ni que mantener compatible con cada versión de la JVM; el arranque sigue siendo
  rápido.
- La instrumentación cubre lo que Spring observa (HTTP, JDBC a través del proxy, Kafka más adelante); cualquier
  otra cosa necesita una observación explícita.
- Encender o apagar el colector vuelve a crear los contenedores de Java, para que tomen el valor del interruptor.
- El interruptor enciende y apaga los exportadores, nunca el trazado mismo: los spans se siguen creando, y su
  contexto sigue cruzando HTTP y Kafka, cuando nada los recoge. El parámetro general de exportación de trazas de
  Spring Boot también apaga la propagación, así que ese parámetro se queda encendido y solo el exportador OTLP
  obedece al interruptor.

# 248. La observabilidad en la nube es la misma

[English](../../adr/0248-the-observability-in-the-cloud-is-the-same.md) <!-- source: sha256 8eec16d02bf383f2 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Los tableros, las reglas, los objetivos y las alertas son código de este repositorio, para Prometheus, Tempo, Loki y
Grafana, todos en un contenedor (ADR 216) que también corre dentro del clúster local (ADR 217). Los cambios de versión
le preguntan a su Prometheus si una versión nueva puede servir (ADR 228): sin él no hay azul-verde.

## Opciones consideradas

1. La de AWS: CloudWatch para los registros y las métricas, sus trazas, sus alarmas. Los tableros y las reglas se
   escribirían otra vez, en otro lenguaje, y los análisis con ellos.
2. Prometheus y Grafana administrados por AWS: las reglas servirían, las trazas y los registros no, y cada uno se paga
   por lo que recibe.
3. Un servicio de un tercero, con una cuenta en ese servicio.
4. El mismo contenedor, dentro del clúster, con el mismo módulo.

## Decisión

La opción 4 para lo que dice el producto. Lo que los servicios de AWS dicen de sí mismos (el plano de control con su
auditoría, la base de datos, Kafka, la red y el balanceador de carga) va a CloudWatch y a un bucket, cifrado, durante
tantos días como diga `log_days`.

## Consecuencias

- Los tableros, las reglas y los análisis son los que prueba el portátil.
- Es un solo pod, con sus datos dentro: si se va el nodo, se va su historial. Mientras no está, ningún cambio de versión
  se juzga bueno, y el producto sigue.
- A nadie se le avisa de una alerta: las notificaciones van a un receptor de prueba dentro del pod (ADR 214). Quien
  despliega nombra uno real ([alertas](../operations/alerts.md)).
- A Grafana se llega desde la máquina de quien opera el producto, por un port-forward, como en el clúster local: nadie
  más puede abrirlo.
- Las máquinas de la base de datos y de Kafka no están en esos tableros: sus cifras están en CloudWatch.

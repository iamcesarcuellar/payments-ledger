# Los documentos

[English](../README.md) <!-- source: sha256 04eb13a584a307c4 -->

Qué hay para leer, según lo que viniste a buscar. [La portada](../../README.es.md) resume el producto.

## Para evaluarlo

| Documento | Qué responde |
| --- | --- |
| [La versión 1.0.0](releases/1.0.0.md) | Qué trae la primera versión, qué midió, y qué no es |
| [Lo que hace el producto](product.md) | Qué corre hoy, área por área, y dónde están los límites |
| [Un paseo por el panel](panel.md) | Cómo se ve, en imágenes |
| [Arquitectura](architecture.md) | De qué está hecho, en diagramas, la mayoría de los cuales salen del código |
| [Lo que se simula](simulators.md) | Qué son el riel y el banco, y qué no son |
| [Qué garantiza la base de datos](guarantees.md) | Las reglas que la base de datos hace cumplir por sí misma, cada una con una prueba que intenta romperla |
| [Pruebas](testing.md) | Cómo se prueba cada cosa, qué puede afirmar cada conjunto de pruebas, y cuánto del código ejecutan |
| [El producto, medido](performance/README.md) | Cuánto tarda en responder, qué usa y qué cede primero; y [lo que toma cada JVM](performance/jvm.md) |
| [Caos](operations/chaos.md) | Qué pasa cuando una pieza muere |
| [Seguridad](security/README.md) | Qué hay, qué no hay, el modelo de amenazas y los controles con sus pruebas |
| [Hoja de ruta](roadmap.md) | Lo que no hace, y lo que haría falta |
| [Glosario](glossary.md) | Qué significa cada palabra del producto, y su nombre en el código |

## Para usar su API

| Documento | Qué responde |
| --- | --- |
| [La pila local](local-stack.md) | Cómo tener una a la cual llamar, con sus datos de demostración |
| [Guía de la API](api/README.md) | El inicio de sesión, los tokens, los permisos de cada rol, los montos, la idempotencia, las páginas y los errores, con ejemplos que se ejecutan tal como están escritos |
| [Referencia de la API](api/reference/README.md) | Cada operación: qué hace, quién puede llamarla, sus campos, sus errores y un ejemplo grabado de una llamada |
| [openapi.json](api/openapi.json) | Cada operación, con sus campos |
| [Problemas](api/problems.md) | Cada tipo de error que documenta la API, y qué significa |
| [Cambios declarados](api/declared-changes.md) | Lo que cambió en la API de una forma que podría romperle algo a quien la usa |
| [Eventos](events/README.md) | Cada evento con su cuerpo, sus tópicos, claves y orden |
| [Webhooks](events/webhooks.md) | Cómo llegan, y cómo verificar uno |
| [Conciliación](reconciliation.md) | El archivo de liquidación, los cinco tipos de diferencia y el cuadre de la conciliación |

## Para operarlo

| Documento | Qué responde |
| --- | --- |
| [La pila local](local-stack.md) | El producto en una máquina: qué abrir, sus datos de demostración y cómo operarlo |
| [Comandos](commands.md) | Cada comando que lista `make help`, según lo que quieras hacer |
| [Configuración](operations/configuration.md) | Las variables de entorno que leen los servicios, con sus valores por defecto |
| [Trabajos de fondo](operations/jobs.md) | Lo que corre por sí solo, cada cuánto, y qué pasa cuando falla |
| [Un paseo por el panel](panel.md) | Para qué sirve cada pantalla |
| [El clúster local](operations/cluster.md) | El producto en Kubernetes, desde crear el clúster hasta destruirlo |
| [El chart](operations/chart.md) | Qué instala, y qué hace cada valor |
| [Cambios de versión](operations/versions.md) | Cómo una versión nueva toma el tráfico, y qué hacer cuando no lo toma |
| [Las imágenes](operations/images.md) | Cómo se construyen, se parchean, se inventarían y se publican |
| [Observabilidad](operations/observability.md) | Los tableros, las trazas y los registros; [las señales](operations/signals.md), una por una |
| [Objetivos](operations/objectives.md) y [alertas](operations/alerts.md) | A qué apunta el producto, qué avisa cuando está en riesgo, y [qué hacer entonces](operations/runbooks) |
| [Invariantes](invariants.md) | Las reglas que el producto comprueba sobre sus propios datos |
| [Después de que la base de datos vuelve atrás](operations/restore.md) | Qué hacer cuando la base de datos se restaura desde una copia anterior |
| [La nube](operations/cloud.md) | Su entorno de AWS, como código que nunca se aplicó; [los pasos para desplegarlo](operations/cloud-deployment.md) y [la estimación de su costo](operations/cloud-cost.md) |

## Para entender una decisión

| Documento | Qué responde |
| --- | --- |
| [Veinte decisiones para leer primero](adr/read-first.md) | Veinte decisiones, cada una con lo que estaba en juego cuando se tomó |
| [Las decisiones](adr/README.md) | Todas, por tema y por número, con las otras opciones consideradas y lo que cuesta cada una |

## Para cambiarlo

| Documento | Qué responde |
| --- | --- |
| [Cómo contribuir](../../CONTRIBUTING.es.md) | Cómo llega un cambio a main, y cómo se agrega una decisión, una migración o un evento |
| [Hoja de estilo del español](spanish-style.md) | Cómo se escribe el español de los documentos y del panel, y cómo se mantiene junto al inglés |
| [Política de seguridad](../../SECURITY.es.md) | Cómo reportar una vulnerabilidad |

# La nube

[English](../../operations/cloud.md) <!-- source: sha256 2d40259703aaca81 -->

[deploy/terraform/environments/aws](../../../deploy/terraform/environments/aws) describe, como código de Terraform, un
entorno para el producto en AWS; esta página se lo explica a quien lo evalúa o lo desplegaría. El código se valida, se
prueba con un proveedor simulado y pasa por una revisión de seguridad en cada cambio, y su costo se
[estima](cloud-cost.md) con los precios públicos de lista de AWS de un día.

**Nunca se ha aplicado: no se creó ningún recurso y no se usó ninguna cuenta de AWS.** Todo lo que sigue es un diseño.
Lo que las comprobaciones muestran de él, y lo que no, se dice pieza por pieza.

- [El diseño en un diagrama](#en-un-diagrama)
- [Lo que el producto le pide a una nube](#lo-que-el-producto-le-pide-a-una-nube), y quién se lo da
- [El diseño](#el-diseño), decisión por decisión
- [El código](#el-código): sus módulos, sus dos tamaños y lo que recibe el chart
- [Lo que se comprueba](#lo-que-se-comprueba), y cómo correrlo
- [Lo que no se muestra](#lo-que-no-se-muestra)
- [El primer despliegue en la nube](cloud-deployment.md), paso a paso, y [la estimación de su costo](cloud-cost.md)

## En un diagrama

Dónde está cada parte en el diseño, y la única entrada para quien lo usa; quien opera el clúster también llega a la
dirección propia de EKS, desde las direcciones permitidas (`operators.cidrs`). Nada de esto existe: cada caja nombra el
módulo [del código](#el-código) que la describe.

<!-- names:
deploy/terraform/modules: aws-cluster, aws-database, aws-entrance, aws-kafka, aws-key, aws-logs, aws-network, aws-registry, aws-secrets, aws-workloads
-->

```mermaid
flowchart TB
  people(["Quien tiene acceso, según su dirección"])
  subgraph network ["aws-network"]
    subgraph public ["Subredes públicas"]
      entrance["aws-entrance<br/>un balanceador de carga, con TLS"]
    end
    subgraph private ["Subredes privadas"]
      nodes["aws-cluster, aws-workloads<br/>EKS, con el chart y la observabilidad"]
    end
    subgraph data ["Subredes para los datos, sin salida"]
      database[("aws-database<br/>PostgreSQL, de RDS")]
      kafka[["aws-kafka<br/>Kafka, de MSK"]]
    end
  end
  registry["aws-registry<br/>las imágenes"]
  secrets["aws-secrets, aws-key<br/>los secretos, y las claves que cifran"]
  logs["aws-logs<br/>lo que dicen los servicios de AWS"]
  people -->|"HTTPS"| entrance
  entrance -->|"TLS otra vez"| nodes
  nodes -->|"TLS"| database
  nodes -->|"TLS, y un usuario para cada servicio"| kafka
  registry -.-> nodes
  secrets -.-> nodes
  network -.-> logs
```

## Lo que el producto le pide a una nube

Tomado de `compose.yaml`, del chart y del entorno local. Las dos últimas columnas son lo que se puede saber sin una
cuenta de AWS, y lo que no.

| Lo que necesita | En el portátil | En AWS | Se muestra sin una cuenta de AWS | No se muestra |
| --- | --- | --- | --- | --- |
| Dónde correr sus servicios | contenedores de compose; o un clúster de un nodo, o de tres, con los servicios como los define `deploy/terraform/environments/local` | EKS, con dos o tres nodos, en otras tantas zonas; uno de cada servicio, o tres de la API, del worker y del panel, y un simulador | los nodos son privados, cifrados y están en cada zona; el chart recibe todo lo que pide, y, en cada tamaño, el número de cada servicio | que arranca, cuánto tarda y cuánto aguanta |
| PostgreSQL | un contenedor de la 18.7, o un pod en el clúster local, sin cifrar y con un superusuario | RDS, 18.7, con su certificado verificado | cifrado, privado, solo por TLS, con copias; las migraciones corren con un administrador que no es superusuario | que AWS acepta la máquina; que la segunda máquina toma el relevo |
| Kafka | un bróker de la 4.4.0, sin cifrar, con una réplica; o, [en tres nodos](cluster.md#tres-nodos-si-se-piden), tres brókeres y tres controladores de la 4.2, por TLS y con un usuario, con tres réplicas | MSK, 4.2, con dos o tres brókeres y otras tantas réplicas | cifrado, privado, solo por TLS y con un usuario; cuántas réplicas tiene cada evento; que el producto funciona con un Kafka así, y que [puede perder un bróker](chaos.md), en el portátil | que los clientes de Kafka del producto hablan con el de MSK, y qué pasa cuando pierde uno de sus brókeres |
| Sus secretos, y las claves que cifran | ejemplos de `compose.yaml`, aceptados porque el entorno es `local`, y rechazados en cualquier otro; en el clúster local, ellos y las claves de la entrada, que genera Terraform, están en el estado de Terraform, y en tres nodos Strimzi genera las contraseñas de Kafka | Secrets Manager, KMS y los Secrets del clúster: generados por AWS, la clave privada de la entrada por Terraform, y sin guardarse en ningún estado; el entorno tiene su propio nombre, y un secreto de ejemplo detiene el arranque | cada uno de los que lee el chart está ahí, cifrado; ninguno está en el código ni en un plan; un entorno llamado `local` se rechaza | que se escriben y se leen, y que cambiar uno funciona |
| Una entrada, con TLS | un servidor web en el puerto 8704, con un certificado propio, en el que nadie más confía | un balanceador de carga con el certificado de AWS, delante del mismo servidor web | solo el 443, para quien tiene acceso, con las versiones de TLS escritas; cada conexión, registrada | que el certificado se emite y que un navegador llega |
| Un nombre | `payments-ledger.localhost` | un registro en una zona de la cuenta de AWS | el registro apunta al balanceador de carga | que el nombre es de alguien |
| Sus imágenes | las de Docker, cargadas en el nodo | ECR, el registry de la cuenta de AWS | tags escritos una sola vez, escaneados y cifrados; las imágenes del producto, por su digest | copiarlas: ninguna se ha publicado todavía |
| Quién llega a quién | en el clúster local, las políticas de red del chart, que hace cumplir el plugin de red de kind: las únicas puertas de la base de datos y de Kafka | las mismas políticas de red, que el plugin de red de EKS está configurado para hacer cumplir; y, delante de la base de datos y de Kafka, la red misma: subredes privadas y grupos de seguridad | el plugin está configurado para hacerlas cumplir; a la base de datos y a Kafka solo se llega desde el clúster | que el plugin las hace cumplir |
| Algo con qué observarlo | el contenedor de observabilidad, cuando se pide | el mismo, siempre, dentro del clúster; CloudWatch y un bucket para lo que dicen los servicios de AWS | el mismo módulo, con los mismos tableros y las mismas reglas; cada registro cifrado y con conservación limitada | cuánto soporta con tráfico real |
| Copias | ninguna: un volumen de Docker | las de la base de datos, cada noche y cada cinco minutos | están activadas, cifradas, por los días escritos; en producción sobreviven a la base de datos | restaurar una, y cuánto tarda |
| Dónde guarda Terraform su estado | un archivo en la carpeta de compilación | un bucket de la cuenta de AWS, con un bloqueo | el código lo declara, y no tiene forma de poner un secreto en él | el bucket |
| Cambiar su versión | azul-verde en el clúster local, juzgado por los indicadores de los objetivos; `make cluster-change` lo sigue y lo deshace | lo mismo, con el mismo chart y el mismo controlador, con un apply y [los comandos de un cambio](cloud-deployment.md#cambiarlo-después) | el chart genera los mismos Rollouts y análisis, con el Prometheus y las imágenes de la nube | un cambio de versión allí |
| Borrarlo | el clúster local, con `make cluster-down` | `tf destroy`; en producción, no por error ([deshacerlo](cloud-deployment.md#deshacerlo)) | en producción, el clúster, la base de datos y el balanceador de carga están protegidos contra el borrado, y la base de datos deja una última copia | borrarlo |
| Lo que cuesta | nada | [una estimación](cloud-cost.md) | lo que costaría el plan de cada tamaño, según los precios públicos de AWS | una factura: a nadie se le ha facturado |

Lo que es igual en el clúster local y en AWS se ha demostrado en el primero: el chart, con sus cargas de trabajo,
sondas, límites, contextos de seguridad, presupuestos de interrupciones y políticas de red; las migraciones, como trabajos de Kubernetes
antes de los servicios; los cambios de versión, azul-verde con Argo Rollouts, y lo que los juzga; los tableros, las
reglas, las alertas y los objetivos; el servidor web de la entrada y sus reglas; el riel y el banco simulados; y las
versiones fijadas, Kubernetes 1.37 y PostgreSQL 18.7.

## El diseño

| Qué | Lo decidido | Por qué |
| --- | --- | --- |
| La forma | el mismo chart en EKS, con PostgreSQL de RDS y Kafka de MSK | [ADR 240](../adr/0240-in-the-cloud-the-same-chart-on-managed-services.md) |
| La región | Ohio, `us-east-2`: la más cercana a Colombia según los tiempos consultados, al precio más bajo | [ADR 241](../adr/0241-the-region-is-ohio.md) |
| La red | en cada zona una subred pública, una privada para los nodos y una para los datos, que no tiene salida; una sola entrada | [ADR 242](../adr/0242-a-network-with-one-way-in.md) |
| PostgreSQL | 18.7, la misma versión del portátil | [ADR 243](../adr/0243-postgresql-from-rds.md) |
| Kafka | 4.2, la más nueva que ofrece MSK; el portátil corre la 4.4.0 | [ADR 244](../adr/0244-kafka-from-msk-at-an-older-version.md) |
| Los secretos y las claves | generados por AWS, salvo la clave privada de la entrada, que genera el proveedor de claves de Terraform; guardados en Secrets Manager, y escritos en el clúster por Terraform sin pasar por su estado | [ADR 245](../adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md) |
| Las imágenes | copiadas al registry de la cuenta de AWS; las del producto, por su digest | [ADR 246](../adr/0246-the-images-come-from-the-accounts-registry.md) |
| La entrada | un balanceador de carga de red con el certificado de AWS, y TLS otra vez hasta los nodos | [ADR 247](../adr/0247-the-way-in-is-a-network-load-balancer.md) |
| La observabilidad | la propia del repositorio, dentro del clúster | [ADR 248](../adr/0248-the-observability-in-the-cloud-is-the-same.md) |
| El estado de Terraform | en un bucket creado a mano, bloqueado mientras alguien aplica | [ADR 249](../adr/0249-the-clouds-state-in-a-bucket-of-the-account.md) |
| Las copias | 35 días en producción; las metas de una recuperación son metas, que nunca se han medido | [ADR 250](../adr/0250-the-copies-and-the-goals-of-a-recovery.md) |
| Los tamaños | dos, uno para una demostración y otro para producción, que se distinguen por sus valores | [ADR 251](../adr/0251-two-sizes-by-their-values-alone.md) |
| Las identidades | ninguna para los pods del producto; lo mínimo para el resto | [ADR 252](../adr/0252-each-identity-may-do-the-least-it-needs.md) |
| Las pruebas | con un proveedor simulado, y reglas sobre todo el plan | [ADR 253](../adr/0253-the-cloud-is-tested-without-an-account.md) |
| El costo | lo que tiene el plan, según los precios públicos | [ADR 254](../adr/0254-the-cost-from-the-plan-and-public-prices.md) |
| Lo que queda por fuera | lo que le corresponde a la cuenta de AWS y no al producto | [ADR 255](../adr/0255-what-belongs-to-the-account.md) |

## El código

`environments/aws` reúne estos módulos, todos en [deploy/terraform/modules](../../../deploy/terraform/modules):

| Módulo | Lo que describe |
| --- | --- |
| `aws-key` | una clave que cifra, que rota cada año y nombra cada cosa que se puede hacer con ella: una para los datos, una para los secretos y una para los registros |
| `aws-logs` | adónde va lo que dicen los servicios de AWS, cifrado y con conservación limitada: los grupos de CloudWatch, y un bucket cerrado |
| `aws-network` | la VPC, sus subredes, sus salidas y el registro de cada conexión |
| `aws-registry` | un repositorio para cada imagen |
| `aws-secrets` | los secretos, generados por AWS salvo la clave privada de la entrada, que genera el proveedor de claves de Terraform |
| `aws-cluster` | EKS, sus nodos, sus complementos y quién lo opera |
| `aws-database` | RDS |
| `aws-kafka` | MSK y sus usuarios |
| `aws-entrance` | el balanceador de carga, su certificado y el nombre |
| `aws-workloads` | lo que corre dentro del clúster, una vez que hay una versión publicada: el namespace, sus Secrets y los módulos propios del entorno local, `product` (que instala el chart), `entrance`, `observability` y `rollouts` |

**Las variables** no tienen valores por defecto: todo lo que cuesta dinero se escribe en el archivo de su tamaño,
[small.tfvars](../../../deploy/terraform/environments/aws/examples/small.tfvars) o
[production.tfvars](../../../deploy/terraform/environments/aws/examples/production.tfvars).
El [ADR 251](../adr/0251-two-sizes-by-their-values-alone.md) pone los dos lado a lado. Cada recurso de AWS lleva los
tags `Product` y `Environment`.

**Lo que recibe el chart** es la salida `chart_values`: las imágenes por sus digests, la dirección de la base de datos
con la autoridad que firma su certificado, los brókeres de Kafka con el usuario de cada servicio, las claves de cifrado
en uso, las referencias a los Secrets, adónde va la telemetría, la forma azul-verde y los pares de las políticas de
red. La salida `chart_objects` nombra el Secret y el ConfigMap que el chart encuentra listos. Una prueba genera el chart
con las dos, y falla si pide algo que ellas no dan.

Las demás salidas son para quien despliega: dónde está el panel (`url`), el nombre propio del balanceador de carga
(`load_balancer`), el nombre del clúster (`cluster`), adónde va cada imagen (`repositories`) y los brókeres de Kafka
(`kafka_brokers`).

## Lo que se comprueba

Nada de esto necesita una cuenta de AWS ni una credencial. Una vez descargados Terraform y sus proveedores, solo
`make cloud-prices` y la validación con OpenTofu de `make lint` descargan algo más.

Los comandos están en [su grupo](../commands.md#comprueba-el-entorno-de-la-nube), y
[el análisis estático](../testing.md#análisis-estático) dice qué comprueba `make lint` del entorno de la nube y de su
costo en cada cambio.

`make cloud-test` dice cuántas pruebas tiene cada archivo de pruebas cuando todas pasan, y nombra cada corrida que no
pasa (`the_database_is_encrypted`, `a_database_without_copies_is_refused`). Luego vienen las reglas sobre el plan de
cada tamaño, la última sobre el plan entero y las demás sobre sus recursos de AWS:

- cada recurso de AWS que admite tags dice su producto y su entorno;
- ningún permiso tiene un comodín;
- a nada se llega más que como está escrito;
- nada, salvo la entrada y la salida, tiene una dirección pública;
- todo lo que se guarda está cifrado;
- ningún secreto está en el plan.

**Que no se usa ninguna cuenta de AWS** también se comprueba. Las pruebas corren en un contenedor sin red, donde
Terraform no recibe ninguna variable de quien las corre. En cada archivo que el repositorio ejecuta (su código, sus
comandos y los flujos del CI), una búsqueda falla ante el nombre de la variable de una credencial, un perfil, un
programa propio de una nube o un secreto. Solo los documentos pueden nombrarlos, como lo hace
[El primer despliegue en la nube](cloud-deployment.md).

## Lo que no se muestra

Un plan dice lo que el código le pide a AWS, no que AWS se lo dé ni que funcione:

- **Que arranca.** Nada de esto ha corrido: no se sabe cuánto tarda en crearse, cuánto aguanta ni qué rechaza AWS. Tres
  cosas que nadie ha confirmado: que `db.t4g.small` corre PostgreSQL 18, la versión `4.2.x.kraft` de MSK y las
  versiones de los complementos de EKS, que elige AWS.
- **Un Kafka administrado.** El producto ha funcionado con un Kafka de la versión de MSK, por TLS y con un usuario para
  cada servicio, en [los tres nodos del clúster local](cluster.md#tres-nodos-si-se-piden); nunca con el de MSK.
- **Qué pasa cuando algo falla allí.** El tamaño de producción está repartido en tres zonas por diseño, y nadie lo ha
  puesto a prueba: ninguna zona ha fallado, y ni MSK ni RDS han perdido nada. [Los experimentos de caos](chaos.md) y
  [el regreso de la base de datos a una copia](restore.md) se hicieron en un portátil, con contenedores en lugar de
  máquinas.
- **Las políticas de red**, que el plugin de red de EKS está configurado para hacer cumplir. Las que quedaron
  demostradas son las mismas, en el clúster local, con otro plugin.

Y estos son límites del propio diseño:

- Dentro de la red, desde la entrada hasta el panel y la API, las solicitudes viajan por HTTP sin cifrar, como en el
  clúster local.
- El riel y el banco simulados están en los dos tamaños, porque no hay otros. Su propia API no le pregunta a nadie
  quién es, y quien puede abrir el panel llega a ella: las direcciones de `clients` son lo que deja afuera al resto.
- No hay un firewall web delante, y el entorno no tiene un detector de amenazas: eso le corresponde a la cuenta de AWS
  ([ADR 255](../adr/0255-what-belongs-to-the-account.md)).
- El historial de la observabilidad dura lo que dura su pod, y sus alertas no le llegan a nadie hasta que alguien
  nombra un receptor.
- Un secreto que cambia les llega a los servicios cuando se reinician, lo que se hace a mano; y lo mismo pasa con
  cambiar los nodos por otros con un sistema más nuevo.
- Las copias están en la misma región. No hay otra región de respaldo ([Hoja de ruta](../roadmap.md)).
- Lo que permiten las políticas propias de AWS le corresponde decirlo a AWS: tienen comodines que las del producto no
  tienen.

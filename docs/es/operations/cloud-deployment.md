# El primer despliegue en la nube

[English](../../operations/cloud-deployment.md) <!-- source: sha256 98b0e69f07b3cfed -->

**Nadie ha ejecutado esto nunca.** Dice cómo una persona aplicaría el [entorno de la nube](cloud.md) por primera vez, y
está escrito a partir de su código y de la documentación de AWS tal como estaba el 6 de diciembre de 2026. Prepárate
para corregirlo sobre la marcha. Desde el primer apply cuesta dinero, cada hora ([el costo](cloud-cost.md)), hasta
que se [deshaga](#deshacerlo).

Se hace en cuatro pasos: [todo lo que vive en AWS](#1-lo-que-vive-en-aws), [las imágenes](#2-las-imágenes),
[el producto](#3-el-producto) y [los permisos de Kafka](#4-los-permisos-de-kafka). Cada uno dice cómo comprobarlo.

## Antes

| Qué | Por qué |
| --- | --- |
| Una cuenta de AWS, con una alarma sobre su factura | el entorno está en ella; lo demás que debe traer la cuenta está en el [ADR 255](../adr/0255-what-belongs-to-the-account.md) |
| Un rol de esa cuenta, al que se entra con un segundo factor, que puede crear redes, roles, claves y lo demás | Terraform aplica con él, y `operators.roles` lo nombra: nadie más entra al clúster |
| La línea de comandos de AWS, con la sesión iniciada con ese rol | Terraform y kubectl toman de ella la identidad. Nada del repositorio la instala ni la ejecuta |
| Un dominio, con su zona en Route 53 | el host (`host`) es un registro en ella, y también lo es la validación de su certificado |
| Cuotas | una cuenta de AWS nueva puede correr máquinas con 5 procesadores en total ([el valor por defecto de AWS](https://docs.aws.amazon.com/ec2/latest/instancetypes/ec2-instance-quotas.html), leído el 6 de diciembre de 2026): el tamaño pequeño corre dos `t3.large`, y el tamaño de producción, tres `m7i.large` ([ADR 251](../adr/0251-two-sizes-by-their-values-alone.md)). Pedirle más a AWS toma un tiempo |
| Una versión publicada del producto | sus imágenes son lo que corre. Todavía no hay ninguna ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)) |

Luego, en un clon del repositorio, los programas, dónde guardan lo que guardan y dos atajos para los comandos de abajo:

```sh
make cluster-tools
. deploy/cluster/tools.env
mkdir -p target/cloud/deployment
export TF_VAR_repository=$PWD
export TF_VAR_rollouts_chart=$PWD/bin/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION.tgz
export TF_PLUGIN_CACHE_DIR=$PWD/bin/terraform-providers
export TF_DATA_DIR=$PWD/target/cloud/deployment
export KUBECONFIG=$TF_DATA_DIR/kubeconfig
tf() { "$TF_VAR_repository/bin/terraform-$TERRAFORM_VERSION" -chdir="$TF_VAR_repository/deploy/terraform/environments/aws" "$@"; }
kubectl() { "$TF_VAR_repository/bin/kubectl-$KUBECTL_VERSION" "$@"; }
```

El bucket del estado de Terraform, una sola vez por cuenta de AWS
([ADR 249](../adr/0249-the-clouds-state-in-a-bucket-of-the-account.md)):

```sh
bucket=payments-ledger-state-<account>
aws s3api create-bucket --bucket "$bucket" --region us-east-2 --create-bucket-configuration LocationConstraint=us-east-2
aws s3api put-bucket-versioning --bucket "$bucket" --versioning-configuration Status=Enabled
aws s3api put-public-access-block --bucket "$bucket" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
```

Y los archivos de este entorno, que git ignora. El último tiene las autoridades que firman el certificado de la base de
datos en la región:

```sh
cd deploy/terraform/environments/aws
cp examples/small.tfvars small.tfvars        # or production.tfvars, here and below
cp examples/backend.hcl backend.hcl
curl --fail --remote-name https://truststore.pki.rds.amazonaws.com/us-east-2/us-east-2-bundle.pem
cd -
```

En `small.tfvars`, los valores que no son de nadie: la cuenta de AWS, el host y su zona, quienes operan el clúster y las
direcciones desde las que llegan las personas (`clients`). Deja en `clients` solo las pocas que deben entrar: quien
pueda abrir el panel puede registrarse en él, y puede usar el simulador. En `backend.hcl`, el bucket.

## 1. Lo que vive en AWS

Con `release = null`, como dice el ejemplo:

```sh
tf init -backend-config=backend.hcl
tf plan -var-file=small.tfvars -out="$TF_DATA_DIR/step.tfplan"    # read it whole: it is what will be paid
tf apply "$TF_DATA_DIR/step.tfplan"
```

**Para comprobarlo:**

```sh
tf plan -var-file=small.tfvars                                        # No changes
aws eks update-kubeconfig --region us-east-2 --name "$(tf output -raw cluster)"
kubectl get nodes                                                     # every one Ready, in different zones
kubectl --namespace kube-system get pods                              # every one Running
```

En la consola de AWS, la base de datos está disponible, Kafka está activo y el certificado está emitido. El balanceador
de carga todavía no tiene ningún destino sano: nada responde detrás de él.

**Si falla a mitad de camino**, lee por qué, corrígelo y aplica otra vez: Terraform sigue desde donde quedó. Puede ser
uno de los valores que [nadie ha confirmado](cloud.md#lo-que-no-se-muestra).

## 2. Las imágenes

Nueve repositorios las esperan: `tf output repositories`. Se copian con una herramienta que conserva el digest, como
skopeo.

Las cuatro del producto, una vez verificadas sus firmas
([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)):

```sh
registry=<account>.dkr.ecr.us-east-2.amazonaws.com
environment=demo    # or production, as in the values
aws ecr get-login-password --region us-east-2 | skopeo login --username AWS --password-stdin "$registry"
for image in api worker simulator web; do
  gh attestation verify "oci://ghcr.io/iamcesarcuellar/payments-ledger-$image:1.0.0" --repo iamcesarcuellar/payments-ledger
  skopeo copy --preserve-digests "docker://ghcr.io/iamcesarcuellar/payments-ledger-$image:1.0.0" \
    "docker://$registry/payments-ledger-$environment/$image:1.0.0"
  skopeo inspect --format "$image = \"{{.Digest}}\"" "docker://$registry/payments-ledger-$environment/$image:1.0.0"
done
```

Las otras cinco son las imágenes que `compose.yaml` fija como `web-server`, `observability`, `alertmanager`, `rollouts`
y `curl`, cada una al repositorio de su nombre y con su propio tag.

**Para comprobarlo:** `skopeo list-tags` muestra un tag en cada uno de los nueve. Todavía no corre nada, y no hay
nada que deshacer.

## 3. El producto

En `small.tfvars`, la versión y los digests que se imprimieron arriba:

```hcl
release = {
  version = "1.0.0"
  digests = { api = "sha256:…", worker = "sha256:…", simulator = "sha256:…", web = "sha256:…" }
}
```

```sh
tf plan -var-file=small.tfvars -out="$TF_DATA_DIR/step.tfplan"
tf apply "$TF_DATA_DIR/step.tfplan"
```

El apply espera a las migraciones, que son los primeros trabajos del chart, y no a los servicios.

**Para comprobarlo:**

```sh
kubectl --namespace payments-ledger get rollouts.argoproj.io            # every one Healthy
kubectl --namespace observability get pods                              # every one Running
curl --fail "$(tf output -raw url)/healthz"                             # ok: the name, its certificate and the entrance
curl --fail --output /dev/null "$(tf output -raw url)/api/v1/openapi"   # the API, behind it
```

Luego abre el panel y regístrate: la primera persona tiene una organización propia, e invita a las demás. Revisa que
en su pantalla Salud del sistema cada trabajo de fondo y cada consumidor estén en verde. **Los datos de demostración no
son para una nube**: la contraseña de sus usuarios está en este repositorio (`make demo`).

Grafana es para quien opera el producto: `kubectl --namespace observability port-forward service/observability 8703:3000` lo deja
en <http://127.0.0.1:8703>. Hasta que alguien cambie el receptor en `deploy/observability/alertmanager.yaml`, a nadie
se le avisa de una alerta ([Alertas](alerts.md)).

**Si una migración falla**, el apply se detiene ahí y ningún servicio arranca:
`kubectl --namespace payments-ledger logs job/<the job>` dice por qué.

## 4. Los permisos de Kafka

Hasta este paso, el usuario de la API y el del worker pueden hacer, cada uno, cualquier cosa en Kafka. Esto le deja a
cada uno lo que usa su servicio. Se necesitan las herramientas del propio Kafka, en un pod que dura lo que dure la
sesión, y la contraseña de uno de los usuarios, que está en Secrets Manager:

```sh
kubectl run kafka-tools --rm --stdin --tty --restart Never --image apache/kafka:4.4.0 -- bash
```

```sh
cat > /tmp/client.properties     # security.protocol=SASL_SSL, sasl.mechanism=SCRAM-SHA-512 and sasl.jaas.config=…
acls="/opt/kafka/bin/kafka-acls.sh --bootstrap-server <tf output -raw kafka_brokers> --command-config /tmp/client.properties"
$acls --add --allow-principal User:ledger-api --resource-pattern-type prefixed --topic ledger. \
  --operation Create --operation Describe --operation Write
$acls --add --allow-principal User:ledger-worker --resource-pattern-type prefixed --topic ledger. \
  --operation Create --operation Describe --operation Read --operation Write
$acls --add --allow-principal User:ledger-worker --resource-pattern-type prefixed --group ledger. \
  --operation Describe --operation Read
```

Luego, `allow.everyone.if.no.acl.found=false` en [el módulo](../../../deploy/terraform/modules/aws-kafka/main.tf), y un
apply. Desde entonces nadie puede cambiar estas reglas: para hacerlo, el parámetro vuelve a `true` durante el tiempo
que eso tome.

**Para comprobarlo:** la pantalla Salud del sistema sigue en verde, y un pago hecho con el simulador llega a los
movimientos de su billetera. Los nombres de las entidades principales son la convención del propio Kafka: las páginas
de AWS no los dicen.

## Cambiarlo después

**Su versión.** El tráfico de prueba que juzga una versión nueva tiene una identidad propia, que se crea una vez, antes
del primer cambio:

```sh
docker run --rm --env LEDGER_PANEL_URL="$(tf output -raw url)" \
  --volume "$PWD/deploy/cluster/version-checks.mjs:/version-checks.mjs:ro" \
  "$(awk '$2 == "&node-image" { print $3 }' compose.yaml)" node /version-checks.mjs \
  | kubectl --namespace payments-ledger create secret generic payments-ledger-version-checks --from-env-file=/dev/stdin
```

Copia las cuatro imágenes nuevas, nombra la nueva versión publicada y aplica. Las migraciones corren, la API nueva sube al lado
de la que sirve, se mide y hace el paso a la versión nueva por sí sola ([Cambios de versión](versions.md)). Cuando el Rollout de la API
está `Healthy`, se les dice al worker, al panel y al simulador que pasen a la versión nueva:

```sh
for name in worker web simulator; do
  kubectl --namespace payments-ledger patch rollout.argoproj.io "payments-ledger-$name" --type merge \
    --subresource status --patch '{"status":{"promoteFull":true}}'
done
```

Si el de la API está `Degraded`, la versión anterior sigue sirviendo: vuelve a poner su versión publicada en los valores y
aplica, para que Terraform diga lo que corre.

**Una contraseña.** Sube su revisión (`secrets.revisions`, como `{ "api-database-password" = 2 }`), aplica y reinicia
los servicios enseguida: sus conexiones nuevas fallan hasta que la leen
([rotar un secreto](chart.md#rotar-un-secreto)).

**Una clave de cifrado.** Se aplica tres veces
([ADR 173](../adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md),
[ADR 245](../adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md)). En Secrets Manager, escribe la clave nueva
al lado de la vieja (`cloud-1:…,cloud-2:…`, cada una de 32 bytes aleatorios en Base64) y sube la revisión de ese
secreto; aplica y reinicia los servicios. Nómbrala como la que está en uso (`ledger_key = "cloud-2"`) y aplica: el trabajo
de migración vuelve a cifrar todo, y los servicios cambian como lo hacen con una versión. Por último, quita la vieja,
sube la revisión y aplica.

**La base de datos, de vuelta a un momento anterior**, después de un error
([ADR 250](../adr/0250-the-copies-and-the-goals-of-a-recovery.md)): detén el producto (`release = null`, y aplica);
haz que RDS la restaure a ese momento, lo que crea otra base de datos; dale a la nueva el nombre de la vieja; y haz que
Terraform olvide la vieja y adopte la nueva (`tf state rm`, `tf import`). Un plan sin cambios dice que es esa. Luego,
otra vez la versión publicada, sin ningún worker (`services.worker = 0`):
[después de que la base de datos vuelve atrás](restore.md#qué-hacer), que se ensayó en un portátil, empieza con la API
en marcha y ningún worker. Síguelo desde su segundo paso. El cuarto arranca los workers con los trabajos de fondo de las
dispersiones apagados: `services.worker` como estaba, y `LEDGER_PAYOUTS_JOBS_ENABLED=false` en el `worker.environment` del
chart, que el módulo `aws-workloads` deja vacío. Evalúa las invariantes en la pantalla Salud del sistema antes de que
alguien lo use.

**El sistema de los nodos.** `aws eks update-nodegroup-version` los cambia por otros, uno a la vez.

## Deshacerlo

| Qué | Cómo | Qué queda |
| --- | --- | --- |
| Solo el producto (paso 3) | `release = null`, y aplica | todo lo que está en AWS, los datos en la base de datos y en Kafka, y la factura, salvo el tráfico |
| El tamaño pequeño | `tf destroy -var-file=small.tfvars` | tres claves, que se borran en siete días |
| El tamaño de producción, conservando una última copia | a mano, quita la protección del clúster, de la base de datos y del balanceador de carga, y vacía los repositorios de las imágenes y el bucket de los registros; luego `tf destroy` | la última copia de la base de datos (`payments-ledger-production-last`) y las de cada noche, las claves que las abren, que se borran en treinta días, y los secretos, que se pueden recuperar durante ese mismo tiempo. **Conserva las claves de las copias** (cancela su borrado) |
| El tamaño de producción, para siempre | `protected = false` y `recovery_days = 0` en los valores, aplica y luego `tf destroy` | tres claves, que se borran en siete días |
| El estado | borra su bucket a mano, cuando ningún entorno tenga su estado ahí | nada |

**Para comprobarlo:** la consola de AWS no encuentra nada con el tag `Product` = `payments-ledger` fuera de lo que
la tabla dice que queda, y la factura del día siguiente no trae nada nuevo. La zona del dominio y la cuenta de AWS
quedan como estaban.

## Del portátil a la nube

Lo que es igual en [el clúster local](cluster.md) y en la nube, y lo que cambia, está en
[el entorno de la nube](cloud.md#lo-que-el-producto-le-pide-a-una-nube).

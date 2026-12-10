#!/bin/sh
# The local cluster's nodes and network (ADR 195), as the local environment's Terraform creates and destroys them
# (deploy/terraform, ADR 197), and the check that nothing of it is left.
#   cluster.sh create   creates the Docker network of its own, then the kind cluster on it (deploy/cluster/kind.yaml): of
#                       one node, or of three with CLUSTER_NODES=3 (ADR 264); nothing if they exist already. No node
#                       starts or restarts by itself, and each has a memory limit; their anonymous volumes are noted, so
#                       that their removal can be checked. With CLUSTER_CPUS=<n> a node gets n processors of this
#                       machine's time, and its kubelet offers the pods n, the rest reserved, as on the CI's runner of
#                       four (ADR 219).
#   cluster.sh delete   deletes the cluster with its volumes, then its network and its kubeconfig: nothing if they are
#                       gone already.
#   cluster.sh gone     fails if a container, a network, a volume or a kubeconfig's context of the cluster is left.
#   cluster.sh tag      prints the tag the product's images take in the cluster: made of their identifiers, so that a
#                       rebuilt image is a new tag and its pods are replaced.
#   cluster.sh held <tag>
#                       fails unless every node holds the product's four images under that tag: a version loaded before.
#   cluster.sh load <tag> [observability|blue-green]
#                       loads into the nodes, from this machine's Docker (kind load docker-image), the four images of the
#                       product, the ones make up and make test-stack build, under that tag, and the images of the
#                       environment's dependencies (PostgreSQL, Kafka, the entrance's web server, with observability
#                       the observability container's and its Alertmanager's, the very ones compose runs, ADR 217, and
#                       with blue-green those and Argo Rollouts' controller and the version checks' curl, ADR 226, 228)
#                       under the references compose.yaml pins; then checks that each node holds each one it needs with
#                       the identifier it has here. With three nodes, Strimzi's operator and its Kafka take the place of
#                       Kafka's own image (ADR 263), and the dependencies whose pods stay on the control plane's node are
#                       loaded there alone. An image this machine does not have, or that is not the one compose.yaml
#                       pins, is named at once; one a node has already is not copied again, and a product's image they
#                       hold under another tag is only named again there.
# The product's images are the ones tagged latest, which make up and make test-stack build, or the ones tagged
# CLUSTER_IMAGES names: a version the rehearsal of the changes of version builds (deploy/test/versions.sh, ADR 233).
# One stack at a time: create refuses while a container of the compose project runs.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

# How many nodes the cluster has, or will have (CLUSTER_NODES).
count=$TF_VAR_nodes
# The most a node may take of this machine's memory. One node: the most the workloads' limits add up to, the
# observability's included (ADR 217), with the control plane, and a margin. Three: what each offers its pods, below, and
# what the cluster's own programs take beside them, the control plane on the first (ADR 264).
node_memory() {
  if [ "$count" -eq 1 ]; then
    echo 12g
  elif [ "$1" = "$node" ]; then
    echo 7424m
  else
    echo 6656m
  fi
}
three_nodes=$((7424 + 2 * 6656))
# What each of three nodes offers its pods, in MiB. A kubelet sees all of this machine's memory: it would take more pods
# than its node's limit has room for.
offered=6144
# A node's processors, when CLUSTER_CPUS names them; all of this machine's otherwise.
node_cpus=${CLUSTER_CPUS:-}
case "$node_cpus" in
  "" | [1-9] | [1-9][0-9]) ;;
  *) echo "CLUSTER_CPUS is a number of processors, not $node_cpus." >&2; exit 1 ;;
esac
volumes=$CLUSTER_DIR/node-volumes.txt

# The cluster's nodes, by the names of their containers: the control plane's first.
nodes() {
  "$KIND" get nodes --name "$cluster" 2>/dev/null | sort
}

create() {
  running=$(docker ps --quiet --filter label=com.docker.compose.project=payments-ledger)
  if [ -n "$running" ]; then
    echo "Containers of the compose project payments-ledger are running: make down first. One stack at a time." >&2
    exit 1
  fi
  if ! docker network inspect "$network" >/dev/null 2>&1; then
    docker network create --driver bridge --label "io.x-k8s.kind.cluster=$cluster" "$network" >/dev/null
    echo "  network $network created"
  fi
  if cluster_exists; then
    echo "  cluster $cluster: already up"
  else
    started=$(date +%s)
    reserved_cpus=""
    if [ -n "$node_cpus" ]; then
      # The kubelet offers the pods what is left of this machine's processors after its reservation: the CI's runner,
      # with as many as the node is given, schedules the same requests (ADR 219).
      reserved_cpus=$(( $(docker info --format '{{.NCPU}}') - node_cpus ))
      [ "$reserved_cpus" -ge 0 ] || { echo "This machine has fewer processors than CLUSTER_CPUS=$node_cpus." >&2; exit 1; }
    fi
    reserved_memory=""
    if [ "$count" -gt 1 ]; then
      machine=$(( $(docker info --format '{{.MemTotal}}') / 1048576 ))
      [ "$machine" -gt "$three_nodes" ] \
        || { echo "Three nodes may take $three_nodes MiB, and this machine's Docker has $machine MiB." >&2; exit 1; }
      reserved_memory=$((machine - offered))Mi
    fi
    config=deploy/cluster/kind.yaml
    if [ -n "$reserved_cpus$reserved_memory" ]; then
      # The same cluster, with what its kubelets reserve and the nodes after the first, of the same image.
      config=$CLUSTER_DIR/kind.yaml
      awk -v cpus="$reserved_cpus" -v memory="$reserved_memory" -v count="$count" '{ print }
        $1 == "image:" { image = $2 }
        /^ *podPidsLimit:/ { indent = substr($0, 1, match($0, /[^ ]/) - 1)
          print indent "systemReserved:"
          if (cpus != "") print indent "  cpu: \"" cpus "\""
          if (memory != "") print indent "  memory: \"" memory "\"" }
        END { for (extra = 1; extra < count; extra++) print "  - role: worker\n    image: " image }' deploy/cluster/kind.yaml > "$config"
    fi
    KIND_EXPERIMENTAL_DOCKER_NETWORK=$network "$KIND" create cluster --config "$config" \
      --kubeconfig "$KUBECONFIG" --wait 180s
    if [ "$count" -gt 1 ]; then
      # The control plane's node runs pods too, as it does when it is the only one.
      kubectl taint nodes "$node" node-role.kubernetes.io/control-plane:NoSchedule- >/dev/null
      kubectl wait --for=condition=Ready nodes --all --timeout=120s >/dev/null
    fi
    echo "  cluster $cluster created in $(( $(date +%s) - started )) s"
  fi
  # kind starts its nodes again after a failure; no container of this project starts or restarts by itself (ADR 177).
  for each in $(nodes); do
    memory=$(node_memory "$each")
    docker update --restart=no --memory="$memory" --memory-swap="$memory" ${node_cpus:+--cpus="$node_cpus"} "$each" >/dev/null
    docker inspect --format '{{range .Mounts}}{{if eq .Type "volume"}}{{println .Name}}{{end}}{{end}}' "$each" \
      | sed '/^$/d' >> "$volumes"
    sort -u -o "$volumes" "$volumes"
    echo "  node $each: restart no, memory $memory${node_cpus:+, $node_cpus processors}, $(wc -l < "$volumes" | tr -d ' ') anonymous volume(s) noted"
  done
}

delete() {
  if cluster_exists; then
    started=$(date +%s)
    "$KIND" delete cluster --name "$cluster" --kubeconfig "$KUBECONFIG"
    echo "  cluster $cluster deleted in $(( $(date +%s) - started )) s"
  else
    echo "  cluster $cluster: already gone"
  fi
  if docker network inspect "$network" >/dev/null 2>&1; then
    docker network rm "$network" >/dev/null
    echo "  network $network removed"
  fi
  rm -f "$KUBECONFIG"
}

gone() {
  left=""
  containers=$(docker ps --all --quiet --filter "label=io.x-k8s.kind.cluster=$cluster")
  [ -z "$containers" ] || left="$left containers ($(docker inspect --format '{{.Name}}' $containers | tr -d / | tr '\n' ' '))"
  if docker network inspect "$network" >/dev/null 2>&1; then left="$left the network $network"; fi
  if [ -f "$volumes" ]; then
    for volume in $(cat "$volumes"); do
      if docker volume inspect "$volume" >/dev/null 2>&1; then left="$left the volume $volume"; fi
    done
  fi
  for config in "$KUBECONFIG" "$MACHINE_HOME/.kube/config"; do
    if [ -f "$config" ] && grep -q "name: $context\$" "$config"; then left="$left the context $context in $config"; fi
  done
  if [ -n "$left" ]; then
    echo "The cluster $cluster left:$left" >&2
    exit 1
  fi
  rm -f "$volumes"
  echo "  nothing of the cluster $cluster is left: no container, network, volume or kubeconfig context"
}

product_images="payments-ledger-api payments-ledger-worker payments-ledger-simulator payments-ledger-web"
source=${CLUSTER_IMAGES:-latest}

missing() {
  echo "The image $1 is not in this machine's Docker: $2" >&2
  exit 1
}

# The images of the environment's dependencies under the names the nodes hold them by: each one compose.yaml pins under a
# name given. One pinned by its digest too is loaded under its tag, once this machine's image is checked to be that digest
# (docker save keeps no name for a digest).
dependencies() {
  for name in "$@"; do
    reference=$(pinned "$name")
    [ -n "$reference" ] || { echo "compose.yaml pins no image named $name in x-base-images" >&2; exit 1; }
    tagged=${reference%@*}
    if ! docker image inspect "$tagged" >/dev/null 2>&1; then
      # Not here under its tag: pulled, as compose pulls what it lacks, which downloads nothing this machine already
      # has. One pinned by its digest is then named by its tag: the CI's cache of the pinned images loads it unnamed.
      docker pull --quiet "$reference" >/dev/null || missing "$tagged" "it could not be pulled ($reference)."
      case "$reference" in
        *@sha256:*) docker tag "${tagged%:*}@${reference#*@}" "$tagged" ;;
      esac
    fi
    case "$reference" in
      *@sha256:*)
        docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' "$tagged" \
          | grep -qx "${tagged%:*}@${reference#*@}" || missing "$reference" "the image $tagged here has another digest."
        ;;
    esac
    echo "$tagged"
  done
}

tag() {
  ids=""
  for image in $product_images; do
    id=$(docker image inspect --format '{{.Id}}' "$image:$source" 2>/dev/null) \
      || missing "$image:$source" "build it with make up (or make test-stack)."
    ids="$ids $id"
  done
  echo "local-$(echo "$ids" | sha256sum | cut -c1-12)"
}

# The reference a node's runtime gives an image: under its registry's host when it names one, Docker Hub's otherwise.
node_reference() {
  case "${1%%/*}" in
    "$1") echo "docker.io/library/$1" ;;
    *.* | *:* | localhost) echo "$1" ;;
    *) echo "docker.io/$1" ;;
  esac
}

# Checks that a node holds an image under a reference, with the identifier it has in this machine's Docker: <node> <image
# here> <reference there>. Asked until the node's runtime answers with the image, within a minute: its view of the images
# follows the events of the import, and right after a large one containerd may take longer to answer than crictl's own two
# seconds.
on_node() {
  expected=$(docker image inspect --format '{{.Id}}' "$2")
  deadline=$(($(date +%s) + 60))
  until held=$(docker exec "$1" crictl --timeout 20s inspecti --output go-template --template '{{.status.id}}' "$3" \
      2>"$CLUSTER_DIR/crictl-answer.txt"); do
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "The node $1 does not hold the image $3 a minute after loading it: $(cat "$CLUSTER_DIR/crictl-answer.txt")" >&2
      exit 1
    fi
    sleep 2
  done
  rm -f "$CLUSTER_DIR/crictl-answer.txt"
  [ "$held" = "$expected" ] \
    || { echo "The node $1 holds another image under $3 ($held) than this machine's Docker ($expected)." >&2; exit 1; }
}

# The first name a node holds an image by, given its identifier; nothing when it does not hold it: <node> <identifier>.
held_as() {
  docker exec "$1" crictl --timeout 20s inspecti --output go-template \
    --template '{{range .status.repoTags}}{{println .}}{{end}}' "$2" 2>/dev/null | head -n 1
}

# Whether every node holds the product's four images under that tag: a version loaded before, which a change of version
# may go back to without this machine's images (ADR 234).
held() {
  for each in $(nodes); do
    for image in $product_images; do
      docker exec "$each" crictl --timeout 20s inspecti "docker.io/library/$image:$1" >/dev/null 2>&1 || return 1
    done
  done
}

load() {
  tag=${1:?usage: cluster.sh load <tag> [observability|blue-green]}
  # The dependencies whose pods stay on the control plane's node, and the ones any node may run.
  first="postgres web-server"
  any=""
  if [ "$count" -eq 1 ]; then first="$first kafka"; else any="strimzi strimzi-kafka"; fi
  case "${2:-}" in
    "") ;;
    observability) first="$first observability alertmanager" ;;
    blue-green)
      first="$first observability alertmanager rollouts"
      any="$any curl"
      ;;
    *) echo "usage: cluster.sh load <tag> [observability|blue-green]" >&2; exit 1 ;;
  esac
  nodes=$(nodes)
  # A version the nodes hold whole already, as the one a change of version goes back to, is not loaded again: this
  # machine may have rebuilt its images since (ADR 234).
  held_whole=true
  held "$tag" || held_whole=false
  if [ "$held_whole" = false ]; then
    current=$(tag) || exit 1
    [ "$tag" = "$current" ] || { echo "The product's images changed since their tag $tag was drawn: draw it again." >&2; exit 1; }
  fi
  # shellcheck disable=SC2086 # the images are separate words on purpose
  first=$(dependencies $first) || exit 1
  # shellcheck disable=SC2086 # the images are separate words on purpose
  any=$(dependencies $any) || exit 1
  # A product's image every node holds already under another tag, as when only some services of a version changed, is
  # named again there, under the new tag: nothing is copied.
  new=""
  renamed=0
  for image in $product_images; do
    [ "$held_whole" = false ] || break
    id=$(docker image inspect --format '{{.Id}}' "$image:$source")
    everywhere=true
    for each in $nodes; do
      [ -n "$(held_as "$each" "$id")" ] || everywhere=false
    done
    if [ "$everywhere" = true ]; then
      for each in $nodes; do
        docker exec "$each" ctr --namespace k8s.io images tag --force "$(held_as "$each" "$id")" "docker.io/library/$image:$tag" >/dev/null
      done
      renamed=$((renamed + 1))
    else
      docker tag "$image:$source" "$image:$tag"
      new="$new $image:$tag"
    fi
  done
  status=0
  if [ "$count" -eq 1 ]; then
    # shellcheck disable=SC2086 # the images are separate words on purpose
    "$KIND" load docker-image --name "$cluster" $new $first $any || status=$?
  else
    # shellcheck disable=SC2086 # the images are separate words on purpose
    "$KIND" load docker-image --name "$cluster" $new $any || status=$?
    # shellcheck disable=SC2086 # the images are separate words on purpose
    [ "$status" -ne 0 ] || "$KIND" load docker-image --name "$cluster" --nodes "$node" $first || status=$?
  fi
  # The tags were only for the copy: this machine keeps its images under their own names alone.
  for image in $new; do docker image rm "$image" >/dev/null; done
  [ "$status" -eq 0 ] || exit "$status"
  for each in $nodes; do
    if [ "$held_whole" = false ]; then
      for image in $product_images; do on_node "$each" "$image:$source" "docker.io/library/$image:$tag"; done
    fi
    for name in $any; do on_node "$each" "$name" "$(node_reference "$name")"; done
  done
  for name in $first; do on_node "$node" "$name" "$(node_reference "$name")"; done
  if [ "$held_whole" = true ]; then
    echo "  the product's images of $tag: in the node already, as loaded before"
  fi
  echo "  images in the node, as this machine has them: $(echo "$new $first $any" | wc -w | tr -d ' ') copied, $renamed named again"
}

case "${1:-}" in
  create) create ;;
  delete) delete ;;
  gone) gone ;;
  tag) tag ;;
  held) held "${2:?usage: cluster.sh held <tag>}" ;;
  load) shift; load "$@" ;;
  *) echo "usage: cluster.sh create|delete|gone|tag|held <tag>|load <tag>" >&2; exit 2 ;;
esac

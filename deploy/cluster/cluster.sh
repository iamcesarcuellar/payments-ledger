#!/bin/sh
# The local cluster's node and network (ADR 195), as the local environment's Terraform creates and destroys them
# (deploy/terraform, ADR 197), and the check that nothing of it is left.
#   cluster.sh create   creates the Docker network of its own, then the kind cluster on it (deploy/cluster/kind.yaml):
#                       nothing if they exist already. The node does not start or restart by itself, and has a memory
#                       limit; its anonymous volumes are noted, so that their removal can be checked. With CLUSTER_CPUS=<n>
#                       the node gets n processors of this machine's time, and its kubelet offers the pods n, the rest
#                       reserved, as on the CI's runner of four (ADR 219).
#   cluster.sh delete   deletes the cluster with its volumes, then its network and its kubeconfig: nothing if they are
#                       gone already.
#   cluster.sh gone     fails if a container, a network, a volume or a kubeconfig's context of the cluster is left.
#   cluster.sh tag      prints the tag the product's images take in the cluster: made of their identifiers, so that a
#                       rebuilt image is a new tag and its pods are replaced.
#   cluster.sh held <tag>
#                       fails unless the node holds the product's four images under that tag: a version loaded before.
#   cluster.sh load <tag> [observability|blue-green]
#                       loads into the node, from this machine's Docker (kind load docker-image), the four images of the
#                       product, the ones make up and make test-stack build, under that tag, and the images of the
#                       environment's dependencies (PostgreSQL, Kafka, the entrance's web server, with observability
#                       the observability container's and its Alertmanager's, the very ones compose runs, ADR 217, and
#                       with blue-green those and Argo Rollouts' controller and the version checks' curl, ADR 226, 228)
#                       under the references compose.yaml pins; then checks that the node holds each one with the
#                       identifier it has here. An image this machine does not have, or that is not the one compose.yaml
#                       pins, is named at once; one the node has already is not copied again, and a product's image it
#                       holds under another tag is only named again there.
# The product's images are the ones tagged latest, which make up and make test-stack build, or the ones tagged
# CLUSTER_IMAGES names: a version the rehearsal of the changes of version builds (deploy/test/versions.sh, ADR 233).
# One stack at a time: create refuses while a container of the compose project runs.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

# The node's memory limit: the most the workloads' limits add up to, the observability's included (ADR 217), with the
# control plane, and a margin.
node_memory=12g
# The node's processors, when CLUSTER_CPUS names them; all of this machine's otherwise.
node_cpus=${CLUSTER_CPUS:-}
case "$node_cpus" in
  "" | [1-9] | [1-9][0-9]) ;;
  *) echo "CLUSTER_CPUS is a number of processors, not $node_cpus." >&2; exit 1 ;;
esac
volumes=$CLUSTER_DIR/node-volumes.txt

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
    config=deploy/cluster/kind.yaml
    if [ -n "$node_cpus" ]; then
      # The kubelet offers the pods what is left of this machine's processors after its reservation: the CI's runner,
      # with as many as the node is given, schedules the same requests (ADR 219).
      reserved=$(( $(docker info --format '{{.NCPU}}') - node_cpus ))
      [ "$reserved" -ge 0 ] || { echo "This machine has fewer processors than CLUSTER_CPUS=$node_cpus." >&2; exit 1; }
      config=$CLUSTER_DIR/kind.yaml
      awk -v reserved="$reserved" '{ print }
        /^ *podPidsLimit:/ { indent = substr($0, 1, match($0, /[^ ]/) - 1)
          print indent "systemReserved:"; print indent "  cpu: \"" reserved "\"" }' deploy/cluster/kind.yaml > "$config"
    fi
    KIND_EXPERIMENTAL_DOCKER_NETWORK=$network "$KIND" create cluster --config "$config" \
      --kubeconfig "$KUBECONFIG" --wait 180s
    echo "  cluster $cluster created in $(( $(date +%s) - started )) s"
  fi
  # kind starts its nodes again after a failure; no container of this project starts or restarts by itself (ADR 177).
  docker update --restart=no --memory="$node_memory" --memory-swap="$node_memory" ${node_cpus:+--cpus="$node_cpus"} \
    "$node" >/dev/null
  docker inspect --format '{{range .Mounts}}{{if eq .Type "volume"}}{{println .Name}}{{end}}{{end}}' "$node" \
    | sed '/^$/d' >> "$volumes"
  sort -u -o "$volumes" "$volumes"
  echo "  node $node: restart no, memory $node_memory${node_cpus:+, $node_cpus processors}, $(wc -l < "$volumes" | tr -d ' ') anonymous volume(s) noted"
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

# The images compose.yaml pins for the environment's dependencies, by their names there.
dependency_images() {
  names="postgres kafka web-server"
  case "${1:-}" in
    observability) names="$names observability alertmanager" ;;
    blue-green) names="$names observability alertmanager rollouts curl" ;;
  esac
  for name in $names; do
    reference=$(pinned "$name")
    [ -n "$reference" ] || { echo "compose.yaml pins no image named $name in x-base-images" >&2; exit 1; }
    echo "$reference"
  done
}

missing() {
  echo "The image $1 is not in this machine's Docker: $2" >&2
  exit 1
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

# The reference the node's runtime gives an image: under its registry's host when it names one, Docker Hub's otherwise.
node_reference() {
  case "${1%%/*}" in
    "$1") echo "docker.io/library/$1" ;;
    *.* | *:* | localhost) echo "$1" ;;
    *) echo "docker.io/$1" ;;
  esac
}

# Checks that the node holds an image under a reference, with the identifier it has in this machine's Docker.
# Asked until the node's runtime answers with the image, within a minute: its view of the images follows the events of
# the import, and right after a large one containerd may take longer to answer than crictl's own two seconds.
on_node() {
  expected=$(docker image inspect --format '{{.Id}}' "$1")
  deadline=$(($(date +%s) + 60))
  until held=$(docker exec "$node" crictl --timeout 20s inspecti --output go-template --template '{{.status.id}}' "$2" \
      2>"$CLUSTER_DIR/crictl-answer.txt"); do
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "The node does not hold the image $2 a minute after loading it: $(cat "$CLUSTER_DIR/crictl-answer.txt")" >&2
      exit 1
    fi
    sleep 2
  done
  rm -f "$CLUSTER_DIR/crictl-answer.txt"
  [ "$held" = "$expected" ] \
    || { echo "The node holds another image under $2 ($held) than this machine's Docker ($expected)." >&2; exit 1; }
}

# Whether the node holds the product's four images under that tag: a version loaded before, which a change of version
# may go back to without this machine's images (ADR 234).
held() {
  for image in $product_images; do
    docker exec "$node" crictl --timeout 20s inspecti "docker.io/library/$image:$1" >/dev/null 2>&1 || return 1
  done
}

load() {
  tag=${1:?usage: cluster.sh load <tag> [observability|blue-green]}
  with=${2:-}
  case "$with" in
    "" | observability | blue-green) ;;
    *) echo "usage: cluster.sh load <tag> [observability|blue-green]" >&2; exit 1 ;;
  esac
  # A version the node holds whole already, as the one a change of version goes back to, is not loaded again: this
  # machine may have rebuilt its images since (ADR 234).
  held_whole=true
  held "$tag" || held_whole=false
  if [ "$held_whole" = false ]; then
    current=$(tag) || exit 1
    [ "$tag" = "$current" ] || { echo "The product's images changed since their tag $tag was drawn: draw it again." >&2; exit 1; }
  fi
  # Each dependency under the reference compose.yaml pins; one pinned by its digest too is loaded under its tag, once
  # this machine's image is checked to be that digest (docker save keeps no name for a digest).
  dependencies=""
  for reference in $(dependency_images "$with"); do
    name=${reference%@*}
    if ! docker image inspect "$name" >/dev/null 2>&1; then
      # Not here under its tag: pulled, as compose pulls what it lacks, which downloads nothing this machine already
      # has. One pinned by its digest is then named by its tag: the CI's cache of the pinned images loads it unnamed.
      docker pull --quiet "$reference" >/dev/null || missing "$name" "it could not be pulled ($reference)."
      case "$reference" in
        *@sha256:*) docker tag "${name%:*}@${reference#*@}" "$name" ;;
      esac
    fi
    case "$reference" in
      *@sha256:*)
        repository=${name%:*}
        docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' "$name" \
          | grep -qx "$repository@${reference#*@}" || missing "$reference" "the image $name here has another digest."
        ;;
    esac
    dependencies="$dependencies $name"
  done
  # A product's image the node holds already under another tag, as when only some services of a version changed, is
  # named again there, under the new tag: nothing is copied.
  tagged=""
  renamed=0
  for image in $product_images; do
    [ "$held_whole" = false ] || break
    id=$(docker image inspect --format '{{.Id}}' "$image:$source")
    held=$(docker exec "$node" crictl --timeout 20s inspecti --output go-template \
      --template '{{range .status.repoTags}}{{println .}}{{end}}' "$id" 2>/dev/null | head -n 1) || held=""
    if [ -n "$held" ]; then
      docker exec "$node" ctr --namespace k8s.io images tag --force "$held" "docker.io/library/$image:$tag" >/dev/null
      renamed=$((renamed + 1))
    else
      docker tag "$image:$source" "$image:$tag"
      tagged="$tagged $image:$tag"
    fi
  done
  status=0
  # shellcheck disable=SC2086
  "$KIND" load docker-image --name "$cluster" $tagged $dependencies || status=$?
  # The tags were only for the copy: this machine keeps its images under their own names alone.
  for image in $tagged; do docker image rm "$image" >/dev/null; done
  [ "$status" -eq 0 ] || exit "$status"
  if [ "$held_whole" = false ]; then
    for image in $product_images; do on_node "$image:$source" "docker.io/library/$image:$tag"; done
  fi
  for name in $dependencies; do on_node "$name" "$(node_reference "$name")"; done
  if [ "$held_whole" = true ]; then
    echo "  the product's images of $tag: in the node already, as loaded before"
  fi
  echo "  images in the node, as this machine has them: $(echo "$tagged $dependencies" | wc -w | tr -d ' ') copied, $renamed named again"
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

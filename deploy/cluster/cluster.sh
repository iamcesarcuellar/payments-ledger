#!/bin/sh
# The local cluster's node and network (ADR 195), as the local environment's Terraform creates and destroys them
# (deploy/terraform, ADR 197), and the check that nothing of it is left.
#   cluster.sh create   creates the Docker network of its own, then the kind cluster on it (deploy/cluster/kind.yaml):
#                       nothing if they exist already. The node does not start or restart by itself, and has a memory
#                       limit; its anonymous volumes are noted, so that their removal can be checked.
#   cluster.sh delete   deletes the cluster with its volumes, then its network and its kubeconfig: nothing if they are
#                       gone already.
#   cluster.sh gone     fails if a container, a network, a volume or a kubeconfig's context of the cluster is left.
#   cluster.sh tag      prints the tag the product's images take in the cluster: made of their identifiers, so that a
#                       rebuilt image is a new tag and its pods are replaced.
#   cluster.sh load <tag>
#                       loads into the node, from this machine's Docker (kind load docker-image), the four images of the
#                       product, the ones make up and make test-stack build, under that tag, and the images of the
#                       environment's dependencies (PostgreSQL, Kafka, the entrance's web server) under the references
#                       compose.yaml pins; then checks that the node holds each one with the identifier it has here. An
#                       image this machine does not have, or that is not the one compose.yaml pins, is named at once; one
#                       the node has already is not copied again.
# One stack at a time: create refuses while a container of the compose project runs.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

# The node's memory limit: the most the workloads' limits add up to, with the control plane, and a margin.
node_memory=10g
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
    KIND_EXPERIMENTAL_DOCKER_NETWORK=$network "$KIND" create cluster --config deploy/cluster/kind.yaml \
      --kubeconfig "$KUBECONFIG" --wait 180s
    echo "  cluster $cluster created in $(( $(date +%s) - started )) s"
  fi
  # kind starts its nodes again after a failure; no container of this project starts or restarts by itself (ADR 177).
  docker update --restart=no --memory="$node_memory" --memory-swap="$node_memory" "$node" >/dev/null
  docker inspect --format '{{range .Mounts}}{{if eq .Type "volume"}}{{println .Name}}{{end}}{{end}}' "$node" \
    | sed '/^$/d' >> "$volumes"
  sort -u -o "$volumes" "$volumes"
  echo "  node $node: restart no, memory $node_memory, $(wc -l < "$volumes" | tr -d ' ') anonymous volume(s) noted"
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

# The images compose.yaml pins for the environment's dependencies, by their names there.
pinned() {
  awk -v name="$1" '/^x-base-images:/ { inside = 1; next }
    inside && /^[^ #]/ { exit }
    inside && $1 == name ":" { print $3 }' compose.yaml
}
dependency_images() {
  for name in postgres kafka web-server; do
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
    id=$(docker image inspect --format '{{.Id}}' "$image:latest" 2>/dev/null) \
      || missing "$image:latest" "build it with make up (or make test-stack)."
    ids="$ids $id"
  done
  echo "local-$(echo "$ids" | sha256sum | cut -c1-12)"
}

# Checks that the node holds an image under a reference, with the identifier it has in this machine's Docker.
on_node() {
  expected=$(docker image inspect --format '{{.Id}}' "$1")
  held=$(docker exec "$node" crictl inspecti --output go-template --template '{{.status.id}}' "$2" 2>/dev/null) \
    || { echo "The node does not hold the image $2 after loading it." >&2; exit 1; }
  [ "$held" = "$expected" ] \
    || { echo "The node holds another image under $2 ($held) than this machine's Docker ($expected)." >&2; exit 1; }
}

load() {
  tag=${1:?usage: cluster.sh load <tag>}
  current=$(tag) || exit 1
  [ "$tag" = "$current" ] || { echo "The product's images changed since their tag $tag was drawn: draw it again." >&2; exit 1; }
  # Each dependency under the reference compose.yaml pins; one pinned by its digest too is loaded under its tag, once
  # this machine's image is checked to be that digest (docker save keeps no name for a digest).
  dependencies=""
  for reference in $(dependency_images); do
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
  tagged=""
  for image in $product_images; do
    docker tag "$image:latest" "$image:$tag"
    tagged="$tagged $image:$tag"
  done
  status=0
  # shellcheck disable=SC2086
  "$KIND" load docker-image --name "$cluster" $tagged $dependencies || status=$?
  # The tags were only for the copy: this machine keeps its images under their own names alone.
  for image in $tagged; do docker image rm "$image" >/dev/null; done
  [ "$status" -eq 0 ] || exit "$status"
  for image in $product_images; do on_node "$image:latest" "docker.io/library/$image:$tag"; done
  for name in $dependencies; do
    case "$name" in */*) on_node "$name" "docker.io/$name" ;; *) on_node "$name" "docker.io/library/$name" ;; esac
  done
  echo "  images in the node, as this machine has them: $(echo "$tagged $dependencies" | wc -w | tr -d ' ')"
}

case "${1:-}" in
  create) create ;;
  delete) delete ;;
  gone) gone ;;
  tag) tag ;;
  load) shift; load "$@" ;;
  *) echo "usage: cluster.sh create|delete|gone|tag|load <tag>" >&2; exit 2 ;;
esac

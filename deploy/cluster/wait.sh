#!/bin/sh
# Waits for the local environment's workloads (ADR 203), naming the first that cannot start instead of waiting it out.
#   wait.sh watch <pid>  while the process runs (terraform apply, which waits for the migration jobs), stops it as soon
#                        as a pod of the namespace cannot start: the cluster refuses to create it (Pod Security, a
#                        quota), its image is not in the node, a Secret or a key it reads is missing, it does not stay
#                        up, or a job failed. The reason is in CLUSTER_DIR/failure.txt.
#   wait.sh ready [<seconds>]
#                        waits until every Deployment and StatefulSet of the namespace has all its replicas ready (by
#                        their probes), and every Rollout of the blue-green form is healthy (ADR 225), at most the
#                        seconds given (600 by default); fails at once, the same way, when a pod cannot start.
#   wait.sh check        asks once whether a pod of the namespace cannot start, the same way.
#   wait.sh kafka <name> <user>...
#                        waits until that Kafka of Strimzi's, and each of its users, are ready (ADR 263).
# Only what happens from WAIT_SINCE on counts (an instant in UTC, now by default): an older event or job may belong to an
# earlier attempt.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

failure=$CLUSTER_DIR/failure.txt
since=${WAIT_SINCE:-$(date -u +%Y-%m-%dT%H:%M:%SZ)}

# The pods a controller of the namespace was refused since the start, and why: by an admission (Pod Security, a quota)
# or as invalid. A refusal that passes by itself (a volume of an earlier replica still being deleted) does not count.
refused() {
  kubectl --namespace "$namespace" get events --field-selector type=Warning,reason=FailedCreate --output go-template='{{range .items}}{{or .lastTimestamp .eventTime}} {{.involvedObject.kind}}/{{.involvedObject.name}} {{.message}}{{"\n"}}{{end}}' 2>/dev/null \
    | awk -v since="$since" '$1 >= since && /is forbidden|denied the request|is invalid|exceeded quota/ { $1 = ""; print substr($0, 2); exit }'
}

# One line per container of the namespace's pods that are not being removed: pod, container, restarts, state (its
# reason when waiting or ended), image, and when it last ended (- if it never did).
containers() {
  kubectl --namespace "$namespace" get pods --output go-template='{{range .items}}{{if not .metadata.deletionTimestamp}}{{$pod := .metadata.name}}{{range .status.initContainerStatuses}}{{$pod}} {{.name}} {{.restartCount}} {{if .state.waiting}}{{.state.waiting.reason}}{{else if .state.terminated}}{{.state.terminated.reason}}{{else}}Running{{end}} {{.image}} {{with .lastState.terminated}}{{.finishedAt}}{{else}}-{{end}}{{"\n"}}{{end}}{{range .status.containerStatuses}}{{$pod}} {{.name}} {{.restartCount}} {{if .state.waiting}}{{.state.waiting.reason}}{{else if .state.terminated}}{{.state.terminated.reason}}{{else}}Running{{end}} {{.image}} {{with .lastState.terminated}}{{.finishedAt}}{{else}}-{{end}}{{"\n"}}{{end}}{{end}}{{end}}' 2>/dev/null
}

# The first job of the namespace created since the start that failed, and why. The analysis's own test traffic (the
# version checks of a change of version, ADR 228) is left to the analysis, whose verdict decides the change.
failed_job() {
  kubectl --namespace "$namespace" get jobs --selector 'app.kubernetes.io/component!=version-checks' --output go-template='{{range .items}}{{$job := .metadata}}{{range .status.conditions}}{{if and (eq .type "Failed") (eq .status "True")}}{{$job.creationTimestamp}} {{$job.name}} {{.reason}}{{"\n"}}{{end}}{{end}}{{end}}' 2>/dev/null \
    | awk -v since="$since" '$1 >= since { print $2 " " $3; exit }'
}

# Writes the first pod that cannot start into the failure file, with why; fails when there is one.
check() {
  refusal=$(refused)
  if [ -n "$refusal" ]; then
    echo "The cluster refuses to create a pod: $refusal" > "$failure"
    return 1
  fi
  job=$(failed_job)
  if [ -n "$job" ]; then
    {
      echo "The job ${job%% *} failed (${job#* }): what needs it does not start. Its last lines:"
      kubectl --namespace "$namespace" logs "job/${job%% *}" --tail 20 2>&1 | cut -c1-400 || true
    } > "$failure"
    return 1
  fi
  # A container that restarted three times does not stay up when it last ended since the start: restarts long over (a
  # pod of the cluster that crashed before and runs since) belong to something else.
  containers | awk -v since="$since" '
    $4 ~ /^(ErrImageNeverPull|ErrImagePull|ImagePullBackOff|InvalidImageName)$/ {
      printf "The pod %s cannot start: its image %s is not in the cluster'"'"'s node (%s). Load it: make cluster-up loads every image this machine has.\n", $1, $5, $4; exit 1 }
    $4 ~ /^(CreateContainerConfigError|CreateContainerError|RunContainerError)$/ {
      printf "The pod %s cannot start its container %s (%s): a Secret, a key or a setting it reads is missing; kubectl describe pod %s says which.\n", $1, $2, $4, $1; exit 1 }
    ($3 >= 3 && $6 >= since) || $4 == "CrashLoopBackOff" {
      printf "The pod %s does not stay up: its container %s ended and waits to start again (%s, restarted %s times). Its last lines:\n", $1, $2, $4, $3; print $1 " " $2 > "/dev/stderr"; exit 1 }
  ' > "$failure.new" 2> "$failure.pod" && { rm -f "$failure.new" "$failure.pod"; return 0; }
  if [ -s "$failure.pod" ]; then
    # Its last lines, each cut short: a line of a JSON log can carry a whole stack trace.
    read -r pod container < "$failure.pod"
    { kubectl --namespace "$namespace" logs "$pod" --container "$container" --previous --tail 20 2>&1 \
      || kubectl --namespace "$namespace" logs "$pod" --container "$container" --tail 20 2>&1 || true; } \
      | cut -c1-400 >> "$failure.new"
  fi
  rm -f "$failure.pod"
  mv "$failure.new" "$failure"
  return 1
}

watch() {
  process=${1:?usage: wait.sh watch <pid>}
  rm -f "$failure"
  while kill -0 "$process" 2>/dev/null; do
    if ! check; then
      cat "$failure" >&2
      # Terraform stops on an interrupt once the operations under way end, and Helm's waits for the jobs it started up
      # to its timeout; a second interrupt stops it at once. make cluster-down removes what it left: the namespace and
      # the cluster go with everything in them.
      kill -INT "$process" 2>/dev/null || true
      stop=$(($(date +%s) + 10))
      while kill -0 "$process" 2>/dev/null && [ "$(date +%s)" -lt "$stop" ]; do sleep 1; done
      kill -INT "$process" 2>/dev/null || true
      exit 1
    fi
    sleep 2
  done
}

# The workloads not ready yet: kind/name ready/wanted, or a Rollout's phase while it is not healthy (Argo Rollouts says
# Healthy once its version serves with all its replicas, and Paused while a new one waits), or Unseen while its
# controller has not taken its last change (its phase is then the one before).
pending() {
  kubectl --namespace "$namespace" get "$kinds" --output go-template='{{range .items}}{{if eq .kind "Rollout"}}{{$phase := or .status.phase "New"}}{{if ne (printf "%v" .status.observedGeneration) (printf "%v" .metadata.generation)}}{{.kind}}/{{.metadata.name}} Unseen{{"\n"}}{{else if ne $phase "Healthy"}}{{.kind}}/{{.metadata.name}} {{$phase}}{{"\n"}}{{end}}{{else}}{{$ready := or .status.readyReplicas 0}}{{$updated := or .status.updatedReplicas 0}}{{if or (ne $ready .spec.replicas) (ne $updated .spec.replicas) (ne (or .status.observedGeneration 0) .metadata.generation)}}{{.kind}}/{{.metadata.name}} {{$ready}}/{{.spec.replicas}}{{"\n"}}{{end}}{{end}}{{end}}'
}

ready() {
  limit=${1:-600}
  started=$(date +%s)
  rm -f "$failure"
  kinds=deployments,statefulsets
  if kubectl get customresourcedefinition rollouts.argoproj.io >/dev/null 2>&1; then
    kinds=$kinds,rollouts.argoproj.io
  fi
  while :; do
    if ! check; then
      cat "$failure" >&2
      exit 1
    fi
    waiting=$(pending) || waiting="the namespace $namespace cannot be read"
    if [ -z "$waiting" ]; then
      echo "  every workload is ready ($(( $(date +%s) - started )) s)"
      return 0
    fi
    if [ $(( $(date +%s) - started )) -ge "$limit" ]; then
      echo "Not ready after $limit s:" >&2
      echo "$waiting" | sed 's/^/  /' >&2
      exit 1
    fi
    sleep 2
  done
}

# The operator says when what it makes is ready: the brokers first, then the users, which it gives them.
kafka() {
  name=${1:?usage: wait.sh kafka <name> <user>...}
  shift
  kubectl --namespace "$namespace" wait --for=condition=Ready "kafkas.kafka.strimzi.io/$name" --timeout=420s
  for user in "$@"; do
    kubectl --namespace "$namespace" wait --for=condition=Ready "kafkausers.kafka.strimzi.io/$user" --timeout=120s
  done
}

case "${1:-}" in
  watch) shift; watch "$@" ;;
  ready) shift; ready "$@" ;;
  # Once: fails, the reason in the failure file, when a pod of the namespace cannot start (a change of version asks it
  # while it follows the new version, deploy/cluster/versions.sh).
  check) rm -f "$failure"; check ;;
  kafka) shift; kafka "$@" ;;
  *) echo "usage: wait.sh watch <pid> | ready [<seconds>] | check | kafka <name> <user>..." >&2; exit 2 ;;
esac

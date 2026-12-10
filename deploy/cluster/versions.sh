#!/bin/sh
# The changes of version of the local cluster in the blue-green form (docs/operations/versions.md, ADR 225 to 234).
#   versions.sh change   changes the cluster to the version made of this machine's images: the ones tagged latest,
#                        which make up builds, or the ones tagged CLUSTER_IMAGES; or, with VERSION=<tag>, to a version
#                        the node holds already, as the one before, to go back to it by hand. Terraform loads the images
#                        and applies the chart with their tag, whose migration jobs run first while the version serving
#                        goes on serving.
#                        Argo Rollouts brings the new version up beside it, whole; the API's analysis before measures the
#                        objectives' indicators on the new API alone, with the checks' test traffic through its preview
#                        Service, and only if they hold does the entrance's traffic switch to it, all at once. The
#                        analysis after measures them again with that traffic, for a while; if one breaks, the traffic
#                        goes back to the version before by itself. Once the API's change has held, the worker, the panel
#                        and the simulator switch too (ADR 230, 231). When it does not hold, they never switch, and
#                        Terraform applies the version serving again, so that what it declares is what runs. A change
#                        that fails halfway (its images, its migration, the controller, a pod that cannot start) leaves
#                        the version before serving the same way. Says what happens as it happens, and at the end which
#                        version serves, why it ended so, and what to do next. With VERSION_CHANGE_UNTIL=api it ends
#                        once the API's change held, the worker, the panel and the simulator still waiting beside the
#                        ones that serve, as the rehearsal looks at the panel before it with the API after it (ADR 231).
#   versions.sh finish   switches the worker, the panel and the simulator to the new version once the API's change held:
#                        the end of a change left there.
#   versions.sh status   which version serves, which waits, and what each analysis of the API said.
# The analyses' windows are the ones the cluster was brought up with, which Terraform's state keeps: a change applies
# them again, and refuses a CLUSTER_ANALYSIS that names other ones (ADR 228).
# Each change writes what it saw, one line per event with the second it saw it, into CLUSTER_DIR/versions/last-change.txt,
# which the rehearsal of the changes of version reads (make test-versions, ADR 233).
# change and finish end with 0 when the version asked for serves; 1 when an analysis did not pass and the version before
# serves again, as it served; 2 when the change could not go on or was refused before it began (its images, its
# migration, a pod that cannot start, the controller, the time up, the Rollouts or Terraform that did not follow): what
# serves then is said at the end. make turns every failure into its own 2; the rehearsal calls this script itself.
set -eu
cd "$(dirname "$0")/../.."
# A change keeps the cluster in the blue-green form, with the observability whose Prometheus its analyses ask.
CLUSTER_BLUE_GREEN=on
export CLUSTER_BLUE_GREEN
asked_analysis=${CLUSTER_ANALYSIS:-}
. deploy/cluster/env.sh

release=payments-ledger
api=$release-api
checks_secret=$release-version-checks
changes=$CLUSTER_DIR/versions
log=$changes/last-change.txt
# How long a change may take, its analyses with it: the operating windows' 5 minutes before and 10 after, the starts of
# the new version's pods, and a margin.
limit=${VERSION_CHANGE_SECONDS:-1800}
# How long Argo Rollouts' controller may take to see a change of the Rollouts; whether it did not, in this change.
controller_seconds=60
controller_away=false

say() {
  echo "  $(date +%H:%M:%S) $*"
}

# One event of the change, with the second it was seen, for the rehearsal.
note() {
  echo "$(date +%s) $*" >> "$log"
}

rollouts() {
  kubectl --namespace "$namespace" get rollouts.argoproj.io --output go-template='{{range .items}}{{.metadata.name}}{{"\n"}}{{end}}'
}

# The API's Rollout in one line: its generation and the one the controller saw, its phase, whether it was aborted, the
# pods of the version it wants, of its stable version, of its active and its preview Services, and its analyses before
# and after, each by name and status.
api_state() {
  kubectl --namespace "$namespace" get rollout.argoproj.io "$api" --output go-template='{{.metadata.generation}} {{or .status.observedGeneration "-"}} {{or .status.phase "-"}} {{or .status.abort false}} {{or .status.currentPodHash "-"}} {{or .status.stableRS "-"}} {{with .status.blueGreen}}{{or .activeSelector "-"}} {{or .previewSelector "-"}} {{with .prePromotionAnalysisRunStatus}}{{.name}} {{or .status "Pending"}}{{else}}- -{{end}} {{with .postPromotionAnalysisRunStatus}}{{.name}} {{or .status "Pending"}}{{else}}- -{{end}}{{else}}- - - - - -{{end}}'
}

api_message() {
  kubectl --namespace "$namespace" get rollout.argoproj.io "$api" --output go-template='{{or .status.message ""}}'
}

# The version of a component's pods of that template's hash: their images' tag.
version_of() {
  [ "$2" != "-" ] || { echo "none"; return 0; }
  kubectl --namespace "$namespace" get replicasets --selector "rollouts-pod-template-hash=$2,app.kubernetes.io/component=$1" \
    --output go-template='{{range .items}}{{range .spec.template.spec.containers}}{{.image}}{{"\n"}}{{end}}{{end}}' \
    | head -n 1 | sed 's/@.*//; s/.*://'
}

# The ready replicas of a component's pods of that template's hash, out of those it wants: ready/wanted.
replicas_of() {
  kubectl --namespace "$namespace" get replicasets --selector "rollouts-pod-template-hash=$2,app.kubernetes.io/component=$1" \
    --output go-template='{{range .items}}{{or .status.readyReplicas 0}}/{{.spec.replicas}}{{end}}'
}

# What an analysis said, one line per indicator: its name, its phase, its last measurement and the controller's message.
analysis() {
  kubectl --namespace "$namespace" get analysisruns.argoproj.io "$1" --output go-template='{{range .status.metricResults}}{{.name}} {{.phase}}{{$value := "-"}}{{range .measurements}}{{$value = or .value "-"}}{{end}} {{$value}}{{with .message}} ({{.}}){{end}}{{"\n"}}{{end}}' 2>/dev/null
}

# The Rollouts not healthy, with their phase and the controller's message.
# The Rollouts that are not healthy, or whose last change the controller has not seen (their phase is then its last).
unsettled() {
  kubectl --namespace "$namespace" get rollouts.argoproj.io --output go-template='{{range .items}}{{$phase := or .status.phase "New"}}{{if ne (printf "%v" .status.observedGeneration) (printf "%v" .metadata.generation)}}{{.metadata.name}} Unseen: Argo Rollouts'"'"' controller has not taken its last change{{"\n"}}{{else if ne $phase "Healthy"}}{{.metadata.name}} {{$phase}}{{with .status.message}}: {{.}}{{end}}{{"\n"}}{{end}}{{end}}'
}

# Waits until every Rollout is healthy, asking the cluster, at most the seconds given.
settle() {
  deadline=$(($(date +%s) + $1))
  while :; do
    waiting=$(unsettled) || waiting="the Rollouts of $namespace cannot be read"
    [ -n "$waiting" ] || return 0
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "Not settled after $1 s:" >&2
      echo "$waiting" | sed 's/^/  /' >&2
      return 1
    fi
    sleep 2
  done
}

# The analyses' windows the cluster was brought up with, as Terraform's state keeps them: every change applies the same,
# so that a cluster of the rehearsal's short windows never gets the operating ones in the middle of its changes, nor the
# other way round. A CLUSTER_ANALYSIS that names other ones is refused before anything changes.
windows() {
  created=$(terraform output -raw analysis 2>/dev/null) || created=""
  if [ -z "$created" ]; then
    [ -n "$asked_analysis" ] || {
      echo "Terraform's state does not say with which windows of the analyses the cluster was brought up: name them," \
        "CLUSTER_ANALYSIS=operating or rehearsal." >&2
      exit 2
    }
    created=$asked_analysis
  elif [ -n "$asked_analysis" ] && [ "$asked_analysis" != "$created" ]; then
    echo "The cluster was brought up with the $created windows of the analyses, not CLUSTER_ANALYSIS=$asked_analysis:" \
      "a change keeps them. Leave CLUSTER_ANALYSIS out, or bring the cluster up again with it (make cluster-down, then" \
      "make cluster-up CLUSTER_BLUE_GREEN=on CLUSTER_ANALYSIS=$asked_analysis)." >&2
    exit 2
  fi
  TF_VAR_analysis=$created
  export TF_VAR_analysis
}

# Applies the environment with the product's images of that tag: the migration jobs first, then the chart. Terraform
# waits for the jobs, which fail on their own when a migration does; the Rollouts are followed afterwards.
apply_tag() {
  TF_VAR_images_tag=$1
  export TF_VAR_images_tag
  terraform apply -input=false -auto-approve -compact-warnings -no-color > "$changes/apply.txt" 2>&1
}

# The Secret of the checks' test traffic: made once, through the entrance, by a person and an organization of the
# checks' own (deploy/cluster/version-checks.mjs).
checks_identity() {
  kubectl --namespace "$namespace" get secret "$checks_secret" >/dev/null 2>&1 && return 0
  say "the version checks' identity: an organization, a token and two accounts of their own, through the entrance"
  values=$(one_off --tmpfs /tmp:size=16m --memory 128m --memory-swap 128m --user node \
    --env LEDGER_PANEL_URL="$(entrance_url)" --env NODE_EXTRA_CA_CERTS=/checks/authority.crt \
    --volume "$PWD/deploy/cluster/version-checks.mjs:/checks/version-checks.mjs:ro" \
    --volume "$CLUSTER_DIR/authority.crt:/checks/authority.crt:ro" \
    "$(pinned node)" node /checks/version-checks.mjs) \
    || { echo "The version checks' identity could not be made through the entrance: nothing changed." >&2; exit 2; }
  printf '%s\n' "$values" | kubectl --namespace "$namespace" create secret generic "$checks_secret" \
    --from-env-file=/dev/stdin >/dev/null
  kubectl --namespace "$namespace" label secret "$checks_secret" app.kubernetes.io/part-of=payments-ledger \
    app.kubernetes.io/component=version-checks >/dev/null
}

# Follows the API's change until it holds (0), is undone by Argo Rollouts after an analysis (1), cannot go on (2: a pod
# that cannot start, the controller that does not act, the time up). Says and notes each step as it sees it.
follow_api() {
  applied=$(date +%s)
  shown_phase=""
  shown_before="-"
  shown_after="-"
  up=false
  switched=false
  while :; do
    state=$(api_state) || state=""
    # shellcheck disable=SC2086 # the state's fields are separate words on purpose
    set -- $state
    if [ "$#" -lt 12 ]; then
      problem="the API's Rollout cannot be read"
    else
      generation=$1 observed=$2 phase=$3 aborted=$4 wanted=$5 stable=$6 active=$7 preview=$8
      before_run=$9 before_status=${10} after_run=${11} after_status=${12}
      problem=""
      if [ "$observed" != "$generation" ]; then
        if [ $(($(date +%s) - applied)) -ge "$controller_seconds" ]; then
          problem="Argo Rollouts' controller did not take the change in $controller_seconds s (kubectl --namespace argo-rollouts get pods says whether it runs)"
          controller_away=true
        fi
      else
        if [ "$phase" != "$shown_phase" ]; then
          say "the API: $phase$(message=$(api_message); [ -z "$message" ] || echo ": $message")"
          shown_phase=$phase
        fi
        if [ "$up" = false ] && [ "$wanted" != "$serving" ] && [ "$preview" = "$wanted" ]; then
          ready=$(replicas_of api "$wanted")
          if [ -n "$ready" ] && [ "${ready%/*}" = "${ready#*/}" ] && [ "${ready%/*}" -gt 0 ]; then
            up=true
            note "up $wanted"
            say "the new version is up beside the one serving (the API's pods $wanted): only the checks' traffic reaches it"
          fi
        fi
        if [ "$before_status" != "$shown_before" ]; then
          note "before $before_status $before_run"
          say "the analysis before: $before_status"
          shown_before=$before_status
        fi
        if [ "$switched" = false ] && [ "$active" = "$wanted" ] && [ "$wanted" != "$serving" ]; then
          switched=true
          note "switched $wanted"
          say "the entrance's traffic switched to the new version"
        fi
        if [ "$after_status" != "$shown_after" ]; then
          note "after $after_status $after_run"
          say "the analysis after: $after_status"
          shown_after=$after_status
        fi
        if [ "$switched" = true ] && [ "$active" = "$serving" ]; then
          note "back $serving"
          say "the entrance's traffic went back to the version before"
          switched=back
        fi
        if [ "$phase" = Healthy ] && [ "$stable" = "$wanted" ] && [ "$active" = "$wanted" ]; then
          note "held $wanted"
          return 0
        fi
        if [ "$aborted" = true ] && [ "$active" = "$serving" ]; then
          note "undone $wanted"
          return 1
        fi
        if ! sh deploy/cluster/wait.sh check >/dev/null 2>&1; then
          problem=$(cat "$CLUSTER_DIR/failure.txt")
        fi
      fi
      if [ -z "$problem" ] && [ $(($(date +%s) - applied)) -ge "$limit" ]; then
        problem="the change did not end in $limit s (VERSION_CHANGE_SECONDS)"
      fi
    fi
    if [ -n "$problem" ]; then
      note "stopped $problem"
      say "the change cannot go on: $problem"
      return 2
    fi
    sleep 2
  done
}

# The Rollouts but the API's, each told to switch to its new version once it is up (Argo Rollouts' promoteFull), then
# waited for.
promote_others() {
  for name in $(rollouts | grep -vx "$api"); do
    kubectl --namespace "$namespace" patch rollout.argoproj.io "$name" --type merge --subresource status \
      --patch '{"status":{"promoteFull":true}}' >/dev/null
  done
  settle 600
}

# The worker, the panel and the simulator switched to the version given, once the API's change held, and the end said.
switch_others() {
  if ! promote_others; then
    note "stopped others"
    say "the worker, the panel or the simulator did not switch; the API serves the new version"
    echo "make cluster-versions says which; docs/operations/versions.md says how to finish the change." >&2
    exit 2
  fi
  note "serving $1"
  say "done: the version $1 serves"
}

# The end of a change left once the API's change held (VERSION_CHANGE_UNTIL=api, or a switch of the others that did not
# end): the others switch too.
finish() {
  require_tools
  cluster_exists || { echo "The local cluster is not up." >&2; exit 2; }
  kubectl --namespace "$namespace" get rollout.argoproj.io "$api" >/dev/null 2>&1 \
    || { echo "The local cluster is not in the blue-green form: make cluster-up CLUSTER_BLUE_GREEN=on." >&2; exit 2; }
  # shellcheck disable=SC2046 # the API's state is separate words on purpose
  set -- $(api_state)
  if [ "$3" != Healthy ] || [ "$6" != "$7" ]; then
    echo "The API's change has not held (its Rollout is $3): make cluster-versions says where it is." >&2
    exit 2
  fi
  waiting=$(unsettled)
  if [ -z "$waiting" ]; then
    echo "No change waits to end: every Rollout serves its version."
    exit 0
  fi
  mkdir -p "$changes"
  terraform_init
  tag=$(terraform output -raw images_tag)
  say "the API's change held: the worker, the panel and the simulator switch now"
  switch_others "$tag"
}

# The Rollouts but the API's, each told to give up its new version (Argo Rollouts' abort): the version before goes on.
abort_others() {
  for name in $(rollouts | grep -vx "$api"); do
    kubectl --namespace "$namespace" patch rollout.argoproj.io "$name" --type merge --subresource status \
      --patch '{"status":{"abort":true}}' >/dev/null
  done
}

change() {
  require_tools
  cluster_exists || { echo "The local cluster is not up: make cluster-up CLUSTER_BLUE_GREEN=on." >&2; exit 2; }
  kubectl --namespace "$namespace" get rollout.argoproj.io "$api" >/dev/null 2>&1 \
    || { echo "The local cluster is not in the blue-green form: make cluster-up CLUSTER_BLUE_GREEN=on." >&2; exit 2; }
  waiting=$(unsettled)
  if [ -n "$waiting" ]; then
    echo "A change of version is under way, or was left halfway:" >&2
    echo "$waiting" | sed 's/^/  /' >&2
    if ! echo "$waiting" | grep -q "^$api "; then
      echo "The API's change held: sh deploy/cluster/versions.sh finish switches the others." >&2
    fi
    echo "make cluster-versions says where it is; docs/operations/versions.md says how to finish it or undo it." >&2
    exit 2
  fi
  mkdir -p "$changes"
  terraform_init
  windows
  before=$(terraform output -raw images_tag)
  if [ -n "${VERSION:-}" ]; then
    after=$VERSION
    sh deploy/cluster/cluster.sh held "$after" || {
      echo "The node does not hold the version $after: a change goes to a version made of this machine's images, or to" \
        "one the node holds (make cluster-versions names the one serving)." >&2
      exit 2
    }
  else
    after=$(sh deploy/cluster/cluster.sh tag) \
      || { echo "This machine lacks one of the version's images: nothing changed, and $before goes on serving." >&2; exit 2; }
  fi
  # shellcheck disable=SC2046 # the API's state is separate words on purpose
  set -- $(api_state)
  serving=$6
  if [ "$after" = "$before" ]; then
    echo "The cluster serves this version already: $before."
    exit 0
  fi
  : > "$log"
  checks_identity
  # What wait.sh check counts while it follows the change: what happens from now on, not an earlier attempt's jobs.
  WAIT_SINCE=$(date -u +%Y-%m-%dT%H:%M:%SZ)
  export WAIT_SINCE
  note "from $before $serving"
  say "the version $before serves (the API's pods $serving); changing to $after"
  if ! apply_tag "$after"; then
    note "failed apply"
    say "Terraform could not apply $after: the version before goes on serving. What it said:"
    grep -E 'Error|error|failed' "$changes/apply.txt" | head -n 12 | sed 's/^/    /'
    keep_failed_jobs
    back_to "$before" "the change could not be applied (its images or its migration: $changes/apply.txt says which)"
    say "to go on: correct what failed, as said above, and make cluster-change again"
    exit 2
  fi
  note "applied $after"
  say "applied: the migration jobs ran, and the new version is coming up beside the one serving"
  outcome=0
  follow_api || outcome=$?
  if [ "$outcome" -eq 0 ]; then
    if [ "${VERSION_CHANGE_UNTIL:-}" = api ]; then
      note "waiting others"
      say "the API's change held; the worker, the panel and the simulator wait beside the ones that serve:" \
        "sh deploy/cluster/versions.sh finish switches them"
      return 0
    fi
    say "the API's change held: the worker, the panel and the simulator switch now"
    switch_others "$after"
    return 0
  fi
  # A controller that never took the change has nothing to abort: the Rollouts only go back to what they declared.
  if [ "$controller_away" = false ]; then
    abort_others
    if [ "$outcome" -eq 2 ]; then
      kubectl --namespace "$namespace" patch rollout.argoproj.io "$api" --type merge --subresource status \
        --patch '{"status":{"abort":true}}' >/dev/null 2>&1 || true
    fi
  fi
  # shellcheck disable=SC2046 # the API's state is separate words on purpose
  set -- $(api_state)
  before_run=$9 after_run=${11}
  if [ "$before_run" != "-" ]; then
    say "what the analysis before said ($before_run):"
    analysis "$before_run" | sed 's/^/    /'
  fi
  if [ "$after_run" != "-" ]; then
    say "what the analysis after said ($after_run):"
    analysis "$after_run" | sed 's/^/    /'
  fi
  if [ "$outcome" -eq 1 ]; then
    back_to "$before" "the new version did not hold"
  else
    back_to "$before" "the change could not go on"
  fi
  # 1 when an analysis undid it, 2 when it could not go on.
  exit "$outcome"
}

# The log of each job of the product that failed, kept before the return's own jobs replace it (the migration jobs are
# Helm's hooks, deleted when the next ones are created).
keep_failed_jobs() {
  for job in $(kubectl --namespace "$namespace" get jobs --selector 'app.kubernetes.io/component!=version-checks' \
    --output go-template='{{range .items}}{{$job := .metadata.name}}{{range .status.conditions}}{{if and (eq .type "Failed") (eq .status "True")}}{{$job}}{{"\n"}}{{end}}{{end}}{{end}}'); do
    kubectl --namespace "$namespace" logs "job/$job" --all-containers --tail=200 > "$changes/$job.log" 2>&1 || true
    say "the job $job failed; its log: $changes/$job.log"
    grep -m 3 -E 'ERROR|Exception|ERROR:' "$changes/$job.log" | cut -c1-300 | sed 's/^/    /' || true
  done
}

# Whether an apply that ended in error made what it was asked anyway: after a release that failed, Helm's provider calls
# its own result inconsistent with its plan (the release's revision and values it had planned), although the release is
# the one asked for. Only that error, and a plan that finds nothing to change, say so.
applied_anyway() {
  [ -z "$(grep '^Error: ' "$changes/apply.txt" | grep -v '^Error: Provider produced inconsistent result after apply$')" ] \
    || return 1
  terraform plan -input=false -no-color -compact-warnings -detailed-exitcode > "$changes/plan.txt" 2>&1
}

# Terraform applies the version before again, so that what it declares is what runs, and every Rollout settles on it.
back_to() {
  say "$2: Terraform applies $1 again"
  if ! apply_tag "$1"; then
    if applied_anyway; then
      say "Terraform applied $1 again; its Helm provider called its own result inconsistent ($changes/apply.txt), and a" \
        "plan finds nothing to change"
    else
      note "failed back"
      echo "Terraform could not apply $1 again ($changes/apply.txt says why): the version before still serves, but what Terraform declares is not what runs. docs/operations/versions.md says what to do." >&2
      exit 2
    fi
  fi
  if [ "$controller_away" = true ]; then
    # Nothing of the change ran, and nothing settles the Rollouts until the controller runs again.
    note "serving $1"
    say "the version $1 serves, as before the change: nothing of the change ran, and Terraform declares $1 again. Once" \
      "Argo Rollouts' controller runs (kubectl --namespace argo-rollouts get pods), make cluster-versions shows every" \
      "Rollout healthy on it, and the change can be tried again"
    return 0
  fi
  if ! settle 600; then
    note "failed settle"
    echo "The Rollouts did not settle on $1: docs/operations/versions.md says what to do." >&2
    exit 2
  fi
  note "serving $1"
  say "the version $1 serves, as before the change"
}

status() {
  require_tools
  cluster_exists || { echo "The local cluster is not up." >&2; exit 1; }
  kubectl --namespace "$namespace" get rollout.argoproj.io "$api" >/dev/null 2>&1 \
    || { echo "The local cluster is not in the blue-green form: its changes of version are rolling updates." >&2; exit 1; }
  # shellcheck disable=SC2046 # the API's state is separate words on purpose
  set -- $(api_state)
  phase=$3 active=$7 preview=$8 before_run=$9 before_status=${10} after_run=${11} after_status=${12}
  echo "Serving:  $(version_of api "$active") (the API's pods $active)"
  if [ "$preview" != "-" ] && [ "$preview" != "$active" ]; then
    echo "Waiting:  $(version_of api "$preview") (the API's pods $preview, $(replicas_of api "$preview") ready), reached only by the checks"
  else
    echo "Waiting:  none"
  fi
  message=$(api_message)
  echo "The API:  $phase${message:+: $message}"
  if [ "$before_run" != "-" ]; then
    echo "The analysis before ($before_run): $before_status"
    analysis "$before_run" | sed 's/^/  /'
  fi
  if [ "$after_run" != "-" ]; then
    echo "The analysis after ($after_run): $after_status"
    analysis "$after_run" | sed 's/^/  /'
  fi
  for name in $(rollouts | grep -vx "$api"); do
    kubectl --namespace "$namespace" get rollout.argoproj.io "$name" --output go-template='{{.metadata.name}}: {{or .status.phase "New"}}{{with .status.message}} ({{.}}){{end}}{{"\n"}}'
  done
}

case "${1:-}" in
  change) change ;;
  finish) finish ;;
  status) status ;;
  *) echo "usage: versions.sh change|finish|status" >&2; exit 2 ;;
esac

{{/*
The prefix of every object's name: the release's name, with the chart's added unless the release's holds it already
(a release named payments-ledger gives payments-ledger-api, the name compose gives the API's image). At most 40
characters, which leaves room for the longest suffix.
*/}}
{{- define "payments-ledger.fullname" -}}
{{- if contains .Chart.Name .Release.Name -}}
{{- .Release.Name | trunc 40 | trimSuffix "-" -}}
{{- else -}}
{{- printf "%s-%s" .Release.Name .Chart.Name | trunc 40 | trimSuffix "-" -}}
{{- end -}}
{{- end -}}

{{/* The labels of every object; called with (dict "root" $ "component" "<component>"). */}}
{{- define "payments-ledger.labels" -}}
helm.sh/chart: {{ printf "%s-%s" .root.Chart.Name .root.Chart.Version }}
app.kubernetes.io/name: {{ .root.Chart.Name }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
app.kubernetes.io/version: {{ .root.Chart.AppVersion | quote }}
app.kubernetes.io/component: {{ .component }}
app.kubernetes.io/part-of: payments-ledger
app.kubernetes.io/managed-by: {{ .root.Release.Service }}
{{- end -}}

{{/* The labels a Deployment selects its pods by, and the network policies their pods. */}}
{{- define "payments-ledger.selectorLabels" -}}
app.kubernetes.io/name: {{ .root.Chart.Name }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
app.kubernetes.io/component: {{ .component }}
{{- end -}}

{{/* An image: under the registry when one is named, at the tag, and pinned by its digest when one is given. */}}
{{- define "payments-ledger.image" -}}
{{- $images := .root.Values.images -}}
{{- $name := .image.repository -}}
{{- if $images.registry -}}
{{- $name = printf "%s/%s" (trimSuffix "/" $images.registry) $name -}}
{{- end -}}
{{- $tag := default .root.Chart.AppVersion $images.tag -}}
{{- if .image.digest -}}
{{- printf "%s:%s@%s" $name $tag .image.digest -}}
{{- else -}}
{{- printf "%s:%s" $name $tag -}}
{{- end -}}
{{- end -}}

{{/* The Service names the others reach, short (the Java services look them up in their namespace) and in full (the
panel's web server asks the DNS service for the full name). */}}
{{- define "payments-ledger.apiHost" -}}
{{- printf "%s-api" (include "payments-ledger.fullname" .) -}}
{{- end -}}

{{- define "payments-ledger.simulatorHost" -}}
{{- printf "%s-simulator" (include "payments-ledger.fullname" .) -}}
{{- end -}}

{{- define "payments-ledger.fullHost" -}}
{{- printf "%s.%s.svc.%s" .host .root.Release.Namespace .root.Values.clusterDomain -}}
{{- end -}}

{{/* Where the API and the worker reach the rail and the bank, and where the rail delivers for this ledger. */}}
{{- define "payments-ledger.railUrl" -}}
{{- if .Values.rail.url -}}
{{- .Values.rail.url -}}
{{- else -}}
{{- printf "http://%s:8080" (include "payments-ledger.simulatorHost" .) -}}
{{- end -}}
{{- end -}}

{{- define "payments-ledger.bankUrl" -}}
{{- if .Values.bank.url -}}
{{- .Values.bank.url -}}
{{- else -}}
{{- printf "http://%s:8080" (include "payments-ledger.simulatorHost" .) -}}
{{- end -}}
{{- end -}}

{{- define "payments-ledger.railInboundUrl" -}}
{{- if .Values.rail.inboundUrl -}}
{{- .Values.rail.inboundUrl -}}
{{- else -}}
{{- printf "http://%s:8080/rail/v1" (include "payments-ledger.apiHost" .) -}}
{{- end -}}
{{- end -}}

{{/*
What the chart refuses before it draws anything, with a message that says what and why (ADR 192). The schema has
already refused a value misspelled, of the wrong type or missing (values.schema.json).
- The example values: a Secret whose name ends in -local-only holds the local stack's examples (ADR 160), and the chart
  takes one only where the environment is local.
- The tests' environment, which allows the examples too, is never a deployment's.
- Every consumer of events runs in one worker at least.
- A setting given by its name in an environment block is not one the chart sets itself from a value.
*/}}
{{- define "payments-ledger.validate" -}}
{{- $values := .Values -}}
{{- if eq $values.environment "test" -}}
{{- fail "environment: test is the tests' own environment (ADR 160), never a deployment's: name the environment the services run in (local only on a local cluster)" -}}
{{- end -}}
{{- $examples := list -}}
{{- range $name, $secret := $values.secrets -}}
{{- if hasSuffix "-local-only" $secret.name -}}
{{- $examples = append $examples (printf "secrets.%s.name" $name) -}}
{{- end -}}
{{- end -}}
{{- if and $examples (ne $values.environment "local") -}}
{{- fail (printf "these are the example values of a local cluster: %s name the local stack's example Secrets (names ending in -local-only, ADR 160), which the chart takes only with environment local. On a local cluster, set environment=local; anywhere else, name Secrets of your own." (join ", " $examples)) -}}
{{- end -}}
{{- $all := list "movements-projection" "reconciliation-movements" "webhooks" -}}
{{- $covered := $values.worker.consumers | default $all -}}
{{- range $group := $values.worker.groups -}}
{{- $covered = concat $covered $group.consumers -}}
{{- end -}}
{{- range $consumer := $all -}}
{{- if not (has $consumer $covered) -}}
{{- fail (printf "worker: the consumer %s runs in no worker; name it in worker.consumers or in a group's consumers (an empty worker.consumers runs every consumer)" $consumer) -}}
{{- end -}}
{{- end -}}
{{- $owned := dict
  "api" (list "TZ" "LEDGER_ENVIRONMENT" "LEDGER_WEBHOOKS_INTERNALRECEIVERS" "TELEMETRY_EXPORT_ENABLED" "TELEMETRY_OTLP_ENDPOINT" "SPRING_DATASOURCE_URL" "SPRING_DATASOURCE_USERNAME" "LEDGER_SECRETS_ACTIVEKEY" "LEDGER_IDENTITY_SESSION_COOKIE_SECURE" "LEDGER_TRUSTED_PROXIES" "LEDGER_PAYMENTS_RAIL_URL" "LEDGER_PAYMENTS_RAIL_INBOUNDURL" "LEDGER_PAYOUTS_BANK_URL" "SPRING_KAFKA_BOOTSTRAP_SERVERS" "LEDGER_KAFKA_PROTOCOL" "LEDGER_KAFKA_USER" "LEDGER_EVENTS_RELAY_REPLICATIONFACTOR" "LEDGER_EVENTS_RELAY_MININSYNCREPLICAS")
  "worker" (list "TZ" "LEDGER_ENVIRONMENT" "LEDGER_WEBHOOKS_INTERNALRECEIVERS" "TELEMETRY_EXPORT_ENABLED" "TELEMETRY_OTLP_ENDPOINT" "SPRING_DATASOURCE_URL" "SPRING_DATASOURCE_USERNAME" "LEDGER_SECRETS_ACTIVEKEY" "LEDGER_PAYMENTS_RAIL_URL" "LEDGER_PAYMENTS_RAIL_INBOUNDURL" "LEDGER_PAYOUTS_BANK_URL" "SPRING_KAFKA_BOOTSTRAP_SERVERS" "LEDGER_KAFKA_PROTOCOL" "LEDGER_KAFKA_USER" "LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR" "LEDGER_EVENTS_CONSUMERS_NAMES")
  "simulator" (list "TZ" "LEDGER_ENVIRONMENT" "LEDGER_WEBHOOKS_INTERNALRECEIVERS" "TELEMETRY_EXPORT_ENABLED" "TELEMETRY_OTLP_ENDPOINT" "SPRING_DATASOURCE_URL" "SPRING_DATASOURCE_USERNAME" "RAIL_SECRETS_ACTIVEKEY" "RAIL_PARTICIPANTHOSTS" "RAIL_WEBHOOKRECEIVERSURL")
-}}
{{- range $workload, $names := $owned -}}
{{- range $name := keys (index $values $workload).environment | sortAlpha -}}
{{- if has $name $names -}}
{{- fail (printf "%s.environment.%s is a setting the chart sets itself from its values: see docs/operations/chart.md for the value that sets it" $workload $name) -}}
{{- end -}}
{{- end -}}
{{- end -}}
{{- end -}}

{{/* A variable of the environment read from a Secret: called with (dict "name" "<VARIABLE>" "secret" <reference>). */}}
{{- define "payments-ledger.secretEnv" -}}
- name: {{ .name }}
  valueFrom:
    secretKeyRef:
      name: {{ .secret.name }}
      key: {{ .secret.key }}
{{- end -}}

{{/* How the API or the worker reaches Kafka over TLS with a user of its own (kafka.protocol, ADR 238); nothing in the
clear. Called with (dict "root" $ "user" <its user> "secret" <the reference to its password>). */}}
{{- define "payments-ledger.kafkaSecurity" -}}
{{- if eq .root.Values.kafka.protocol "SASL_SSL" -}}
- name: LEDGER_KAFKA_PROTOCOL
  value: SASL_SSL
- name: LEDGER_KAFKA_USER
  value: {{ .user | quote }}
{{ include "payments-ledger.secretEnv" (dict "name" "LEDGER_KAFKA_PASSWORD" "secret" .secret) }}
{{- end -}}
{{- end -}}

{{/* The authority that signs the database's certificate, when a ConfigMap holds it (database.authority): the volume, and
where the database's URL finds it. */}}
{{- define "payments-ledger.databaseAuthorityMount" -}}
{{- if .Values.database.authority.configMap -}}
- name: database-authority
  mountPath: /etc/payments-ledger/database
  readOnly: true
{{- end -}}
{{- end -}}

{{- define "payments-ledger.databaseAuthorityVolume" -}}
{{- with .Values.database.authority -}}
{{- if .configMap -}}
- name: database-authority
  configMap:
    name: {{ .configMap }}
    items:
      - key: {{ .key }}
        path: {{ .key }}
{{- end -}}
{{- end -}}
{{- end -}}

{{/* The settings every Java service shares (compose's x-java-environment). */}}
{{- define "payments-ledger.javaEnvironment" -}}
{{- $values := .Values -}}
- name: TZ
  value: UTC
- name: LEDGER_ENVIRONMENT
  value: {{ $values.environment | quote }}
{{- if and (eq $values.environment "local") $values.simulator.enabled }}
# Only a local stack names receivers inside its network (ADR 170): the simulator's test receiver.
- name: LEDGER_WEBHOOKS_INTERNALRECEIVERS
  value: {{ include "payments-ledger.simulatorHost" . | quote }}
{{- end }}
- name: TELEMETRY_EXPORT_ENABLED
  value: {{ $values.telemetry.enabled | quote }}
{{- if $values.telemetry.enabled }}
- name: TELEMETRY_OTLP_ENDPOINT
  value: {{ $values.telemetry.otlpEndpoint | quote }}
{{- end }}
{{- end -}}

{{/* Settings given by their names in a workload's environment block, after the chart's own. */}}
{{- define "payments-ledger.extraEnvironment" -}}
{{- range $name := keys . | sortAlpha }}
- name: {{ $name }}
  value: {{ index $ $name | quote }}
{{- end }}
{{- end -}}

{{/* The pod's security: a user without privileges, the runtime's default profile of system calls (ADR 177). */}}
{{- define "payments-ledger.podSecurityContext" -}}
runAsNonRoot: true
runAsUser: {{ .user }}
runAsGroup: {{ .user }}
seccompProfile:
  type: RuntimeDefault
{{- end -}}

{{/* The container's security, as compose runs every service (ADR 177): a read-only root, no capability, no privilege
gained. */}}
{{- define "payments-ledger.securityContext" -}}
runAsNonRoot: true
allowPrivilegeEscalation: false
privileged: false
readOnlyRootFilesystem: true
capabilities:
  drop:
    - ALL
seccompProfile:
  type: RuntimeDefault
{{- end -}}

{{/* The probes of a Java service (ADR 190): its start, given as long as compose gives it; its life, which asks nothing
of its dependencies; and its readiness, which asks the database (and Kafka, for the worker). */}}
{{- define "payments-ledger.javaProbes" -}}
startupProbe:
  httpGet:
    path: /actuator/health/liveness
    port: http
  periodSeconds: 2
  timeoutSeconds: 3
  failureThreshold: 60
livenessProbe:
  httpGet:
    path: /actuator/health/liveness
    port: http
  periodSeconds: 10
  timeoutSeconds: 3
  failureThreshold: 3
readinessProbe:
  httpGet:
    path: /actuator/health/readiness
    port: http
  periodSeconds: 5
  timeoutSeconds: 3
  failureThreshold: 3
{{- end -}}

{{/* A Java service's stop (ADR 190): the pod leaves its Service's endpoints, then 10 seconds later gets its stop signal,
and Spring Boot's graceful phase has 30 seconds to finish what is running; the grace period covers both with a margin,
as compose's stop_grace_period does. The images have no shell: the sleep is the kubelet's own. */}}
{{- define "payments-ledger.javaLifecycle" -}}
preStop:
  sleep:
    seconds: 10
{{- end -}}

{{/* Spreading the pods of a workload over the cluster's nodes, as far as there are nodes, each version's pods on their
own (the label of the version's ReplicaSet: a Deployment's, or a Rollout's in the blue-green form); called with (dict
"root" $ "selector" <the workload's selector labels>). */}}
{{- define "payments-ledger.spread" -}}
- maxSkew: 1
  topologyKey: kubernetes.io/hostname
  whenUnsatisfiable: ScheduleAnyway
  labelSelector:
    matchLabels:
      {{- .selector | nindent 6 }}
  matchLabelKeys:
    - {{ ternary "rollouts-pod-template-hash" "pod-template-hash" (eq (include "payments-ledger.blueGreen" .root) "true") }}
{{- end -}}

{{/* Whether the services change version blue-green (versionChange.strategy, ADR 225): "true", or nothing. */}}
{{- define "payments-ledger.blueGreen" -}}
{{- if eq .Values.versionChange.strategy "blueGreen" -}}true{{- end -}}
{{- end -}}

{{/* The kind of a service's workload: a Deployment, or in the blue-green form a Rollout of Argo Rollouts (ADR 226), whose
pods are the same. */}}
{{- define "payments-ledger.workloadKind" -}}
{{- if include "payments-ledger.blueGreen" . -}}
apiVersion: argoproj.io/v1alpha1
kind: Rollout
{{- else -}}
apiVersion: apps/v1
kind: Deployment
{{- end -}}
{{- end -}}

{{/* How a new version of a service's pods takes the place of the running one; called with (dict "root" $ "rolling" <the
Deployment's strategy, as YAML> "active" <the Service that sends it its traffic> "preview" <the Service of the new
version alone, or ""> "analysis" <whether the analyses decide the switch>). The default form replaces the pods by the
Deployment's strategy. The blue-green form (ADR 225) brings the new version up beside the one that serves, one replica
until it takes the traffic, and switches the Service at once: the API by itself once the analysis before holds (ADR 228),
with the old version kept until the analysis after holds and given the traffic back if it breaks; the others when the
change command promotes them, after the API's change held (ADR 231). A version that makes no progress for ten minutes is
retired; the API's analysis before runs inside that time (its pods come up, then it measures), so a longer window before
lengthens it: never less than the window and five minutes. */}}
{{- define "payments-ledger.versionStrategy" -}}
{{- $fullname := include "payments-ledger.fullname" .root -}}
{{- if include "payments-ledger.blueGreen" .root -}}
progressDeadlineSeconds: {{ max 600 (add (int .root.Values.versionChange.blueGreen.beforeSeconds) 300) }}
progressDeadlineAbort: true
strategy:
  blueGreen:
    activeService: {{ .active }}
    {{- with .preview }}
    previewService: {{ . }}
    {{- end }}
    previewReplicaCount: 1
    {{- if .analysis }}
    autoPromotionEnabled: true
    prePromotionAnalysis:
      templates:
        - templateName: {{ $fullname }}-before
      args:
        - name: hash
          valueFrom:
            podTemplateHashValue: Latest
    postPromotionAnalysis:
      templates:
        - templateName: {{ $fullname }}-after
      args:
        - name: hash
          valueFrom:
            podTemplateHashValue: Latest
    {{- else }}
    autoPromotionEnabled: false
    {{- end }}
{{- else -}}
strategy:
  {{- .rolling | nindent 2 }}
{{- end -}}
{{- end -}}

{{/* The Deployment's strategy of the services that run side by side: one new pod at a time, none away before it is
ready. */}}
{{- define "payments-ledger.oneAtATime" -}}
type: RollingUpdate
rollingUpdate:
  maxUnavailable: 0
  maxSurge: 1
{{- end -}}

{{/* A rule of egress towards a destination of the values ({to, ports}): its ports, towards its peers, or towards any
address when it names none. */}}
{{- define "payments-ledger.egress" -}}
- ports:
    {{- range .ports }}
    - port: {{ . }}
      protocol: TCP
    {{- end }}
  {{- with .to }}
  to:
    {{- toYaml . | nindent 4 }}
  {{- end }}
{{- end -}}

{{/* The rule of egress towards the rail and the bank: the simulator's pods where the chart deploys it, else
networkPolicy.rail. Called with (dict "root" $ "selector" <the simulator's selector labels>). */}}
{{- define "payments-ledger.railEgress" -}}
{{- if .root.Values.simulator.enabled -}}
- ports:
    - port: 8080
      protocol: TCP
  to:
    - podSelector:
        matchLabels:
          {{- .selector | nindent 10 }}
{{- else -}}
{{- include "payments-ledger.egress" .root.Values.networkPolicy.rail -}}
{{- end -}}
{{- end -}}

{{/* The rule of egress towards the DNS service: its ports over UDP and TCP. */}}
{{- define "payments-ledger.dnsEgress" -}}
- ports:
    {{- range .ports }}
    - port: {{ . }}
      protocol: UDP
    - port: {{ . }}
      protocol: TCP
    {{- end }}
  {{- with .to }}
  to:
    {{- toYaml . | nindent 4 }}
  {{- end }}
{{- end -}}

{{/* The panel's web server's conf.d/upstreams.conf on a cluster: the cluster's DNS service, asked again at each request
(nginx does not use the search domains, so the API's Service is named in full). */}}
{{- define "payments-ledger.webUpstreams" -}}
# Where the panel's web server finds the API on the cluster (deploy/chart, ADR 190).
resolver {{ .Values.web.resolver }} valid=10s ipv6=off;
set $api_upstream http://{{ include "payments-ledger.fullHost" (dict "root" . "host" (include "payments-ledger.apiHost" .)) }}:8080;
{{- end -}}

{{/* The panel's web server's conf.d/simulator.conf on a cluster: the image's web/nginx/conf.d/simulator.conf, with the
simulator's Service, where the chart deploys the simulator; nothing elsewhere. */}}
{{- define "payments-ledger.webSimulator" -}}
{{- if .Values.simulator.enabled -}}
# The simulated rail's own API, for the panel's Simulator section, as web/nginx/conf.d/simulator.conf forwards it.
location /simulator/api/ {
    error_log /dev/stderr crit;
    set $simulator_upstream http://{{ include "payments-ledger.fullHost" (dict "root" . "host" (include "payments-ledger.simulatorHost" .)) }}:8080;
    rewrite ^/simulator/(.*)$ /$1 break;
    proxy_pass $simulator_upstream;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_set_header Host $http_host;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_read_timeout 60s;
    client_max_body_size 64k;
}
{{- else -}}
# No simulator in this release: the panel's Simulator section is not forwarded.
{{- end -}}
{{- end -}}

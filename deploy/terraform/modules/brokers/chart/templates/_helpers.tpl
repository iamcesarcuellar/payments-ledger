{{/* What every pool of Kafka's nodes says alike: what each node may take, its volume, and one of them on each node of the
cluster. */}}
{{- define "brokers.pool" -}}
resources: {{- toYaml .pool.resources | nindent 2 }}
jvmOptions:
  -Xms: {{ .pool.heap }}
  -Xmx: {{ .pool.heap }}
storage:
  type: jbod
  volumes:
    - id: 0
      type: persistent-claim
      class: standard
      size: {{ .size }}
      deleteClaim: true
      kraftMetadata: shared
template:
  pod:
    terminationGracePeriodSeconds: 60
    affinity:
      podAntiAffinity:
        requiredDuringSchedulingIgnoredDuringExecution:
          - topologyKey: kubernetes.io/hostname
            labelSelector:
              matchLabels:
                strimzi.io/cluster: {{ .root.Release.Name }}
                strimzi.io/pool-name: {{ .name }}
{{- end -}}

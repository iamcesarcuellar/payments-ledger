#!/bin/sh
# The sheet of the machine (make machine, docs/performance/README.md, ADR 258), in JSON on the standard output: the
# processor, the memory, the disk, the system, Docker, and the limits of each container of this project that runs. Every
# run of the load or of the chaos keeps one, taken as it starts. Of whatever else runs in this machine's Docker it says
# only how much, never what: how many containers, the memory they hold and the processor time they take over two seconds.
set -eu
LC_ALL=C
export LC_ALL

# A JSON string.
text() {
  printf '%s' "$1" | awk 'BEGIN { printf "\"" } { gsub(/\\/, "\\\\"); gsub(/"/, "\\\""); gsub(/\t/, " "); printf "%s%s", (NR > 1 ? " " : ""), $0 } END { printf "\"" }'
}

field() {
  sed -n "s/^$1[[:space:]]*: *//p" /proc/cpuinfo | sort -u | head -n 1
}

kilobytes() {
  awk -v name="$1:" '$1 == name { print $2 }' /proc/meminfo
}

# The control group of a container, where the kernel counts what it uses.
group() {
  for folder in "/sys/fs/cgroup/system.slice/docker-$1.scope" "/sys/fs/cgroup/docker/$1"; do
    if [ -d "$folder" ]; then
      echo "$folder"
      return
    fi
  done
}

# The processor time, in microseconds, of the containers whose full identifiers are given.
spent() {
  total=0
  for id in "$@"; do
    folder=$(group "$id")
    [ -n "$folder" ] || continue
    total=$((total + $(awk '$1 == "usage_usec" { print $2 }' "$folder/cpu.stat")))
  done
  echo "$total"
}

root=$(docker info --format '{{.DockerRootDir}}')
# The disk that holds Docker's data, or the repository's when Docker's folder cannot be looked into.
place=$root
df -P "$place" >/dev/null 2>&1 || place=.
device=$(df -P "$place" | awk 'NR == 2 { print $1 }')
virtual=""
case "$(uname -r)" in *icrosoft*) virtual="WSL 2, a virtual machine of Windows: its disk is a file there" ;; esac

own=$(docker ps --no-trunc --quiet --filter label=com.docker.compose.project=payments-ledger)
nodes=$(docker ps --no-trunc --quiet --filter label=io.x-k8s.kind.cluster=payments-ledger)
others=""
for id in $(docker ps --no-trunc --quiet); do
  case " $(echo $own $nodes) " in
    *" $id "*) ;;
    *) others="$others $id" ;;
  esac
done
held=0
for id in $others; do
  folder=$(group "$id")
  [ -z "$folder" ] || held=$((held + $(cat "$folder/memory.current")))
done
# shellcheck disable=SC2086 # the other containers are separate words on purpose
before=$(spent $others)
at=$(date +%s%N)
sleep 2
# shellcheck disable=SC2086 # the other containers are separate words on purpose
after=$(spent $others)
share=$(awk -v used="$((after - before))" -v nanoseconds="$(($(date +%s%N) - at))" \
  'BEGIN { printf "%.2f", used * 1000 / nanoseconds }')

cat << EOF
{
  "taken": $(text "$(date -u +%Y-%m-%dT%H:%M:%SZ)"),
  "commit": $(text "$(git rev-parse HEAD)$(git diff --quiet HEAD -- . ':(exclude)docs' ':(exclude)*.md' || echo ' with changes not committed')"),
  "processor": {
    "model": $(text "$(field 'model name')"),
    "cores": $(text "$(field 'cpu cores')"),
    "logical": $(nproc)
  },
  "memory": {
    "totalMiB": $(($(kilobytes MemTotal) / 1024)),
    "availableMiB": $(($(kilobytes MemAvailable) / 1024)),
    "swapMiB": $(($(kilobytes SwapTotal) / 1024))
  },
  "disk": {
    "device": $(text "$device"),
    "filesystem": $(text "$(df -PT "$place" | awk 'NR == 2 { print $2 }')"),
    "sizeGiB": $(df -Pk "$place" | awk 'NR == 2 { printf "%d", $2 / 1048576 }'),
    "freeGiB": $(df -Pk "$place" | awk 'NR == 2 { printf "%d", $4 / 1048576 }')
  },
  "system": {
    "name": $(text "$(sed -n 's/^PRETTY_NAME="\(.*\)"$/\1/p' /etc/os-release)"),
    "kernel": $(text "$(uname -r)"),
    "virtual": $(text "$virtual"),
    "load": $(text "$(cut -d ' ' -f 1-3 /proc/loadavg)")
  },
  "docker": {
    "version": $(text "$(docker version --format '{{.Server.Version}}')"),
    "storage": $(text "$(docker info --format '{{.Driver}}')"),
    "processors": $(docker info --format '{{.NCPU}}'),
    "memoryMiB": $(($(docker info --format '{{.MemTotal}}') / 1048576))
  },
  "otherContainers": {
    "running": $(echo $others | wc -w | tr -d ' '),
    "memoryMiB": $((held / 1048576)),
    "processors": $share
  },
  "containers": [
$(for id in $own $nodes; do
  docker inspect --format '{{.Name}}|{{.Config.Image}}|{{.HostConfig.Memory}}|{{.HostConfig.NanoCpus}}|{{.HostConfig.PidsLimit}}' "$id"
done | sort | awk -F '|' '
  { if (NR > 1) printf ",\n"
    pids = $5 ~ /^[0-9]+$/ ? $5 : 0
    printf "    {\"name\": \"%s\", \"image\": \"%s\", \"memoryMiB\": %d, \"processors\": %.2f, \"processes\": %d}",
      substr($1, 2), $2, $3 / 1048576, $4 / 1e9, pids }
  END { if (NR) printf "\n" }')
  ]
}
EOF

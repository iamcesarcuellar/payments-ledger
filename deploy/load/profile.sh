#!/bin/sh
# make load-profile (docs/performance/README.md): where the API's processor time goes at one step of the load, and the time of
# the consumer that writes the movements. It brings up the load's stack with a flight recording of each Java service
# (LOAD_PROFILE=on, which gives their containers more memory), runs the step, removes the stack, and reads two of the
# recordings with the JDK's own program, in a container of the image the sources are compiled in. It leaves in
# target/load/<run>/profile/figures.json:
#   - of the API's first instance, whose code its threads were running in the samples taken while the step ran, and what the
#     JVM had taken outside of its heap. A sample counts once, for the innermost of the parts below in its stack: what that
#     part runs, with what it calls of the JDK's;
#   - of the worker, what the thread that writes the movements did with its time.
#   PROFILE_RATE=<requests a second>   the step: 600 by default.
set -eu
cd "$(dirname "$0")/../.."

rate=${PROFILE_RATE:-600}
LOAD_RUN=${LOAD_RUN:-$(date -u +%Y%m%dT%H%M%SZ)}
export LOAD_RUN
folder=target/load/$LOAD_RUN
image=$(awk 'toupper($1) == "FROM" && $2 ~ /temurin.*-jdk-/ { print $2; exit }' backend/Dockerfile)

# A one-off container of the JDK's: <user> <docker's options>... <image> <command>...
jdk() {
  user=$1
  shift
  docker run --rm --name payments-ledger-profile --network none --read-only --cap-drop ALL \
    --security-opt no-new-privileges --user "$user" --memory 2g --memory-swap 2g --tmpfs /tmp:size=1g --env TZ=UTC "$@"
}

# The recordings belong to the user the services run as, and only it can remove them.
forget() {
  [ ! -d target/load/jvm ] || jdk "$(docker image inspect --format '{{.Config.User}}' payments-ledger-api)" \
    --volume "$PWD/target/load/jvm:/jvm" "$image" find /jvm -mindepth 2 -delete
}

trap 'sh deploy/load/load.sh down' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
forget
LOAD_PROFILE=on sh deploy/load/load.sh up
LOAD_PROFILE=on STEPS=$rate sh deploy/load/load.sh run steps
sh deploy/load/load.sh down

# What the recording of a service says, but for its last piece, which the JVM had not ended when it was stopped: <service>
# <commands that read it>.
rm -rf "$folder/profile"
recorded() {
  pieces=$folder/profile/pieces
  mkdir -p "$pieces"
  recording=$(find "target/load/jvm/$1" -mindepth 1 -maxdepth 1 -type d | sort | tail -n 1)
  find "$recording" -name '*.jfr' | sort | sed '$d' | while read -r piece; do cp "$piece" "$pieces/"; done
  [ -n "$(ls "$pieces")" ] || { echo "$1 left no recording in target/load/jvm/$1." >&2; exit 1; }
  jdk "$(id -u):$(id -g)" --volume "$PWD/$pieces:/pieces:ro" "$image" \
    sh -c "jfr assemble /pieces /tmp/all.jfr >/dev/null && $2" > "$folder/profile/$1.txt"
  rm -rf "$pieces"
}
recorded stack-api 'jfr print --events jdk.ExecutionSample --stack-depth 64 /tmp/all.jfr \
  && jfr print --events jdk.NativeMemoryUsage /tmp/all.jfr && jfr summary /tmp/all.jfr'
recorded stack-worker 'jfr print --events jdk.ExecutionSample,jdk.NativeMethodSample --stack-depth 64 /tmp/all.jfr'

# When the load of the step began and ended, as the recording writes its times.
instant() {
  sed -n "/\"window\"/,/}/s/.*\"$1\": \"[^T]*T\([0-9:.]*\)Z\".*/\1/p" "$folder/steps-$rate/figures.json"
}
from=$(instant from)
to=$(instant to)

awk -v from="$from" -v to="$to" -v run="$LOAD_RUN" -v rate="$rate" '
  BEGIN {
    # Each part, with the packages of its code; a package inside of another comes before it.
    packages = split("telemetry net.ttddyy io.opentelemetry io.micrometer org.springframework.boot.micrometer okhttp3;" \
      "security org.springframework.security;spring org.springframework;product com.iamcesarcuellar;" \
      "tomcat org.apache.tomcat org.apache.coyote org.apache.catalina jakarta.servlet;driver org.postgresql;" \
      "hibernate org.hibernate org.antlr;json tools.jackson;kafka org.apache.kafka", part, ";")
    for (i = 1; i <= packages; i++) {
      words = split(part[i], word, " ")
      name[++names] = word[1]
      for (j = 2; j <= words; j++) { start[++starts] = word[j] "."; of[starts] = word[1] }
    }
    name[++names] = "rest"
  }
  /^jdk\./ { event = $1; whose = "rest"; inside = 0 }
  event == "jdk.ExecutionSample" && $1 == "startTime" { inside = ($3 >= from && $3 <= to) }
  event == "jdk.ExecutionSample" && whose == "rest" && / line: / {
    for (i = 1; i <= starts; i++) if (index($1, start[i]) == 1) { whose = of[i]; break }
  }
  event == "jdk.ExecutionSample" && /^}/ && inside { samples++; count[whose]++ }
  event == "jdk.NativeMemoryUsage" && $1 == "type" { type = $0; gsub(/.*= "|".*/, "", type) }
  event == "jdk.NativeMemoryUsage" && $1 == "committed" { size = $3; unit = $4
    held[type] = size * (unit == "GB" ? 1024 : unit == "MB" ? 1 : unit == "kB" ? 1 / 1024 : 1 / 1048576) }
  $1 == "jdk.VirtualThreadPinned" && NF == 3 { pinned = $2 }
  $1 == "jdk.JavaMonitorEnter" && NF == 3 { monitors = $2 }
  END {
    if (samples == 0) { print "No sample was taken while the step ran." > "/dev/stderr"; exit 1 }
    printf "{\"run\": \"%s\", \"rate\": %d, \"samples\": %d, \"pinnedVirtualThreads\": %d, \"waitsForMonitors\": %d,\n \"parts\": {", run, rate, samples, pinned, monitors
    for (i = 1; i <= names; i++) printf "%s\"%s\": %.3f", (i > 1 ? ", " : ""), name[i], count[name[i]] / samples
    printf "},\n \"besideTheHeapMiB\": {"
    for (type in held) if (type != "Java Heap" && held[type] >= 1) printf "%s\"%s\": %.1f", (n++ ? ", " : ""), type, held[type]
    print "},"
  }' "$folder/profile/stack-api.txt" > "$folder/profile/figures.json"

# What the thread that writes the movements did with its time. While it runs, there is a sample of it every 20 milliseconds.
# While it waits for something outside of the JVM, there is one when its turn comes among the threads that do: some always do,
# so the thread with the most samples had one at each turn.
awk -v from="$from" -v to="$to" '
  /^jdk\./ { event = $1; inside = 0; whose = ""; stack = "" }
  $1 == "startTime" { inside = ($3 >= from && $3 <= to); time = $3 }
  $1 == "sampledThread" { whose = $0 }
  / line: / { stack = stack " " $1 }
  /^}/ && inside {
    split(time, part, ":")
    last = part[1] * 3600 + part[2] * 60 + part[3]
    if (first == "") first = last
    if (event == "jdk.NativeMethodSample" && ++turn[whose] > turns) turns = turn[whose]
    if (whose !~ /"event-consumer-movements-projection"/) next
    if (event == "jdk.ExecutionSample") running++
    else if (stack ~ /PgConnection\.commit/) waits["commit"]++
    else if (stack ~ /org\.postgresql\./) waits["statement"]++
    else if (stack ~ /KafkaConsumer\.commitSync/) waits["kafka"]++
    else if (stack ~ /KafkaConsumer\.poll/) waits["events"]++
  }
  END {
    if (running == 0 || turns == 0 || last == first) { print "The consumer that writes the movements left no sample." > "/dev/stderr"; exit 1 }
    printf " \"consumer\": {\"running\": %.3f, \"statement\": %.3f, \"commit\": %.3f, \"kafka\": %.3f, \"events\": %.3f}}\n",
      running * 0.02 / (last - first), waits["statement"] / turns, waits["commit"] / turns, waits["kafka"] / turns, waits["events"] / turns
  }' "$folder/profile/stack-worker.txt" >> "$folder/profile/figures.json"
cp "$folder/steps-$rate/machine.json" "$folder/profile/machine.json"
forget
cat "$folder/profile/figures.json"

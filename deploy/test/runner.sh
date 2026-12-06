#!/bin/sh
# How fast the machine that runs the checks is, by measures that do not depend on the product's code (ADR 237), for the
# summaries of the long runs (make test-stack, test-web, test-cluster and test-versions): two runs are compared by them
# before a difference between their times is read as the code's. Nothing here is a check: a measure that cannot be taken
# says so, and the run goes on.
#   sh deploy/test/runner.sh                  the processor, and how long a fixed count takes the shell, on one processor
#                                             and on all of them at once;
#   sh deploy/test/runner.sh kafka <instant>  how long Kafka's first start took: from the instant its container started
#                                             to its own line that the server started, the first one in its log, which
#                                             comes with timestamps on the standard input.
set -u
LC_ALL=C
export LC_ALL

between() {
  awk -v from="$1" -v to="$2" 'BEGIN { printf "%.2f", (to - from) / 1e9 }'
}

if [ "${1:-}" = kafka ]; then
  began=${2:-}
  ended=$(grep -m 1 'Kafka Server started' | cut -d ' ' -f 1)
  if [ -n "$began" ] && [ -n "$ended" ] && began=$(date -d "$began" +%s%N) && ended=$(date -d "$ended" +%s%N); then
    echo "the runner: Kafka's first start took $(between "$began" "$ended") s"
  else
    echo "the runner: Kafka's first start could not be measured"
  fi
  exit 0
fi

count() {
  n=0
  while [ "$n" -lt 2000000 ]; do n=$((n + 1)); done
}

processors=$(nproc)
model=$(sed -n 's/^model name[[:space:]]*: //p' /proc/cpuinfo | head -n 1)
began=$(date +%s%N)
count
alone=$(date +%s%N)
at=0
while [ "$at" -lt "$processors" ]; do
  count &
  at=$((at + 1))
done
wait
together=$(date +%s%N)
echo "the runner: ${model:-unknown processor}, $processors processors; a fixed count took $(between "$began" "$alone") s on one and $(between "$alone" "$together") s on all at once"

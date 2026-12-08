#!/bin/sh
# What each container uses, second by second, as the kernel counts it in the container's control group: the processor
# time and how long it was kept waiting for one, the memory, the processes and the disk. It asks nothing of Docker while
# it watches, so it barely weighs on what it measures, and goes on until it is stopped. A container that stops and starts
# again is read again from then on, its counters from zero. With each sample goes how long the machine had been up, in
# seconds, which tells when its clock jumped (clock.mjs).
# Usage: sh deploy/load/watch.sh <file of lines "container control-group"> <file it writes, in CSV>
set -eu
LC_ALL=C
export LC_ALL

exec awk -v list="$1" '
  function only(file, value) {
    value = 0
    if ((getline value < file) < 1) value = 0
    close(file)
    return value + 0
  }
  function read(file, values, line, part) {
    split("", values)
    while ((getline line < file) > 0) {
      split(line, part, " ")
      values[part[1]] = part[2]
    }
    close(file)
  }
  BEGIN {
    while ((getline line < list) > 0) {
      split(line, part, " ")
      count++
      name[count] = part[1]
      folder[count] = part[2]
    }
    close(list)
    # "own" is the memory of its own, shared memory included; "cache", the files it read that the kernel keeps.
    print "at,container,cpu_usec,throttled_usec,cpu_waiting_usec,memory,own,cache,processes,read_bytes,written_bytes,uptime"
    clock = "date +%s%3N"
    while (1) {
      clock | getline at
      close(clock)
      uptime = only("/proc/uptime")
      for (i = 1; i <= count; i++) {
        read(folder[i] "/cpu.stat", cpu)
        if (!("usage_usec" in cpu)) continue
        read(folder[i] "/memory.stat", memory)
        waiting = 0
        if ((getline line < (folder[i] "/cpu.pressure")) > 0) {
          sub(/.*total=/, "", line)
          waiting = line + 0
        }
        close(folder[i] "/cpu.pressure")
        input = output = 0
        while ((getline line < (folder[i] "/io.stat")) > 0) {
          fields = split(line, part, " ")
          for (j = 2; j <= fields; j++) {
            if (part[j] ~ /^rbytes=/) input += substr(part[j], 8)
            if (part[j] ~ /^wbytes=/) output += substr(part[j], 8)
          }
        }
        close(folder[i] "/io.stat")
        printf "%s,%s,%s,%s,%d,%d,%s,%s,%d,%d,%d,%.2f\n", at, name[i], cpu["usage_usec"], cpu["throttled_usec"] + 0, waiting,
          only(folder[i] "/memory.current"), memory["anon"] + memory["shmem"], memory["file"] - memory["shmem"],
          only(folder[i] "/pids.current"), input, output, uptime
      }
      fflush()
      if (system("sleep 1") != 0) exit
    }
  }' > "$2"

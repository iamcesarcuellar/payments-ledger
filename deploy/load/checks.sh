# The checks of the database after a run (checks.sql), for load.sh and for deploy/chaos/chaos.sh, which read it in their own ways.
#   checked <function that runs psql> <when the run began> <file> <seconds>
# leaves in the file what each check found, and says which ones did not hold: nothing, when they all did.
#
# The product's jobs tell events of their own at any moment, and one that is on its way is not one that was lost. So the checks
# are read in one transaction with how many events wait in it (waiting.sql). When none waits, every check must hold. While one
# does, the checks of the events, and of the movements that come from them, are left for another reading, within those seconds
# at most; the others must hold in each.
checked() {
  deadline=$(($(date +%s) + $4))
  while :; do
    if ! { echo 'BEGIN ISOLATION LEVEL REPEATABLE READ, READ ONLY;'; cat deploy/load/waiting.sql deploy/load/checks.sql; echo 'COMMIT;'; } \
      | "$1" --set=since="$2" > "$3.part" 2>&1 || [ "$(wc -l < "$3.part")" -lt 10 ]; then
      mv "$3.part" "$3"
      echo "not all of them ran (see $3)"
      return
    fi
    waiting=$(head -n 1 "$3.part")
    tail -n +2 "$3.part" > "$3"
    rm "$3.part"
    [ "$(date +%s)" -lt "$deadline" ] || waiting=0
    found=$(awk -F '|' -v waiting="$waiting" '$2 != 0 && (waiting == 0 || $1 !~ /^(events|movements) /) {
      printf "%s%s: %s", (n++ ? ", " : ""), $1, $2 }' "$3")
    if [ -n "$found" ] || [ "$waiting" = 0 ]; then
      echo "$found"
      return
    fi
    sleep 1
  done
}

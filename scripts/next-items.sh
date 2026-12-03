#!/usr/bin/env bash
# Lists the roadmap items that can be started now, each with the command that
# starts a Claude session for it, and the items already in progress. Everything
# under "Ready to start" can run at the same time; items that would change the
# same area (see Areas in the roadmap) are listed separately.
#
# Reads docs/roadmap.md and the item branches from the remote, so the answer is
# the same in every worktree. An item is in progress when its item/<ID>-* branch
# has been pushed and the roadmap on main does not say `done` yet.
set -euo pipefail
cd "$(dirname "$0")/.."

git fetch --quiet --prune origin || echo "warning: fetch failed, showing the last known state" >&2

{
  git for-each-ref --format='%(refname:lstrip=3)' 'refs/remotes/origin/item/'
  git show origin/main:docs/roadmap.md
} | awk -F' *[|] *' '
  /^item\// { id = $0; sub(/^item\//, "", id); sub(/-.*/, "", id); branch[id] = $0; next }

  # Areas row: | Area | Items |
  /^## / { in_areas = ($0 == "## Areas") }
  in_areas && $3 ~ /^[ML][0-9]*[.]/ {
    count = split($3, list, /, */)
    for (i = 1; i <= count; i++) area[list[i]] = $2
    next
  }

  # Roadmap row: | ID | Item | Status | Depends on | Blocks | Spec | Notes |
  $2 ~ /^[ML][0-9]*[.][0-9]+$/ {
    ids[++n] = $2; title[$2] = $3; status[$2] = $4; deps[$2] = $5; notes[$2] = $8
    if ($2 ~ /^M/) { scheduled++; if ($4 == "done") finished++ }
  }

  function dependencies_done(id,    list, count, i) {
    count = split(deps[id], list, /, */)
    for (i = 1; i <= count; i++)
      if (list[i] != "—" && status[list[i]] != "done") return 0
    return 1
  }

  # The items in `others` (space-separated) that change the same area as id.
  function overlapping(id, others,    list, count, i, found) {
    count = split(others, list, " ")
    for (i = 1; i <= count; i++)
      if (!(id in area) || !(list[i] in area) || area[id] == area[list[i]])
        found = found (found ? ", " : "") list[i]
    return found
  }

  END {
    if (!n) { print "error: no items found in docs/roadmap.md" > "/dev/stderr"; exit 1 }
    printf "%d of %d scheduled items done\n\nReady to start (all of these can run at the same time):\n", finished, scheduled
    for (i = 1; i <= n; i++)
      if (ids[i] in branch && status[ids[i]] != "done") running = running " " ids[i]
    for (i = 1; i <= n; i++) {
      id = ids[i]
      if (status[id] == "done") continue
      if (id in branch) { busy = busy sprintf("  %-5s %s (%s)\n", id, title[id], branch[id]); continue }
      if (status[id] != "todo" || !dependencies_done(id)) continue
      conflicts = overlapping(id, running)
      if (conflicts != "") {
        later = later sprintf("  %-5s %s\n        Wait for: %s\n", id, title[id], conflicts)
        continue
      }
      running = running " " id
      worktree = tolower(id); gsub(/[.]/, "-", worktree)
      printf "\n  %-5s %s\n", id, title[id]
      if (notes[id] != "") printf "        Note: %s\n", notes[id]
      printf "        claude --worktree %s \"Implement roadmap item %s only, following AGENTS.md.\"\n", worktree, id
      ready++
    }
    if (!ready) print "  none"
    if (later != "") printf "\nDo NOT start yet (changes the same code as another item):\n%s", later
    if (busy != "") printf "\nIn progress:\n%s", busy
  }
'

#!/usr/bin/env bash
# Brings the current worktree's branch up to date with origin/main after other
# items were merged, then lists what is ready to start. Touches only this
# worktree and never pushes: after a rebase of a branch that is already pushed,
# run `git push --force-with-lease` yourself.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -n "$(git status --porcelain)" ]; then
  echo "Uncommitted changes: commit or discard them first." >&2
  exit 1
fi

git fetch --quiet --prune origin

branch=$(git branch --show-current)
if [ -z "$branch" ]; then
  echo "Detached HEAD: no branch to rebase. Start an item from the updated main with ./scripts/next-items.sh." >&2
elif [ "$branch" = main ]; then
  git merge --ff-only origin/main
elif ! git rebase origin/main; then
  echo >&2
  echo "Rebase stopped on a conflict. Resolve it, then 'git add' and 'git rebase --continue'" >&2
  echo "(or 'git rebase --abort'). In docs/roadmap.md keep the other items' rows as on main." >&2
  exit 1
else
  echo "Rebased $branch on origin/main. If it was already pushed: git push --force-with-lease"
fi

echo
./scripts/next-items.sh

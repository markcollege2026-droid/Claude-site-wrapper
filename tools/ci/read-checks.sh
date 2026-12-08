#!/usr/bin/env bash
# Read API-published diagnostic Check Runs for a commit (default: current HEAD) via api.github.com.
# Usage: tools/ci/read-checks.sh [sha] [check-name-filter]
set -euo pipefail
SHA="${1:-$(git rev-parse HEAD)}"
FILTER="${2:-}"
REPO="$(gh repo view --json nameWithOwner --jq .nameWithOwner)"
gh api "repos/${REPO}/commits/${SHA}/check-runs?per_page=100" --jq '.check_runs[] | select((.output.summary // "") != "" or (.output.text // "") != "") | "\(.id)\t\(.name)\t\(.conclusion)"' \
| while IFS=$'\t' read -r id name conclusion; do
    if [ -n "$FILTER" ] && [[ "$name" != *"$FILTER"* ]]; then continue; fi
    echo "================ ${name} (${conclusion}, check-run ${id}) ================"
    gh api "repos/${REPO}/check-runs/${id}" --jq '.output.summary // ""'
    gh api "repos/${REPO}/check-runs/${id}" --jq '.output.text // ""' | head -c 40000
    echo
  done

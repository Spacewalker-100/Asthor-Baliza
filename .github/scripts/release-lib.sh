# shellcheck shell=bash
# Shared by the release scripts. Source it; do not run it.

fail() {
  # '%' starts an escape sequence in workflow commands.
  local message=${1//'%'/'%25'}
  echo "::error::${message//$'\r'/}" >&2
  exit 1
}

# Succeeds with the response, or returns 1 on HTTP 404. Any other error aborts:
# "could not ask" must never be read as "does not exist". Do not call it inside
# $(...) or ( ): the abort would only end the subshell.
gh_find() {
  local out
  if out=$(gh api "repos/${GITHUB_REPOSITORY}/$1" "${@:2}" 2>&1); then
    printf '%s\n' "$out"
  elif [[ $out == *'(HTTP 404)'* ]]; then
    return 1
  else
    fail "GitHub API request '$1' failed: ${out//$'\n'/ }"
  fi
}

# Published releases only: this endpoint does not return drafts.
release_exists() {
  gh_find "releases/tags/$1" > /dev/null
}

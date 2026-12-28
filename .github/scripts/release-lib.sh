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

# Pushes an image and prints the digest that the registry answered with. Extra
# arguments go to 'docker push'.
push_image() {
  local out digest
  if ! out=$(docker push "$@" 2>&1); then
    printf '%s\n' "$out" >&2
    return 1
  fi
  printf '%s\n' "$out" >&2
  digest=$(sed -n 's/^.*digest: \(sha256:[0-9a-f]\{64\}\).*$/\1/p' <<< "$out" | tail -n 1)
  [ -n "$digest" ] || fail "docker push ${!#} returned no digest"
  echo "$digest"
}

#!/usr/bin/env bash
# Reads the newest version of a changelog and validates it.
#
#   release-version.sh CHANGELOG [NOTES_FILE]
#
# Prints "version=X.Y.Z" and "prerelease=true|false", and writes the notes of
# that section to NOTES_FILE. "version=" is empty when there is only
# [Unreleased]. Exits 1 on a malformed heading or a version without notes.
set -euo pipefail
. "$(dirname "$0")/release-lib.sh"

changelog=${1:?usage: release-version.sh CHANGELOG [NOTES_FILE]}
notes_file=${2:-/dev/null}
[ -f "$changelog" ] || fail "$changelog not found"

number='(0|[1-9][0-9]*)'
# Only -rc.N prereleases: install.sh accepts nothing else. No build metadata
# either: '+' is not valid in an image tag.
semver="$number\\.$number\\.$number(-rc\\.$number)?"
date='[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])'
release_heading="^## \\[($semver)\\] - $date\$"
unreleased_heading='^## \[[Uu]nreleased\]$'
any_h2='^ {0,3}##([^#]|$)'
misplaced_version='^ {0,3}(#|#{3,6})[[:space:]]*\[?v?[0-9]+\.[0-9]+\.[0-9]+'
fence='^ {0,3}(```|~~~)'
link_definition='^\[[^]]+\]:[[:space:]]'

version=''
notes=()
has_content=false
in_fence=false
section=''
seen=' '

while IFS= read -r line || [ -n "$line" ]; do
  line=${line%$'\r'}
  if [[ $line =~ $fence ]]; then
    [ "$in_fence" = true ] && in_fence=false || in_fence=true
  elif [ "$in_fence" = false ]; then
    trimmed=${line%"${line##*[![:space:]]}"}
    if [[ $trimmed =~ $any_h2 ]]; then
      if [[ $trimmed =~ $unreleased_heading ]]; then
        section=unreleased
      elif [[ $trimmed =~ $release_heading ]]; then
        found=${BASH_REMATCH[1]}
        [[ $seen != *" $found "* ]] || fail "$changelog lists version $found twice"
        seen+="$found "
        if [ -z "$version" ]; then
          version=$found
          section=release
        else
          section=older
        fi
      elif [ -z "$version" ]; then
        fail "Malformed heading in $changelog: '$trimmed'. Expected '## [X.Y.Z] - YYYY-MM-DD' (or -rc.N) or '## [Unreleased]'"
      else
        section=older
      fi
      continue
    fi
    if [ -z "$version" ] && [[ $trimmed =~ $misplaced_version ]]; then
      fail "Malformed heading in $changelog: '$trimmed'. A version heading starts with exactly '## '"
    fi
  fi
  if [ "$section" = release ] && ! [[ $line =~ $link_definition ]]; then
    notes+=("$line")
    # Subheadings, comments and blank lines alone are not release notes.
    if ! [[ $line =~ ^[[:space:]]*($|###|\<!--.*--\>[[:space:]]*$) ]]; then
      has_content=true
    fi
  fi
done < "$changelog"

prerelease=false
if [ -n "$version" ]; then
  [ "$has_content" = true ] || fail "Version $version has no notes in $changelog"
  [[ $version != *-* ]] || prerelease=true
  printf '%s\n' "${notes[@]}" > "$notes_file"
fi
printf 'version=%s\nprerelease=%s\n' "$version" "$prerelease"

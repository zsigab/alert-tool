#!/usr/bin/env bash
# PreToolUse hook (Bash): run `mvn test` before any `git commit`; block the commit on failure.
cmd=$(jq -r '.tool_input.command // ""')
echo "$cmd" | grep -Eq '(^|[;&|[:space:]])git[[:space:]]+commit' || exit 0

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
if [ ! -f pom.xml ]; then
  echo "No pom.xml yet - skipping tests before commit." >&2
  exit 0
fi

if ! out=$(mvn -q test 2>&1); then
  echo "Tests failed - commit blocked. Fix the tests first." >&2
  echo "$out" | tail -n 60 >&2
  exit 2
fi
exit 0

#!/usr/bin/env bash
# UserPromptSubmit hook: save every prompt into the evidence folder.
# The evidence folder goes to GitHub. The hook replaces the home path with "~",
# the user name with "<user>" and the git e-mail address with "<email>".
dir="${CLAUDE_PROJECT_DIR:-.}/evidence"
mkdir -p "$dir"
ts=$(date +%Y%m%d-%H%M%S)
home="${HOME%/}"
home_encoded="${home//[^A-Za-z0-9]/-}"
email=$(git -C "$(dirname "$0")" config user.email 2>/dev/null)
user=$(id -un)
jq -r '.prompt // ""' \
  | R_HOME="$home" R_HOME_ENC="$home_encoded" R_EMAIL="$email" R_USER="$user" perl -pe '
      s/\Q$ENV{R_HOME}\E/~/g;
      s/\Q$ENV{R_HOME_ENC}\E/~/g;
      s/\Q$ENV{R_EMAIL}\E/<email>/g if length $ENV{R_EMAIL};
      s/\b\Q$ENV{R_USER}\E\b/<user>/g if length $ENV{R_USER};
    ' > "$dir/prompt-$ts.md"
exit 0

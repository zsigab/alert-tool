#!/usr/bin/env bash
# UserPromptSubmit hook: save every prompt into the evidence folder.
dir="${CLAUDE_PROJECT_DIR:-.}/evidence"
mkdir -p "$dir"
ts=$(date +%Y%m%d-%H%M%S)
jq -r '.prompt // ""' > "$dir/prompt-$ts.md"
exit 0

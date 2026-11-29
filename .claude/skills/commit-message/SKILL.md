---
name: commit-message
description: Use this skill each time you write a git commit message. It gives the required format - "<TYPE> - Title" followed by a bullet list of changes in ASD-STE-100.
---

# Commit message format

Use this format:

```
<TYPE> - Title

- Change 1
- Change 2
- Change 3
```

## Title
- Start with `<TYPE>`, then ` - `, then the title.
- Write the title in the imperative form. Example: `Add`, `Fix`, `Remove`.
- Use 72 characters or fewer.
- Do not put a period at the end.

## Types
Write the type in capital letters. Use one of these types:

| Type | Use it when you... |
|------|--------------------|
| FEAT | add a new feature |
| FIX | correct a defect |
| DOCS | change documentation only |
| TEST | add or change tests only |
| REFACTOR | change code structure but not behavior |
| BUILD | change Maven, dependencies, or build configuration |
| CHORE | do other maintenance work |

## Body: bullet list of changes
- Put one empty line between the title and the list.
- Write one bullet for each change.
- Write in ASD-STE-100 (Simplified Technical English):
  - Use short sentences (20 words or fewer).
  - Use the active voice.
  - Use simple present or simple past tense. Use one verb form for the same action in all bullets.
  - Use approved, simple words. Example: use "use", not "utilize".
  - Use one word for one meaning.
  - Do not use filler words.
- Say what changed and why, if the reason is not clear.

## Example

```
FEAT - Add threshold check for alert rules

- Add the `ThresholdRule` class.
- Send an alert when the value is more than the limit.
- Add unit tests for the limit and for values near the limit.
- Update `docs/dev_plan.md` with the new rule.
```

## Rules
- Tests run before each commit (hook). Do not skip the hook.
- Add the attribution line after the bullet list when the system instructs it.

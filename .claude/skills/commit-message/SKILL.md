---
name: commit-message
description: Use this skill each time you write a git commit message. It gives the required format - "<TYPE> - Title" followed by a bullet list of changes in ASD-STE-100. The type is the milestone ID (for example M1) when the commit belongs to a milestone.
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
If the commit belongs to a milestone in `docs/plan.md`, use the milestone ID as the type. Example: `M1`, `M2`. This includes fixes and tests for that milestone.

If the commit does not belong to a milestone, write the type in capital letters. Use one of these types:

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

## Examples

Commit for a milestone:

```
M1 - Add project skeleton and CI

- Add `pom.xml` with Java 21 and Spring Boot 4.
- Add the GitHub workflow for build and image push.
```

Commit without a milestone:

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

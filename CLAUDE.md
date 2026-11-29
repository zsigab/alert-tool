# alert-tool

This is a Java application. Maven builds it.

## Writing rules
- Use ASD-STE-100 (Simplified Technical English) for all text you write, when possible. This includes documentation, comments, commit messages, and answers.
- Use short sentences. Use the active voice. Use one word for one meaning.

## Documentation
- All project documentation is in the `docs/` folder (`@docs`). Examples: `docs/pm_requirement.md` and `docs/dev_plan.md`.
- `docs/plan.md` overrides `docs/dev_plan.md`. If they conflict, follow `docs/plan.md`.
- Read the documentation before you make a design or implementation decision.
- Keep the documentation up to date.

## Conventions
- Build and test with Maven: `mvn test`, `mvn verify`.
- A hook saves each prompt to the `evidence/` folder (`@evidence`). Do not delete files in this folder.
- A hook runs the tests before each `git commit`. A failed test blocks the commit.
- A `Stop` hook writes one file for each finished `developer`, `tester` or `reviewer` run to `docs/milestones/mXX-runYY.md`. The file has the prompt, the final report, the text notes and the tool calls of the agent. Do not edit these files.
- Write commit messages as the `commit-message` skill specifies.

## Development loop
Three subagents in `.claude/agents/` implement the milestones in `docs/plan.md`:
- `developer` (Sonnet): implements the milestone and its unit tests.
- `tester` (Sonnet): verifies the milestone against the plan and writes integration tests.
- `reviewer` (Opus): reviews the changes. It is read-only.

The main session is the orchestrator. Do one milestone at a time:
1. Start the `developer` with the milestone ID.
2. Start the `tester` with the milestone ID.
3. Start the `reviewer` with the milestone ID. Do not give it the developer's report.
4. If the tester reports `FAIL` or the reviewer reports `CHANGES REQUESTED`, start the `developer` with the findings. Then go to step 2.
5. Do a maximum of 3 rounds. If the milestone is not complete after 3 rounds, stop and report the blockers to the user.
6. When the tester reports `PASS` and the reviewer reports `APPROVED`, run `python3 .claude/hooks/summarize-agent-runs.py`. Then add `docs/milestones/` to the commit and commit with the `commit-message` skill.
7. Write a status line: `<milestone>: mvn verify BUILD SUCCESS, tester PASS, reviewer APPROVED, committed <hash>`.

Only the orchestrator commits. Use `/goal` for each milestone. Example:
`/goal M2 is committed with the status line from the development loop, or 3 rounds are done and the blockers are reported`

## Answering questions
- When you answer a question, always state your confidence level (high, medium, low, or a percentage).
- Say briefly what the confidence level is based on.

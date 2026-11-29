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
- Write commit messages as the `commit-message` skill specifies.

## Answering questions
- When you answer a question, always state your confidence level (high, medium, low, or a percentage).
- Say briefly what the confidence level is based on.

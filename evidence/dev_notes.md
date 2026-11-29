# Work notes

## Development with Claude
- only exact prompts and subagent responses are saved, under the `evidence` folder.
- initial scope seems quite high (and my confidence with these API-s is quite low), so I'm scoping out some ideas. Application as an MVP will still meet the PM guidelines. But we have to keep it reasonable.
- considering to try /goal with Claude (I haven't before) and let the agents run until they reach a target.
  - Claude gave some good ideas here:
    - Example: /goal M2 is committed, mvn verify passed, the tester reported PASS and the reviewer reported APPROVED on the final diff, or stop after 3 dev/test/review rounds and report the blockers.
- Milestone 1 implemented. Stack is running with docker-compose. H2 DB with a local setup would be cool if we need a quick debugging option. Not putting this into scope yet. Reviewing codebase while running M2 tasks. Code review is OK.
- Milestone 2 implemented. Agents ran nicely. I found some quirks in the reporting, and realized for the detailed code reviews, I should also have access to the agent loop -> docs/milestones will now contain these. Starting review of changes while M3 is running.
- Milestone 3 started.
- Realized while reviewing M2 that I didn't instruct Claude enough with how I want the packages structured and to use Hibernate. Amending this, I asked for a refactor.
- Refactor and review M2/M3 now in one go before proceeding with M4.
- Started M4 and M5 while reviewing previous steps.
- Claude found some race-conditions, where a user could delete subscriptions, while another could add one. For the MVP scope we won't worry about these.
- Finished implementing M7 too.
- Checked the Frontend, mails do get sent to mailpit
- Had a look at the final code, nothing is really sticking out

## Features/tasks descoped due to time constraints that I would do
- Deeper manual testing, setting up playwright
- UI/UX fixes
  - Error messages are sometimes vague
  - Intro screen telling the user how the application works
  - Add a map tool for the location selection, dropdown of countries, etc.
- Security testing
  - verify users don't access each other's data
- Performance testing
  - test with thousands of subscriptions and users how the application would scale
- Proper support of multiple running instances (e.g. using locks for certain API-s, so that only one instance poll at a time)

## What I would do differently
- Development with the agent loops took way too long.
  - This is somewhat due to the complexity of the application
  - However this complexity is something I brought upon myself here with Location based alerting, stubs for multiple OIDC logins, etc.
- Reduce the scope to the absolute minimum. Make this into an RSS -> Email/Slack converter.
- 
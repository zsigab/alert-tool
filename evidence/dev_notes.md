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
- Had a look at the final code, verified some of the unit tests, nothing is really sticking out as wrong.
- Added screenshots to the `evidence/screenshots` folder.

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
  - However, this complexity is something I brought upon myself here with Location based alerting, stubs for multiple OIDC logins, multiple sources for the alert data, etc.
- Reduce the scope to the absolute minimum. Make this into an RSS -> Email/Slack converter.
  - Smaller scope would help with reviewing too.
  - This would leave more time for reviewing too and having a consistent base, that the agents can develop onto. Current codebase would take hours to review.
  - There's also a fine line here, if the application is too simple, might be harder to extend as well.

## Feedback

- I would not start working IRL on something so vague before double checking what the PM actually thought of :)
- I get that the problem itself is extremely under-defined in order to gauge how deep I'm thinking about potential side effects, extensibility and going into details
  - There's hundreds of ways this can be done and show how a developer thinks - constraints, scaling, cleanliness of the architecture, etc.
  - If the application has all these, the codebase will be gigantic, even if generated in 1-2 hours and hard to review for a single person in the same day.
  - Therefore the actual delivered application should be just the bare minimum to fit the PO's needs - to keep the codebase to a minimum for ease of reviewing.
- I tried to fit everything into 8h absolute maximum time spent on attendance to the agents and reviewing the code. (Analysis and thinking about what the application should do and setting up the agents from scratch took 1.5h already)
- Otherwise, I like the idea for this homework from the point of
  - Checking the prompts of the developer, how do they use AI tools, do they believe everything that the Agent says?
  - Checking how well the developer can work with a PO/BA, find the gaps in the initial request

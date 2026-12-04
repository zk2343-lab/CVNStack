<!-- AI-assisted. -->

# CI evidence and branch protection

The **Quality and Cloud Run** workflow runs **Verify service** on pull requests targeting
`main` and on pushes to `main`. The job runs JDK 21, checks Docker, and runs Checkstyle,
SpotBugs, the Java tests, and the JaCoCo 80% branch gate through `mvn verify`. Logs and
available reports are uploaded even on failed verification. A successful push to `main`
can deploy after verification.

## Repository owner setup

On December 4, 2026, the GitHub branch rules API showed that repository ruleset
`25288227` applies to `main`. It requires a pull request with one approving review and
blocks non-fast-forward pushes. A required status check was absent from the active rules
returned for `main`.

After the PR runs for the first time, the repository owner opens **Settings → Rules →
Rulesets** and edits the active ruleset targeting `main`. Keep **Require a pull request
before merging** enabled with **Required approvals** set to **1**, and keep **Block
force pushes** enabled. Under **Require status checks to pass**, add the **Verify service**
check from GitHub Actions and save the active ruleset. Check the ruleset's bypass list
to ensure it matches the team's merge policy.

## Post-merge evidence

From Actions, open the successful push run on `main` for the exact commit being verified.
Verify the **Verify service** and **Deploy verified main commit** job results, then keep the
verification artifact's `verify.log` under this directory, for example as
`main-RUN_ID-verify.log`. Record the run ID and attempt, commit SHA, run URL, verification
result, and deploy result with the image digest and Cloud Run revision. The deploy job
summary supplies the deployment details. A deploy job that skips a superseded commit does
not supply deployment evidence for that commit.

For a release, preserve evidence for the exact final commit selected for the annotated
`iteration-2` tag. Committing the final commit's own log afterward would change the commit
being graded. Keep the artifact tied to the graded SHA and preserve the checked-in copy
through a separate evidence commit after the owner selects the release commit.

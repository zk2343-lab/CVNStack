<!-- AI-assisted. -->

# CI evidence and branch protection

The **Quality** workflow runs **Verify service** on pull requests targeting
`main` and on pushes to `main`. The job runs JDK 21, checks Docker, and runs Checkstyle,
SpotBugs, the Java tests, and the JaCoCo 80% branch gate through `mvn verify`. Logs and
available reports are uploaded even on failed verification. For a separate manual
deployment, see the [Cloud Run deployment guide](../../docs/gcp.md#4-cloud-run-deployment-issue-45).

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
Confirm that **Verify service** passed, then keep the verification artifact's `verify.log`
under this directory, for example as `main-RUN_ID-verify.log`. Record the run ID, attempt,
commit SHA, run URL, and verification result from the artifact's `run.txt`.

For a release, preserve evidence for the exact final commit selected for the annotated
`iteration-2` tag. Committing the final commit's own log afterward would change the commit
being graded. Keep the artifact tied to the graded SHA and preserve the checked-in copy
through a separate evidence commit after the owner selects the release commit.

## Checked-in CI report (Iteration 2)

- **Run ID:** `47606877899` (attempt `1`)
- **Commit:** `5ddfbf1f6dbfc81b9658795896ea9a354b362727` (`main`, push event)
- **Run URL:** <https://github.com/zk2343-lab/CVNStack/actions/runs/47606877899>
- **Result:** `success` (401 tests passed, 0 failures, 0 skipped, 0 Checkstyle violations, 0 SpotBugs findings, JaCoCo 80% branch gate passed)
- **Files:** `main-47606877899-run.txt`, `main-47606877899-verify.log`

---
name: jira-create
description: Create a Jira issue when new development work in this repository has no suitable issue key, or when the user requests a new Jira issue.
---

# Jira issue creation

Apply this skill to a new development request without a suitable Jira key. Also apply it to an explicit request for a new Jira issue. If an existing key already covers the task, do not create an issue. Do not create one for information, advice, or review only.

1. Read the repository's `AGENTS.md`, `convention/jira-convention.md`, and `scripts/jira/README.md`. Search Jira for an existing issue that covers the work. Search GitLab for an open MR. Reuse a matching issue instead of creating a duplicate.
2. Determine type, parent epic, priority, story points, assignee, scope, and observable completion conditions from the user request and Jira convention. Preserve user-specified values. Stop and ask only in these cases:
   - A required choice has no sound basis.
   - A duplicate candidate is ambiguous.
   - A new epic needs team agreement.
3. Write a temporary YAML plan under `.jira/tmp/`. Run `python scripts/jira/create_issues.py --file .jira/tmp/<name>.yml`. Inspect the rendered draft, including every field and link. Fix validation errors before applying.
4. The development or Jira creation request authorizes creation. Do not pause for a separate draft confirmation. Run `python scripts/jira/create_issues.py --file .jira/tmp/<name>.yml --apply`. If it fails, retain the same plan. Retry using its `automation_id` and saved `jira_key`. Do not create a second plan for the same issue.
5. Read the created issue from Jira to verify its key, fields, and links. After successful verification, run the same plan with `--apply --delete-on-success`. Report the key and selected fields. If development starts now, transition the issue to `진행 중` before creating its branch.

Keep the CLI's default preview behavior. This skill supplies `--apply` explicitly after validation. Unless the user requested the change, do not change fields on a pre-existing issue.

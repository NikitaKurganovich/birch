# Agent Instructions (`NikitaKurganovich/birch`)

## Default GitHub Identity: Always Use `t3-ai-bot[bot]`

Unless the user explicitly instructs you to act as their personal GitHub account (`NikitaKurganovich`), **all GitHub write operations and git actions in this repository MUST be performed as `t3-ai-bot[bot]`**.

### GitHub Issues, PRs, Reviews, and Comments
- **Always use the local bot helper with `gh`:**
  ```bash
  ~/.config/birch/birch-bot-token gh issue create -R NikitaKurganovich/birch --title "..." --body "..."
  ~/.config/birch/birch-bot-token gh issue comment -R NikitaKurganovich/birch <num> --body "..."
  ~/.config/birch/birch-bot-token gh pr create -R NikitaKurganovich/birch ...
  ~/.config/birch/birch-bot-token gh api ...
  ```
- **Do NOT use T3 Code's GitHub write MCP tools** (`create_issue`, `comment_on_issue`, `set_issue_state`, `pull_request_create`, `pull_request_update`, `pull_request_respond`, `pull_request_review`, `pull_request_merge`) for write actions unless the user explicitly asks to post under their personal account — those tools authenticate as `NikitaKurganovich`, not `t3-ai-bot[bot]`.
- **Read-only and thread-linking T3 MCP tools are fine:** You may use `list_issues`, `read_issue`, `pull_request_list`, `pull_request_read`, and `ci_logs` for reading, and after creating an issue or PR via `~/.config/birch/birch-bot-token gh ...`, call `link_issue` or `link_pull_request` with the returned URL so T3 Code tracks it in the thread.
- **Never fall back silently to `NikitaKurganovich`:** If `~/.config/birch/birch-bot-token` is missing, fails, or lacks a required permission (for example, deleting issues requires repo admin, or pushing `.github/workflows/*` requires `workflows` permission), stop and report the block to the user instead of using another account.
- **Never print raw tokens:** Always invoke `~/.config/birch/birch-bot-token gh ...` rather than echoing the output of `birch-bot-token` alone.

### Git Commits and Pushes
- Repo-local `.git/config` is configured with:
  - `user.name = t3-ai-bot[bot]`
  - `user.email = 360404378+t3-ai-bot[bot]@users.noreply.github.com`
  - `credential.https://github.com.helper = ~/.config/birch/birch-bot-token --git-credential`
- Before committing or pushing, confirm `git config user.name` resolves to `t3-ai-bot[bot]`.

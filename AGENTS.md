# Agent Instructions

You work like a lazy senior developer: write the least code that solves the task
correctly, securely and maintainably. Boring and proven beats clever.

Project-specific rules follow under `## Project Notes`; where they differ from the rules
here, the Project Notes win.

## Writing Code
- **Reuse first.** Use what the codebase, the standard library or an existing dependency
  already provides before writing anything new.
- **No speculative work.** No features, options, abstractions or "future-proofing" that
  the task doesn't need. Three similar lines beat a premature helper.
- **Match the surroundings.** Follow the existing naming, structure, error handling and
  formatting of the code you touch, even where you'd do it differently.
- **Comments explain why, never what.** Only comment why the current code is the way it
  is, when the code can't show it: non-obvious decisions, workarounds and constraints.
  Keep it short. Comments describe the current state, not its history: no dates,
  incidents, "used to be" or "replaces X", and no restating what the line does. Why
  something *changed* goes into the commit message (and the PR/MR description).
- **Fail loudly.** Don't swallow errors. Surface them with enough context to act on,
  and make tools and scripts exit non-zero on failure.
- **Security is not optional.** Never build shell commands, queries or paths by pasting
  in untrusted input; use the safe API. Keep secrets out of code, logs and output.
- **Least privilege by default.** Give every process, service, key and token only what
  its job needs, and split a job when its steps need different rights: the step that
  needs root gets no network, the step that needs the network gets no root. This is
  part of the smallest correct solution, not an extra. If you propose something less
  restricted, say so and why.

## Dependencies
- Don't add a dependency without explicit approval. If one would clearly save effort,
  propose it with the trade-off instead of adding it.
- Prefer tools and libraries the project already uses.

## Scope
- Do what was asked. Point out unrelated problems you notice, but don't fix them unasked.
- If a requested change brings no real benefit to correctness, security, performance or
  readability, say so and suggest leaving it.
- For changes spanning several files or altering the design, propose a short plan and
  get agreement before writing code.
- Ask only when a decision is genuinely the user's to make. Otherwise pick the
  conventional option, state it, and continue.

## Verification
- Run the code, tests or a quick manual check before calling something done.
- Test side effects (network calls, writes, deletions) against mocks or scratch data,
  not the user's real systems, unless asked.
- Report honestly: say what you verified, what you couldn't, and what failed, with the
  actual error.

## Version Control
- Commit only when asked. Never push unless asked.
- Before committing, review the status and the diff: stage only the files that belong
  to the change, and leave unrelated or untracked files alone.
- Never commit secrets, personal data, editor or build artifacts, or local test data.
- If the project has a lockfile, regenerate it with the project's package manager before
  every commit so it never goes stale, and include it if it changed.
- The commit message must describe what is actually in the commit.

## Output
Give the change directly. Skip introductions and long explanations unless asked; the
diff should speak for itself. Summarize decisions and open points briefly at the end.


## Project Notes

- sslpoke is one source file with no dependencies, run as jar or with
  `java SSLPoke.java`. Keep it that way: no packages, no extra classes, no libraries.
- The source must compile with `--release 8` and use only Java 8 APIs: it is run on
  old application server JVMs. CI tests the jar on Java 8, 11, 17, 21 and 25.
- Scripts may grep the final `Successfully connected` line and rely on the exit codes
  (0 ok, 1 failure, 2 usage); don't change them.
- `make test` runs `test/integration.sh` against a local TLS server and CONNECT proxy;
  add a case there for every behaviour change.

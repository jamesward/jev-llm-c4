## Agent Skills (SkillsJars)

This project declares Agent Skills as build-only dependencies in the sbt plugin's `Skills` configuration. Before working, extract them with:

```bash
./sbta extractSkillsJars
```

The generated skills are written under `.kiro/skills/`. Read relevant `SKILL.md` files there and follow their guidance. The generated directory is ignored because it can be reproduced from the pinned dependency in `build.sbt`.

## Agent tooling

- Follow the `zen-of-projects` Skill (extract with `./sbta extractSkillsJars` into the gitignored `.kiro/skills/`); this file records only project-specific facts and exceptions.
- For Scala 3 and ZIO code (writing or reviewing it), follow `zen-of-scala`.
- For design, domain modeling, effects and testing strategy, follow `zen-of-james`.
- Validation: `./sbta "Test / compile; testFull; stage"`.
- MCP server `sbta` (this build's `./sbta --mcp`, configured in `.mcp.json` and `.kiro/settings/mcp.json`, approved in `.claude/settings.json`): use it for all sbt work: `compile`, `test` (`full` for all), `run`, `check` after editing Scala 3 sources, `glob-search` / `inspect` / `symbol-location` for symbols, `sbt-task` for any other command. Its tools are deferred in Claude Code: load them with ToolSearch (search `sbta`). If it's unavailable, say so and use `./sbta <command>`. Logs: `project/target/sbta/mcp.log`.
- Maintenance routine: `.factory/MAINTENANCE.md` (weekly), following the `zen-of-projects` Skill.

## Production

- Heroku app `jev-llm-c4`, https://jev-llm-c4.jamesward.dev. Deploys from `main`.
- Logs: not yet JSON and no `request_id` annotation or request logger (still to align with `zen-of-projects` "Production Servers"). When they're added, the request logger and `request_id` annotation go inside the guard (see `JevLlmC4Guard.apply`).
- Guard: zio-http-guard (`JevLlmC4Guard`) is outermost on every route. `POST /api/games` that would compute a game (not a cached replay: each computed game is paid Bedrock and Jev calls, one per move) is budgeted per client by `GUARD_GAME_NEW_KEYS_PER_CLIENT` (default 5) per `GUARD_GAME_NEW_KEYS_WINDOW` (default 10m), then `429`; a start whose body can't be decoded counts. Cached replays and every other route aren't budgeted. Scanner probes (`Probe.suspectPath`, judged without `.well-known` segments) are a `404` that flags the client; client hints are checked. `GET /api/health` always passes. Other thresholds and the mode are zio-http-guard's `GUARD_*` vars. `GameService` still bounds computed games across all clients (4 at once, 8 per minute). Tests: `JevLlmC4GuardSpec`.

## Exceptions to `zen-of-projects`

- `-language:strictEquality` applies to main sources only (`Test / scalacOptions` removes it). The tests compare `Either`, `Chunk`, `Duration`, and similar library types that have no `CanEqual` evidence; migrating them is deferred.
